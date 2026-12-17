"""Optional Bride & Groom Face Recognition using OpenCV YuNet + SFace (zero C++ build deps)."""

from __future__ import annotations

import logging
from pathlib import Path
from typing import List, Optional, Tuple

import cv2
import numpy as np
from PIL import Image, ImageOps

from .models_manager import ensure_model_file

logger = logging.getLogger("wedding_remover.face")


def _load_rgb_pil(path: Path) -> np.ndarray:
    with Image.open(path) as img:
        img = ImageOps.exif_transpose(img).convert("RGB")
        return np.array(img, dtype=np.uint8)


class FaceMatcher:
    """Detects and matches faces of the Bride & Groom from optional reference photos."""

    def __init__(self) -> None:
        self._detector: Optional[cv2.FaceDetectorYN] = None
        self._recognizer: Optional[cv2.FaceRecognizerSF] = None
        self._ref_embeddings: List[np.ndarray] = []
        self._ref_paths: List[str] = []

    def _ensure_loaded(self) -> None:
        if self._detector is not None and self._recognizer is not None:
            return
        yunet_path = ensure_model_file("face_detection_yunet_2023mar.onnx")
        sface_path = ensure_model_file("face_recognition_sface_2021dec.onnx")
        self._detector = cv2.FaceDetectorYN.create(
            str(yunet_path),
            "",
            (320, 320),
            score_threshold=0.65,
            nms_threshold=0.3,
            top_k=50,
        )
        self._recognizer = cv2.FaceRecognizerSF.create(str(sface_path), "")

    def _extract_faces_from_bgr(self, bgr: np.ndarray, max_dim: int = 1280) -> List[Tuple[np.ndarray, float]]:
        """Return list of (embedding, confidence) for all faces found in bgr image."""
        self._ensure_loaded()
        assert self._detector is not None and self._recognizer is not None

        h, w = bgr.shape[:2]
        if h < 20 or w < 20:
            return []

        scale = 1.0
        if max(h, w) > max_dim:
            scale = max_dim / float(max(h, w))
            resized = cv2.resize(bgr, (max(32, int(w * scale)), max(32, int(h * scale))), interpolation=cv2.INTER_AREA)
        elif max(h, w) < 160:
            scale = 320.0 / float(max(h, w))
            resized = cv2.resize(bgr, (max(32, int(w * scale)), max(32, int(h * scale))), interpolation=cv2.INTER_CUBIC)
        else:
            resized = bgr

        rh, rw = resized.shape[:2]
        self._detector.setInputSize((rw, rh))
        _, faces = self._detector.detect(resized)

        results: List[Tuple[np.ndarray, float]] = []
        if faces is None or len(faces) == 0:
            return results

        for face in faces:
            conf = float(face[-1])
            try:
                aligned = self._recognizer.alignCrop(resized, face)
                feat = self._recognizer.feature(aligned)
                results.append((feat.copy(), conf))
            except Exception as exc:
                logger.debug("Face align/feature skipped: %s", exc)
        return results

    def set_references(self, image_paths: List[str]) -> dict:
        """Extract and cache face embeddings from 1 or more bride/groom reference photos."""
        clean_paths = [p for p in image_paths if p and Path(p).exists()]
        if not clean_paths:
            self._ref_embeddings = []
            self._ref_paths = []
            return {"count": 0, "files": []}

        self._ensure_loaded()
        embeddings: List[np.ndarray] = []
        loaded_files: List[dict] = []

        for p_str in clean_paths:
            p = Path(p_str)
            try:
                rgb = _load_rgb_pil(p)
                bgr = cv2.cvtColor(rgb, cv2.COLOR_RGB2BGR)
                faces = self._extract_faces_from_bgr(bgr, max_dim=1400)
                # Keep up to top 2 largest/confident faces per reference image
                faces.sort(key=lambda item: item[1], reverse=True)
                for feat, _ in faces[:2]:
                    embeddings.append(feat)
                loaded_files.append({"path": p_str, "name": p.name, "faces_found": len(faces[:2])})
            except Exception as exc:
                logger.warning("Failed reading reference photo %s: %s", p_str, exc)
                loaded_files.append({"path": p_str, "name": p.name, "faces_found": 0, "error": str(exc)})

        self._ref_embeddings = embeddings
        self._ref_paths = clean_paths
        return {"count": len(embeddings), "files": loaded_files}

    @property
    def has_references(self) -> bool:
        return len(self._ref_embeddings) > 0

    @property
    def reference_paths(self) -> List[str]:
        return list(self._ref_paths)

    def score_person_crop(self, full_rgb: np.ndarray, bbox: Tuple[int, int, int, int]) -> Optional[float]:
        """Return max cosine similarity [0..1] against reference faces inside person's upper body, or None if no face found."""
        if not self._ref_embeddings:
            return None

        self._ensure_loaded()
        assert self._recognizer is not None

        h, w = full_rgb.shape[:2]
        x1, y1, x2, y2 = bbox
        bw = max(1, x2 - x1)
        bh = max(1, y2 - y1)

        # Upper 55% of person bbox (head + shoulders) with slight padding
        pad_x = int(bw * 0.15)
        pad_y = int(bh * 0.10)
        cx1 = max(0, x1 - pad_x)
        cy1 = max(0, y1 - pad_y)
        cx2 = min(w, x2 + pad_x)
        cy2 = min(h, y1 + int(bh * 0.58) + pad_y)

        if (cx2 - cx1) < 20 or (cy2 - cy1) < 20:
            return None

        crop_bgr = cv2.cvtColor(full_rgb[cy1:cy2, cx1:cx2], cv2.COLOR_RGB2BGR)
        faces = self._extract_faces_from_bgr(crop_bgr, max_dim=640)
        if not faces:
            return None

        best_sim = -1.0
        for feat, _ in faces:
            for ref in self._ref_embeddings:
                sim = float(
                    self._recognizer.match(feat, ref, cv2.FaceRecognizerSF_FR_COSINE)
                )
                if sim > best_sim:
                    best_sim = sim

        return max(0.0, best_sim) if best_sim >= 0.0 else None
