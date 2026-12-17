"""End-to-end Wedding Crowd Remover AI Pipeline (YOLOv11-seg + optional SAM2.1 + YuNet/SFace + Big-LaMa)."""

from __future__ import annotations

import logging
import shutil
import threading
import time
from collections import OrderedDict
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Dict, List, Optional, Set, Tuple

import cv2
import numpy as np
import torch
from PIL import Image, ImageOps
from ultralytics import YOLO

from .face_matcher import FaceMatcher
from .inpainter import BigLaMaInpainter
from .models_manager import MODELS_DIR, ensure_model_file, get_device
from .subject_selector import (
    DetectedPerson,
    classify_wedding_subjects,
    extract_normalized_polygon,
)

logger = logging.getLogger("wedding_remover.pipeline")

STANDARD_EXTS = {".jpg", ".jpeg", ".png", ".tif", ".tiff", ".webp", ".bmp"}
RAW_EXTS = {".cr2", ".cr3", ".nef", ".arw", ".dng", ".raf", ".orf", ".rw2"}

try:
    import rawpy as _rawpy  # type: ignore

    HAS_RAWPY = True
except Exception:
    _rawpy = None
    HAS_RAWPY = False

SUPPORTED_EXTS = STANDARD_EXTS | (RAW_EXTS if HAS_RAWPY else set())


@dataclass
class ProcessConfig:
    """User-tunable settings for detection, subject protection, and full-res inpainting."""

    mode: str = "auto"  # auto | couple | single | face_only | remove_all
    detector_model: str = "yolo11l-seg.pt"  # yolo11l-seg.pt | yolo11m-seg.pt
    detect_imgsz: int = 1280
    conf_threshold: float = 0.22
    refine_edges_sam2: bool = False  # Optional SAM 2.1 ultra-sharp edge refinement
    mask_expand: float = 1.8  # Percentage of person size (0.5 .. 5.0)
    protect_margin: int = 6  # Pixels (at 4K reference) protecting Bride/Groom edges
    remove_shadows: bool = True
    max_crop_size: int = 1280  # 1024 | 1280 | 1536 (safe for 6GB VRAM)
    two_pass: bool = False
    match_grain: bool = True
    face_threshold: float = 0.35
    jpeg_quality: int = 98
    preserve_original_format: bool = True


@dataclass
class ImageMetadata:
    exif_bytes: Optional[bytes]
    icc_profile: Optional[bytes]
    original_format: str
    width: int
    height: int


@dataclass
class AnalysisResult:
    image_path: str
    width: int
    height: int
    people: List[DetectedPerson]
    detect_seconds: float


def load_image_full_res(path: Path) -> Tuple[np.ndarray, ImageMetadata]:
    """Load an image at 100% original resolution while preserving EXIF (with fixed orientation) & ICC."""
    if HAS_RAWPY and path.suffix.lower() in RAW_EXTS:
        assert _rawpy is not None
        with _rawpy.imread(str(path)) as raw:
            rgb = raw.postprocess(
                use_camera_wb=True,
                no_auto_bright=True,
                output_bps=8,
            )
        meta = ImageMetadata(
            exif_bytes=None,
            icc_profile=None,
            original_format="TIFF",
            width=rgb.shape[1],
            height=rgb.shape[0],
        )
        return np.ascontiguousarray(rgb, dtype=np.uint8), meta

    with Image.open(path) as im:
        orig_fmt = (im.format or path.suffix.lstrip(".") or "JPEG").upper()
        icc = im.info.get("icc_profile")

        # Extract EXIF and reset Orientation tag to 1 after applying exif_transpose
        exif_bytes: Optional[bytes] = None
        try:
            exif = im.getexif()
            if exif:
                exif[274] = 1  # Normal upright orientation after transpose
                exif_bytes = exif.tobytes()
            elif "exif" in im.info:
                exif_bytes = im.info["exif"]
        except Exception:
            exif_bytes = im.info.get("exif")

        im_upright = ImageOps.exif_transpose(im)
        if im_upright.mode != "RGB":
            im_upright = im_upright.convert("RGB")
        rgb = np.array(im_upright, dtype=np.uint8)

    meta = ImageMetadata(
        exif_bytes=exif_bytes,
        icc_profile=icc,
        original_format=orig_fmt,
        width=rgb.shape[1],
        height=rgb.shape[0],
    )
    return rgb, meta


def save_image_full_res(
    rgb: np.ndarray,
    out_path: Path,
    meta: ImageMetadata,
    jpeg_quality: int = 98,
    preserve_format: bool = True,
) -> Path:
    """Save image at full resolution preserving ICC color profile and EXIF metadata."""
    out_path.parent.mkdir(parents=True, exist_ok=True)
    pil_img = Image.fromarray(rgb, mode="RGB")

    ext = out_path.suffix.lower()
    if ext in RAW_EXTS:
        # RAW files cannot be re-encoded as RAW; save as high-quality JPEG or lossless TIFF
        ext = ".jpg" if not preserve_format else ".tif"
        out_path = out_path.with_suffix(ext)
    elif not preserve_format:
        ext = ".jpg"
        out_path = out_path.with_suffix(".jpg")

    save_kwargs: dict = {}
    if meta.icc_profile:
        save_kwargs["icc_profile"] = meta.icc_profile

    if ext in (".jpg", ".jpeg"):
        save_kwargs["format"] = "JPEG"
        save_kwargs["quality"] = int(max(85, min(100, jpeg_quality)))
        save_kwargs["subsampling"] = 0  # 4:4:4 chroma — maximum photographic quality
        save_kwargs["optimize"] = True
        if meta.exif_bytes:
            save_kwargs["exif"] = meta.exif_bytes
    elif ext == ".png":
        save_kwargs["format"] = "PNG"
        save_kwargs["compress_level"] = 4
    elif ext in (".tif", ".tiff"):
        save_kwargs["format"] = "TIFF"
        save_kwargs["compression"] = "tiff_deflate"
        if meta.exif_bytes:
            save_kwargs["exif"] = meta.exif_bytes
    elif ext == ".webp":
        save_kwargs["format"] = "WEBP"
        save_kwargs["quality"] = int(max(90, min(100, jpeg_quality)))
        save_kwargs["method"] = 4
        if meta.exif_bytes:
            save_kwargs["exif"] = meta.exif_bytes
    else:
        save_kwargs["format"] = "JPEG"
        save_kwargs["quality"] = int(max(85, min(100, jpeg_quality)))
        save_kwargs["subsampling"] = 0
        out_path = out_path.with_suffix(".jpg")
        if meta.exif_bytes:
            save_kwargs["exif"] = meta.exif_bytes

    pil_img.save(str(out_path), **save_kwargs)
    return out_path


class WeddingCrowdRemover:
    """Thread-safe local AI engine for batch and interactive wedding crowd removal."""

    def __init__(self) -> None:
        self.device = get_device()
        self.face_matcher = FaceMatcher()
        self.inpainter = BigLaMaInpainter()
        self._yolo_models: Dict[str, YOLO] = {}
        self._sam_model = None
        self._gpu_lock = threading.Lock()
        self._analysis_cache: OrderedDict[str, Tuple[AnalysisResult, np.ndarray, ImageMetadata]] = OrderedDict()
        self._cache_limit = 4

    def _get_yolo(self, model_name: str) -> YOLO:
        allowed = {"yolo11l-seg.pt", "yolo11m-seg.pt", "yolo11s-seg.pt"}
        if model_name not in allowed:
            model_name = "yolo11l-seg.pt"
        if model_name not in self._yolo_models:
            if model_name in ("yolo11l-seg.pt", "yolo11m-seg.pt"):
                model_path = ensure_model_file(model_name)
            else:
                model_path = MODELS_DIR / model_name
            logger.info("Loading YOLO segmentation model: %s on %s", model_path, self.device)
            # Clear other YOLO variants to stay light on 6 GB VRAM
            self._yolo_models.clear()
            if self.device.type == "cuda":
                torch.cuda.empty_cache()
            model = YOLO(str(model_path))
            self._yolo_models[model_name] = model
        return self._yolo_models[model_name]

    def _get_sam2(self):
        if self._sam_model is None:
            from ultralytics import SAM

            sam_path = MODELS_DIR / "sam2.1_t.pt"
            logger.info("Loading SAM 2.1 Tiny edge refiner: %s", sam_path)
            self._sam_model = SAM(str(sam_path))
        return self._sam_model

    def warmup_models(
        self,
        detector_model: str = "yolo11l-seg.pt",
        progress_cb: Optional[Callable[[str, float], None]] = None,
    ) -> None:
        """Pre-download and load core models into memory."""
        with self._gpu_lock:
            if progress_cb:
                progress_cb("جاري تجهيز موديل تحديد الأشخاص (YOLOv11-seg)...", 15.0)
            self._get_yolo(detector_model)
            if progress_cb:
                progress_cb("جاري تجهيز موديل مسح الخلفية (Big-LaMa)...", 55.0)
            self.inpainter.ensure_loaded(progress_cb=progress_cb)
            if progress_cb:
                progress_cb("الموديلات جاهزة للعمل!", 100.0)

    def _detect_people_masks(
        self,
        rgb: np.ndarray,
        config: ProcessConfig,
    ) -> List[DetectedPerson]:
        """Run YOLOv11-seg (+ optional SAM 2.1 refinement) on full-res image to get every person's mask."""
        h, w = rgb.shape[:2]
        yolo = self._get_yolo(config.detector_model)

        # Ultralytics expects BGR when given numpy arrays
        bgr = cv2.cvtColor(rgb, cv2.COLOR_RGB2BGR)
        results = yolo.predict(
            source=bgr,
            imgsz=config.detect_imgsz,
            conf=config.conf_threshold,
            classes=[0],  # 0 = person ONLY!
            device=0 if self.device.type == "cuda" else "cpu",
            retina_masks=True,
            verbose=False,
        )

        people: List[DetectedPerson] = []
        if not results or results[0].boxes is None or len(results[0].boxes) == 0:
            return people

        res = results[0]
        boxes_xyxy = res.boxes.xyxy.cpu().numpy()
        confs = res.boxes.conf.cpu().numpy()
        masks_data = res.masks.data.cpu().numpy() if res.masks is not None else None

        # Optional SAM 2.1 box-prompted refinement for ultra-sharp dress/veil/hair boundaries
        sam_masks: Optional[np.ndarray] = None
        if config.refine_edges_sam2 and len(boxes_xyxy) > 0:
            try:
                sam = self._get_sam2()
                # Downscale to max 1600px for SAM 2.1 speed + 6GB VRAM safety
                s_scale = min(1.0, 1600.0 / float(max(h, w)))
                if s_scale < 1.0:
                    sbgr = cv2.resize(
                        bgr,
                        (max(32, int(w * s_scale)), max(32, int(h * s_scale))),
                        interpolation=cv2.INTER_AREA,
                    )
                    sboxes = (boxes_xyxy * s_scale).tolist()
                else:
                    sbgr = bgr
                    sboxes = boxes_xyxy.tolist()

                sam_res = sam.predict(
                    source=sbgr,
                    bboxes=sboxes,
                    device=0 if self.device.type == "cuda" else "cpu",
                    verbose=False,
                )
                if sam_res and sam_res[0].masks is not None:
                    sam_masks = sam_res[0].masks.data.cpu().numpy()
            except Exception as exc:
                logger.warning("SAM 2.1 refinement skipped due to error: %s", exc)
                sam_masks = None

        img_area = float(h * w)
        pid = 0
        for i in range(len(boxes_xyxy)):
            x1, y1, x2, y2 = [int(round(v)) for v in boxes_xyxy[i]]
            x1 = max(0, min(w - 1, x1))
            y1 = max(0, min(h - 1, y1))
            x2 = max(x1 + 1, min(w, x2))
            y2 = max(y1 + 1, min(h, y2))
            conf = float(confs[i])

            raw_m: Optional[np.ndarray] = None
            if sam_masks is not None and i < len(sam_masks):
                raw_m = sam_masks[i]
            elif masks_data is not None and i < len(masks_data):
                raw_m = masks_data[i]

            if raw_m is not None:
                if raw_m.shape[0] != h or raw_m.shape[1] != w:
                    mask_u8 = (
                        cv2.resize(raw_m.astype(np.float32), (w, h), interpolation=cv2.INTER_LINEAR) > 0.45
                    ).astype(np.uint8) * 255
                else:
                    mask_u8 = (raw_m > 0.45).astype(np.uint8) * 255
            else:
                mask_u8 = np.zeros((h, w), dtype=np.uint8)
                mask_u8[y1:y2, x1:x2] = 255

            mask_area = float(np.count_nonzero(mask_u8 > 127))
            # Ignore micro noise blobs unless high confidence
            if mask_area < img_area * 0.00008 and conf < 0.45:
                continue

            face_sim = self.face_matcher.score_person_crop(rgb, (x1, y1, x2, y2))
            poly = extract_normalized_polygon(mask_u8)

            people.append(
                DetectedPerson(
                    person_id=pid,
                    bbox=(x1, y1, x2, y2),
                    confidence=round(conf, 3),
                    mask=mask_u8,
                    face_similarity=round(face_sim, 3) if face_sim is not None else None,
                    polygon_norm=poly,
                )
            )
            pid += 1

        if self.device.type == "cuda":
            torch.cuda.empty_cache()

        return people

    def analyze_image(
        self,
        image_path: str,
        config: ProcessConfig,
        use_cache: bool = True,
    ) -> Tuple[AnalysisResult, np.ndarray, ImageMetadata]:
        """Detect all people and classify Bride/Groom vs Background without inpainting yet."""
        cache_key = (
            f"{image_path}|{config.detector_model}|{config.detect_imgsz}|"
            f"{config.conf_threshold:.2f}|{config.refine_edges_sam2}|"
            f"{'|'.join(self.face_matcher.reference_paths)}"
        )

        if use_cache and cache_key in self._analysis_cache:
            analysis, rgb, meta = self._analysis_cache[cache_key]
            self._analysis_cache.move_to_end(cache_key)
            # Re-run fast classification in case only mode/face_threshold changed
            classify_wedding_subjects(
                rgb,
                analysis.people,
                mode=config.mode,
                face_threshold=config.face_threshold,
            )
            return analysis, rgb, meta

        t0 = time.perf_counter()
        rgb, meta = load_image_full_res(Path(image_path))

        with self._gpu_lock:
            people = self._detect_people_masks(rgb, config)

        classify_wedding_subjects(
            rgb,
            people,
            mode=config.mode,
            face_threshold=config.face_threshold,
        )
        dt = round(time.perf_counter() - t0, 2)
        analysis = AnalysisResult(
            image_path=image_path,
            width=meta.width,
            height=meta.height,
            people=people,
            detect_seconds=dt,
        )

        if use_cache:
            self._analysis_cache[cache_key] = (analysis, rgb, meta)
            while len(self._analysis_cache) > self._cache_limit:
                self._analysis_cache.popitem(last=False)

        return analysis, rgb, meta

    def build_masks(
        self,
        h: int,
        w: int,
        people: List[DetectedPerson],
        config: ProcessConfig,
        keep_ids_override: Optional[Set[int]] = None,
        extra_remove_mask: Optional[np.ndarray] = None,
        extra_keep_mask: Optional[np.ndarray] = None,
    ) -> Tuple[np.ndarray, np.ndarray, int, int]:
        """Build full-res (remove_mask, shield_mask) honoring adaptive dilation, shadows, and Bride/Groom shield."""
        remove_mask = np.zeros((h, w), dtype=np.uint8)
        keep_mask = np.zeros((h, w), dtype=np.uint8)

        kept_count = 0
        removed_count = 0

        for p in people:
            is_keep = (p.person_id in keep_ids_override) if keep_ids_override is not None else p.keep
            if is_keep:
                kept_count += 1
                keep_mask = cv2.bitwise_or(keep_mask, p.mask)
            else:
                removed_count += 1
                x1, y1, x2, y2 = p.bbox
                bw = max(1, x2 - x1)
                bh = max(1, y2 - y1)
                # Adaptive dilation scaled to this specific person's size
                base_dim = min(bw, bh)
                dil_px = int(round(base_dim * (config.mask_expand / 100.0) * 1.6))
                dil_px = max(4, min(48, dil_px))
                kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (dil_px * 2 + 1, dil_px * 2 + 1))

                # Dilate locally inside padded ROI (much faster at 24MP–45MP than full-frame dilate!)
                pad = dil_px + int(bh * 0.12) + 8
                rx1 = max(0, x1 - pad)
                ry1 = max(0, y1 - pad)
                rx2 = min(w, x2 + pad)
                ry2 = min(h, y2 + pad)

                local_m = p.mask[ry1:ry2, rx1:rx2]
                local_dil = cv2.dilate(local_m, kernel, iterations=1)

                # Optional gentle ground-shadow pad directly under the removed person's feet
                if config.remove_shadows and bh >= 40:
                    shadow_h = max(4, min(40, int(bh * 0.065)))
                    sx_center = int(((x1 + x2) * 0.5) - rx1)
                    sy_bottom = min(local_dil.shape[0] - 1, (y2 - ry1) + int(shadow_h * 0.35))
                    ax_w = max(6, int(bw * 0.36))
                    cv2.ellipse(
                        local_dil,
                        (sx_center, sy_bottom),
                        (ax_w, shadow_h),
                        0,
                        0,
                        360,
                        255,
                        -1,
                    )

                remove_mask[ry1:ry2, rx1:rx2] = cv2.bitwise_or(remove_mask[ry1:ry2, rx1:rx2], local_dil)

        # Apply optional manual user brush additions
        if extra_remove_mask is not None:
            if extra_remove_mask.shape[:2] != (h, w):
                extra_remove_mask = cv2.resize(extra_remove_mask, (w, h), interpolation=cv2.INTER_NEAREST)
            remove_mask = cv2.bitwise_or(remove_mask, (extra_remove_mask > 127).astype(np.uint8) * 255)

        if extra_keep_mask is not None:
            if extra_keep_mask.shape[:2] != (h, w):
                extra_keep_mask = cv2.resize(extra_keep_mask, (w, h), interpolation=cv2.INTER_NEAREST)
            keep_mask = cv2.bitwise_or(keep_mask, (extra_keep_mask > 127).astype(np.uint8) * 255)

        # Build strict Bride & Groom shield mask scaled cleanly to photo resolution
        shield_mask = keep_mask
        if config.protect_margin > 0 and np.any(keep_mask):
            res_scale = max(h, w) / 4000.0
            m_px = max(2, min(32, int(round(config.protect_margin * res_scale))))
            k_shield = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (m_px * 2 + 1, m_px * 2 + 1))
            shield_mask = cv2.dilate(keep_mask, k_shield, iterations=1)

        # Guarantee zero pixels inside Bride/Groom shield are ever marked for removal
        remove_mask[shield_mask > 127] = 0
        return remove_mask, shield_mask, kept_count, removed_count

    def process_image(
        self,
        image_path: str,
        output_path: Optional[str],
        config: ProcessConfig,
        keep_ids_override: Optional[Set[int]] = None,
        extra_remove_mask: Optional[np.ndarray] = None,
        extra_keep_mask: Optional[np.ndarray] = None,
        use_cache: bool = False,
    ) -> dict:
        """Run full pipeline on one image and optionally save to output_path at 100% original resolution."""
        t0 = time.perf_counter()
        analysis, rgb, meta = self.analyze_image(image_path, config, use_cache=use_cache)
        h, w = rgb.shape[:2]

        remove_mask, shield_mask, kept_count, removed_count = self.build_masks(
            h=h,
            w=w,
            people=analysis.people,
            config=config,
            keep_ids_override=keep_ids_override,
            extra_remove_mask=extra_remove_mask,
            extra_keep_mask=extra_keep_mask,
        )

        has_anything_to_remove = bool(np.any(remove_mask > 127))

        if not has_anything_to_remove:
            result_rgb = rgb
            saved_path: Optional[Path] = None
            if output_path:
                out_p = Path(output_path)
                out_p.parent.mkdir(parents=True, exist_ok=True)
                # Bit-for-bit copy when nothing was removed and format preserved!
                if config.preserve_original_format and Path(image_path).suffix.lower() == out_p.suffix.lower():
                    shutil.copy2(image_path, str(out_p))
                    saved_path = out_p
                else:
                    saved_path = save_image_full_res(
                        result_rgb,
                        out_p,
                        meta,
                        jpeg_quality=config.jpeg_quality,
                        preserve_format=config.preserve_original_format,
                    )
            return {
                "result_rgb": result_rgb,
                "saved_path": str(saved_path) if saved_path else None,
                "width": w,
                "height": h,
                "total_people": len(analysis.people),
                "kept_people": kept_count,
                "removed_people": removed_count,
                "modified": False,
                "seconds": round(time.perf_counter() - t0, 2),
            }

        with self._gpu_lock:
            result_rgb = self.inpainter.inpaint_full_resolution(
                orig_rgb=rgb,
                remove_mask=remove_mask,
                shield_mask=shield_mask,
                max_crop_size=config.max_crop_size,
                two_pass=config.two_pass,
                match_grain=config.match_grain,
                feather_px=max(8, min(18, int(max(h, w) * 0.003))),
            )

        saved_path = None
        if output_path:
            saved_path = save_image_full_res(
                result_rgb,
                Path(output_path),
                meta,
                jpeg_quality=config.jpeg_quality,
                preserve_format=config.preserve_original_format,
            )

        return {
            "result_rgb": result_rgb,
            "saved_path": str(saved_path) if saved_path else None,
            "width": w,
            "height": h,
            "total_people": len(analysis.people),
            "kept_people": kept_count,
            "removed_people": removed_count,
            "modified": True,
            "seconds": round(time.perf_counter() - t0, 2),
        }
