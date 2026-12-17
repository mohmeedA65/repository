"""FastAPI local studio server for Wedding Crowd Remover."""

from __future__ import annotations

import base64
import io
import logging
import os
import subprocess
import sys
import threading
import time
import urllib.parse
from pathlib import Path
from typing import Dict, List, Optional, Set

import cv2
import numpy as np
from fastapi import FastAPI, HTTPException, Query
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, JSONResponse, Response
from fastapi.staticfiles import StaticFiles
from PIL import Image, ImageOps
from pydantic import BaseModel, Field

from .models_manager import get_system_info
from .pipeline import HAS_RAWPY, RAW_EXTS, SUPPORTED_EXTS, ProcessConfig, WeddingCrowdRemover, load_image_full_res

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
)
logger = logging.getLogger("wedding_remover.server")

STATIC_DIR = Path(__file__).resolve().parent / "static"

app = FastAPI(title="Wedding Crowd Remover Studio", version="1.0.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

engine = WeddingCrowdRemover()


# ---------------------------------------------------------------------------
# Request / State Schemas
# ---------------------------------------------------------------------------

class ConfigPayload(BaseModel):
    mode: str = "auto"
    detector_model: str = "yolo11l-seg.pt"
    detect_imgsz: int = 1280
    conf_threshold: float = 0.22
    refine_edges_sam2: bool = False
    mask_expand: float = 1.8
    protect_margin: int = 6
    remove_shadows: bool = True
    max_crop_size: int = 1280
    two_pass: bool = False
    match_grain: bool = True
    face_threshold: float = 0.35
    jpeg_quality: int = 98
    preserve_original_format: bool = True

    def to_process_config(self) -> ProcessConfig:
        return ProcessConfig(**self.model_dump())


class FolderScanRequest(BaseModel):
    folder_path: str
    include_subfolders: bool = False


class AnalyzeRequest(BaseModel):
    image_path: str
    config: ConfigPayload = Field(default_factory=ConfigPayload)


class ProcessSingleRequest(BaseModel):
    image_path: str
    output_folder: str
    config: ConfigPayload = Field(default_factory=ConfigPayload)
    keep_ids: Optional[List[int]] = None
    extra_remove_b64: Optional[str] = None
    extra_keep_b64: Optional[str] = None


class BatchStartRequest(BaseModel):
    input_folder: str
    output_folder: str
    include_subfolders: bool = False
    skip_existing: bool = False
    config: ConfigPayload = Field(default_factory=ConfigPayload)
    file_paths: Optional[List[str]] = None


class ReferencesRequest(BaseModel):
    image_paths: List[str] = Field(default_factory=list)


class OpenFolderRequest(BaseModel):
    folder_path: str


# ---------------------------------------------------------------------------
# Batch Job Manager
# ---------------------------------------------------------------------------

class BatchState:
    def __init__(self) -> None:
        self.lock = threading.Lock()
        self.running = False
        self.stop_requested = False
        self.status_message = "جاهز للبدء"
        self.total = 0
        self.completed = 0
        self.failed = 0
        self.skipped = 0
        self.current_file = ""
        self.current_index = 0
        self.started_at = 0.0
        self.avg_seconds = 0.0
        self.eta_seconds = 0.0
        self.output_folder = ""
        self.results: List[dict] = []
        self.last_preview_input = ""
        self.last_preview_output = ""

    def snapshot(self) -> dict:
        with self.lock:
            return {
                "running": self.running,
                "stop_requested": self.stop_requested,
                "status_message": self.status_message,
                "total": self.total,
                "completed": self.completed,
                "failed": self.failed,
                "skipped": self.skipped,
                "current_file": self.current_file,
                "current_index": self.current_index,
                "avg_seconds": round(self.avg_seconds, 2),
                "eta_seconds": round(self.eta_seconds, 1),
                "output_folder": self.output_folder,
                "last_preview_input": self.last_preview_input,
                "last_preview_output": self.last_preview_output,
                "results": list(self.results),
            }


batch_state = BatchState()
warmup_state = {"running": False, "message": "", "progress": 0.0, "ready": False, "error": ""}


# ---------------------------------------------------------------------------
# Native Windows File/Folder Pickers (isolated subprocess avoids COM issues)
# ---------------------------------------------------------------------------

def _run_tk_dialog(code: str) -> str:
    """Run a topmost tkinter file/folder dialog in a clean child Python process (UTF-8 safe for Arabic paths)."""
    env = dict(os.environ)
    env["PYTHONIOENCODING"] = "utf-8"
    proc = subprocess.run(
        [sys.executable, "-X", "utf8", "-c", code],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        env=env,
        timeout=300,
    )
    return (proc.stdout or "").strip()


def _pick_folder_dialog(title: str = "اختر فولدر الصور") -> str:
    safe_title = title.replace('"', "")
    code = (
        "import tkinter as tk; from tkinter import filedialog; "
        "r = tk.Tk(); r.withdraw(); r.attributes('-topmost', True); "
        f"p = filedialog.askdirectory(title='{safe_title}'); "
        "r.destroy(); print(p or '')"
    )
    return _run_tk_dialog(code)


def _pick_images_dialog(title: str = "اختر صور المرجع للعرسان") -> List[str]:
    safe_title = title.replace('"', "")
    code = (
        "import json, tkinter as tk; from tkinter import filedialog; "
        "r = tk.Tk(); r.withdraw(); r.attributes('-topmost', True); "
        f"ps = filedialog.askopenfilenames(title='{safe_title}', "
        "filetypes=[('Images', '*.jpg *.jpeg *.png *.tif *.tiff *.webp *.bmp')]); "
        "r.destroy(); print(json.dumps(list(ps)))"
    )
    out = _run_tk_dialog(code)
    if not out:
        return []
    import json
    try:
        return json.loads(out)
    except Exception:
        return []


def _scan_images(folder: Path, recursive: bool = False) -> List[Path]:
    if not folder.exists() or not folder.is_dir():
        return []
    iterator = folder.rglob("*") if recursive else folder.iterdir()
    files = [
        p for p in iterator
        if p.is_file() and p.suffix.lower() in SUPPORTED_EXTS
    ]
    files.sort(key=lambda p: p.name.lower())
    return files


def _decode_mask_b64(b64_str: Optional[str]) -> Optional[np.ndarray]:
    if not b64_str:
        return None
    if "," in b64_str:
        b64_str = b64_str.split(",", 1)[1]
    raw = base64.b64decode(b64_str)
    im = Image.open(io.BytesIO(raw))
    # Use alpha channel if RGBA PNG brush canvas, else grayscale luminance
    if im.mode == "RGBA":
        arr = np.array(im.split()[3], dtype=np.uint8)
    else:
        arr = np.array(im.convert("L"), dtype=np.uint8)
    return (arr > 32).astype(np.uint8) * 255


# ---------------------------------------------------------------------------
# API Endpoints
# ---------------------------------------------------------------------------

@app.get("/api/system")
def api_system():
    info = get_system_info()
    info["warmup"] = dict(warmup_state)
    info["references_count"] = len(engine.face_matcher.reference_paths)
    info["reference_paths"] = engine.face_matcher.reference_paths
    return info


@app.post("/api/warmup")
def api_warmup(detector_model: str = "yolo11l-seg.pt"):
    if warmup_state["running"]:
        return {"started": False, "state": warmup_state}

    def _worker():
        warmup_state.update({"running": True, "message": "جاري تجهيز موديلات الذكاء الاصطناعي...", "progress": 5.0, "error": ""})
        try:
            def _cb(msg: str, pct: float):
                warmup_state["message"] = msg
                warmup_state["progress"] = round(pct, 1)

            engine.warmup_models(detector_model=detector_model, progress_cb=_cb)
            warmup_state.update({"running": False, "ready": True, "progress": 100.0, "message": "الموديلات جاهزة!"})
        except Exception as exc:
            logger.exception("Model warmup failed")
            warmup_state.update({"running": False, "error": str(exc), "message": f"خطأ في تجهيز الموديلات: {exc}"})

    threading.Thread(target=_worker, daemon=True).start()
    return {"started": True, "state": warmup_state}


@app.get("/api/pick/folder")
def api_pick_folder(title: str = "اختر الفولدر"):
    selected = _pick_folder_dialog(title)
    return {"path": selected}


@app.get("/api/pick/images")
def api_pick_images(title: str = "اختر صور المرجع للعرسان"):
    selected = _pick_images_dialog(title)
    return {"paths": selected}


@app.post("/api/open_folder")
def api_open_folder(req: OpenFolderRequest):
    p = Path(req.folder_path)
    if not p.exists():
        raise HTTPException(status_code=404, detail="المسار غير موجود")
    try:
        if os.name == "nt":
            os.startfile(str(p))  # type: ignore[attr-defined]
        else:
            subprocess.Popen(["xdg-open", str(p)])
        return {"ok": True}
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc))


@app.post("/api/folder/scan")
def api_scan_folder(req: FolderScanRequest):
    folder = Path(req.folder_path)
    if not folder.exists() or not folder.is_dir():
        raise HTTPException(status_code=400, detail="مسار الفولدر غير صحيح أو غير موجود")
    files = _scan_images(folder, recursive=req.include_subfolders)
    suggested_output = str(folder.parent / f"{folder.name}_cleaned")
    items = [
        {
            "path": str(p),
            "name": p.name,
            "rel_path": str(p.relative_to(folder)),
            "size_mb": round(p.stat().st_size / (1024 * 1024), 2),
        }
        for p in files
    ]
    return {
        "folder": str(folder),
        "suggested_output": suggested_output,
        "count": len(items),
        "files": items,
    }


@app.post("/api/references")
def api_set_references(req: ReferencesRequest):
    try:
        res = engine.face_matcher.set_references(req.image_paths)
        return {"ok": True, **res}
    except Exception as exc:
        logger.exception("Reference face setup error")
        raise HTTPException(status_code=500, detail=f"تعذر قراءة صور المرجع: {exc}")


@app.get("/api/image")
def api_get_image(
    path: str = Query(...),
    max_dim: int = Query(1600, ge=120, le=4096),
):
    """Serve fast downscaled preview JPEG of any local image (never modifies original)."""
    p = Path(path)
    if not p.exists() or not p.is_file():
        raise HTTPException(status_code=404, detail="الصورة غير موجودة")
    try:
        if HAS_RAWPY and p.suffix.lower() in RAW_EXTS:
            rgb, _ = load_image_full_res(p)
            im = Image.fromarray(rgb, mode="RGB")
        else:
            im = Image.open(p)
            im = ImageOps.exif_transpose(im).convert("RGB")
        w, h = im.size
        if max(w, h) > max_dim:
            im.thumbnail((max_dim, max_dim), Image.Resampling.LANCZOS)
        buf = io.BytesIO()
        im.save(buf, format="JPEG", quality=88)
        return Response(
            content=buf.getvalue(),
            media_type="image/jpeg",
            headers={"Cache-Control": "no-store"},
        )
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc))


@app.post("/api/analyze")
def api_analyze(req: AnalyzeRequest):
    p = Path(req.image_path)
    if not p.exists():
        raise HTTPException(status_code=404, detail="الصورة غير موجودة")
    try:
        cfg = req.config.to_process_config()
        analysis, _, _ = engine.analyze_image(str(p), cfg, use_cache=True)
        w, h = analysis.width, analysis.height
        people_json = []
        for person in analysis.people:
            x1, y1, x2, y2 = person.bbox
            people_json.append(
                {
                    "person_id": person.person_id,
                    "bbox_norm": [
                        round(x1 / w, 4),
                        round(y1 / h, 4),
                        round(x2 / w, 4),
                        round(y2 / h, 4),
                    ],
                    "polygon_norm": person.polygon_norm,
                    "confidence": person.confidence,
                    "dominance_score": person.dominance_score,
                    "sharpness_score": round(person.sharpness_score, 3),
                    "face_similarity": person.face_similarity,
                    "face_matched": person.face_matched,
                    "keep": person.keep,
                    "reason": person.reason,
                }
            )
        return {
            "image_path": str(p),
            "width": w,
            "height": h,
            "detect_seconds": analysis.detect_seconds,
            "people": people_json,
        }
    except Exception as exc:
        logger.exception("Analyze failed for %s", req.image_path)
        raise HTTPException(status_code=500, detail=f"فشل تحليل الصورة: {exc}")


@app.post("/api/process_single")
def api_process_single(req: ProcessSingleRequest):
    src = Path(req.image_path)
    if not src.exists():
        raise HTTPException(status_code=404, detail="الصورة غير موجودة")
    out_dir = Path(req.output_folder)
    out_dir.mkdir(parents=True, exist_ok=True)
    out_path = out_dir / src.name

    try:
        cfg = req.config.to_process_config()
        keep_override: Optional[Set[int]] = set(req.keep_ids) if req.keep_ids is not None else None
        extra_rem = _decode_mask_b64(req.extra_remove_b64)
        extra_keep = _decode_mask_b64(req.extra_keep_b64)

        res = engine.process_image(
            image_path=str(src),
            output_path=str(out_path),
            config=cfg,
            keep_ids_override=keep_override,
            extra_remove_mask=extra_rem,
            extra_keep_mask=extra_keep,
            use_cache=True,
        )
        return {
            "ok": True,
            "input_path": str(src),
            "saved_path": res["saved_path"],
            "width": res["width"],
            "height": res["height"],
            "total_people": res["total_people"],
            "kept_people": res["kept_people"],
            "removed_people": res["removed_people"],
            "modified": res["modified"],
            "seconds": res["seconds"],
        }
    except Exception as exc:
        logger.exception("Single process failed for %s", req.image_path)
        raise HTTPException(status_code=500, detail=f"فشلت المعالجة: {exc}")


@app.post("/api/batch/start")
def api_batch_start(req: BatchStartRequest):
    with batch_state.lock:
        if batch_state.running:
            raise HTTPException(status_code=409, detail="هناك عملية معالجة جماعية قيد التشغيل حالياً")

    in_dir = Path(req.input_folder)
    out_dir = Path(req.output_folder)
    if not in_dir.exists() or not in_dir.is_dir():
        raise HTTPException(status_code=400, detail="فولدر الصور غير موجود")
    if in_dir.resolve() == out_dir.resolve():
        raise HTTPException(status_code=400, detail="لا يمكن الحفظ في نفس فولدر الصور الأصلية — اختر فولدر حفظ مختلف لحماية صورك")

    if req.file_paths:
        files = [Path(fp) for fp in req.file_paths if Path(fp).exists()]
    else:
        files = _scan_images(in_dir, recursive=req.include_subfolders)

    if not files:
        raise HTTPException(status_code=400, detail="لا توجد صور مدعومة داخل هذا الفولدر")

    out_dir.mkdir(parents=True, exist_ok=True)
    cfg = req.config.to_process_config()

    with batch_state.lock:
        batch_state.running = True
        batch_state.stop_requested = False
        batch_state.status_message = "جاري تجهيز الموديلات وبدء المعالجة..."
        batch_state.total = len(files)
        batch_state.completed = 0
        batch_state.failed = 0
        batch_state.skipped = 0
        batch_state.current_file = ""
        batch_state.current_index = 0
        batch_state.started_at = time.perf_counter()
        batch_state.avg_seconds = 0.0
        batch_state.eta_seconds = 0.0
        batch_state.output_folder = str(out_dir)
        batch_state.results = []
        batch_state.last_preview_input = ""
        batch_state.last_preview_output = ""

    def _batch_worker():
        processed_times: List[float] = []
        try:
            def _warm_cb(msg: str, _pct: float):
                with batch_state.lock:
                    batch_state.status_message = msg

            engine.warmup_models(detector_model=cfg.detector_model, progress_cb=_warm_cb)

            for idx, src in enumerate(files, start=1):
                with batch_state.lock:
                    if batch_state.stop_requested:
                        batch_state.status_message = f"تم الإيقاف بعد معالجة {batch_state.completed} من {batch_state.total} صورة"
                        break
                    batch_state.current_index = idx
                    batch_state.current_file = src.name
                    batch_state.status_message = f"جاري معالجة ({idx}/{len(files)}): {src.name}"

                try:
                    rel = src.relative_to(in_dir)
                except ValueError:
                    rel = Path(src.name)
                dest = out_dir / rel
                if not cfg.preserve_original_format:
                    dest = dest.with_suffix(".jpg")

                if req.skip_existing and dest.exists():
                    with batch_state.lock:
                        batch_state.skipped += 1
                        batch_state.completed += 1
                        batch_state.results.append(
                            {
                                "name": src.name,
                                "input_path": str(src),
                                "output_path": str(dest),
                                "status": "skipped",
                                "removed_people": 0,
                                "kept_people": 0,
                                "seconds": 0.0,
                            }
                        )
                    continue

                try:
                    res = engine.process_image(
                        image_path=str(src),
                        output_path=str(dest),
                        config=cfg,
                        use_cache=False,
                    )
                    processed_times.append(res["seconds"])
                    avg_s = sum(processed_times) / len(processed_times)
                    remaining = max(0, len(files) - idx)

                    with batch_state.lock:
                        batch_state.completed += 1
                        batch_state.avg_seconds = avg_s
                        batch_state.eta_seconds = avg_s * remaining
                        batch_state.last_preview_input = str(src)
                        batch_state.last_preview_output = res["saved_path"] or str(dest)
                        batch_state.results.append(
                            {
                                "name": src.name,
                                "input_path": str(src),
                                "output_path": res["saved_path"] or str(dest),
                                "status": "cleaned" if res["modified"] else "already_clean",
                                "width": res["width"],
                                "height": res["height"],
                                "total_people": res["total_people"],
                                "kept_people": res["kept_people"],
                                "removed_people": res["removed_people"],
                                "seconds": res["seconds"],
                            }
                        )
                except Exception as exc:
                    logger.exception("Batch item failed: %s", src)
                    with batch_state.lock:
                        batch_state.failed += 1
                        batch_state.completed += 1
                        batch_state.results.append(
                            {
                                "name": src.name,
                                "input_path": str(src),
                                "output_path": "",
                                "status": "error",
                                "error": str(exc),
                                "seconds": 0.0,
                            }
                        )

            with batch_state.lock:
                if not batch_state.stop_requested:
                    batch_state.status_message = (
                        f"اكتملت المعالجة بنجاح! ({batch_state.completed - batch_state.failed} صورة جاهزة بجودتها الأصلية)"
                    )
                batch_state.eta_seconds = 0.0
        except Exception as exc:
            logger.exception("Batch fatal error")
            with batch_state.lock:
                batch_state.status_message = f"حدث خطأ: {exc}"
        finally:
            with batch_state.lock:
                batch_state.running = False

    threading.Thread(target=_batch_worker, daemon=True).start()
    return {"started": True, "total": len(files), "output_folder": str(out_dir)}


@app.get("/api/batch/status")
def api_batch_status():
    return batch_state.snapshot()


@app.post("/api/batch/stop")
def api_batch_stop():
    with batch_state.lock:
        if batch_state.running:
            batch_state.stop_requested = True
            batch_state.status_message = "جاري الإيقاف بعد انتهاء الصورة الحالية..."
    return {"ok": True}


@app.get("/favicon.ico")
def favicon():
    return Response(status_code=204)


# Serve static frontend
app.mount("/static", StaticFiles(directory=str(STATIC_DIR)), name="static")


@app.get("/")
def serve_index():
    return FileResponse(str(STATIC_DIR / "index.html"))
