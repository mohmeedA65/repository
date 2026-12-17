"""Model downloading, caching, and GPU diagnostics for Wedding Crowd Remover."""

from __future__ import annotations

import logging
import os
import platform
import shutil
import threading
from pathlib import Path
from typing import Callable, Dict, Optional

import requests
import torch

logger = logging.getLogger("wedding_remover.models")

BASE_DIR = Path(__file__).resolve().parent.parent
MODELS_DIR = BASE_DIR / "models"
MODELS_DIR.mkdir(parents=True, exist_ok=True)

MODEL_REGISTRY: Dict[str, dict] = {
    "yolo11l-seg.pt": {
        "urls": [
            "https://huggingface.co/Ultralytics/YOLO11/resolve/main/yolo11l-seg.pt",
            "https://github.com/ultralytics/assets/releases/download/v8.3.0/yolo11l-seg.pt",
        ],
        "min_bytes": 40_000_000,
        "label": "YOLOv11-Large Person Segmentation",
    },
    "yolo11m-seg.pt": {
        "urls": [
            "https://huggingface.co/Ultralytics/YOLO11/resolve/main/yolo11m-seg.pt",
            "https://github.com/ultralytics/assets/releases/download/v8.3.0/yolo11m-seg.pt",
        ],
        "min_bytes": 30_000_000,
        "label": "YOLOv11-Medium Person Segmentation",
    },
    "big-lama.pt": {
        "urls": [
            "https://huggingface.co/gaspardbruno/BigLama/resolve/main/big-lama.pt",
            "https://github.com/enesmsahin/simple-lama-inpainting/releases/download/v0.1.0/big-lama.pt",
            "https://github.com/Sanster/models/releases/download/add_big_lama/big-lama.pt",
        ],
        "min_bytes": 150_000_000,
        "label": "Big-LaMa Inpainting",
    },
    "face_detection_yunet_2023mar.onnx": {
        "urls": [
            "https://github.com/opencv/opencv_zoo/raw/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx",
            "https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_detection_yunet/face_detection_yunet_2023mar.onnx",
        ],
        "min_bytes": 150_000,
        "label": "YuNet Face Detector",
    },
    "face_recognition_sface_2021dec.onnx": {
        "urls": [
            "https://github.com/opencv/opencv_zoo/raw/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx",
            "https://media.githubusercontent.com/media/opencv/opencv_zoo/main/models/face_recognition_sface/face_recognition_sface_2021dec.onnx",
        ],
        "min_bytes": 30_000_000,
        "label": "SFace Face Recognizer",
    },
}

_download_lock = threading.Lock()


def get_device() -> torch.device:
    """Return CUDA device if available and usable, else CPU."""
    if torch.cuda.is_available():
        try:
            # Quick sanity check that CUDA kernel execution works on this GPU
            t = torch.zeros(1, device="cuda")
            _ = (t + 1).item()
            return torch.device("cuda")
        except Exception as exc:
            logger.warning("CUDA detected but failed sanity check, falling back to CPU: %s", exc)
    return torch.device("cpu")


def get_system_info() -> dict:
    """Return hardware and model readiness info for the UI."""
    device = get_device()
    cuda_ok = device.type == "cuda"
    gpu_name = "CPU فقط"
    vram_total_gb = 0.0
    vram_free_gb = 0.0
    if cuda_ok:
        props = torch.cuda.get_device_properties(0)
        gpu_name = props.name
        vram_total_gb = round(props.total_memory / (1024 ** 3), 2)
        try:
            free_b, _ = torch.cuda.mem_get_info(0)
            vram_free_gb = round(free_b / (1024 ** 3), 2)
        except Exception:
            vram_free_gb = vram_total_gb

    models_status = {}
    for fname in (
        "yolo11l-seg.pt",
        "yolo11m-seg.pt",
        "sam2.1_t.pt",
        "big-lama.pt",
        "face_detection_yunet_2023mar.onnx",
        "face_recognition_sface_2021dec.onnx",
    ):
        p = MODELS_DIR / fname
        models_status[fname] = p.exists() and p.stat().st_size > 100_000

    return {
        "device": device.type,
        "cuda_available": cuda_ok,
        "gpu_name": gpu_name,
        "vram_total_gb": vram_total_gb,
        "vram_free_gb": vram_free_gb,
        "cpu": platform.processor() or platform.machine(),
        "torch_version": torch.__version__,
        "models_dir": str(MODELS_DIR),
        "models_ready": models_status,
    }


def ensure_model_file(
    filename: str,
    progress_cb: Optional[Callable[[str, float], None]] = None,
) -> Path:
    """Ensure a managed model exists locally; download atomically if missing."""
    if filename not in MODEL_REGISTRY:
        raise ValueError(f"Unknown managed model: {filename}")

    spec = MODEL_REGISTRY[filename]
    dest = MODELS_DIR / filename

    if dest.exists() and dest.stat().st_size >= spec["min_bytes"]:
        return dest

    with _download_lock:
        if dest.exists() and dest.stat().st_size >= spec["min_bytes"]:
            return dest

        tmp = dest.with_suffix(dest.suffix + ".part")
        last_err: Optional[Exception] = None

        for url in spec["urls"]:
            try:
                logger.info("Downloading %s from %s", filename, url)
                if progress_cb:
                    progress_cb(f"جاري تحميل موديل {spec['label']}...", 0.0)

                with requests.get(url, stream=True, timeout=60, allow_redirects=True) as resp:
                    resp.raise_for_status()
                    total = int(resp.headers.get("content-length") or 0)
                    downloaded = 0
                    with open(tmp, "wb") as f:
                        for chunk in resp.iter_content(chunk_size=1024 * 512):
                            if not chunk:
                                continue
                            f.write(chunk)
                            downloaded += len(chunk)
                            if progress_cb and total > 0:
                                pct = min(99.0, (downloaded / total) * 100.0)
                                progress_cb(f"جاري تحميل {spec['label']} ({pct:.0f}%)", pct)

                if tmp.stat().st_size < spec["min_bytes"]:
                    raise RuntimeError(
                        f"Downloaded file too small ({tmp.stat().st_size} bytes), likely invalid mirror"
                    )

                shutil.move(str(tmp), str(dest))
                if progress_cb:
                    progress_cb(f"تم تجهيز {spec['label']}", 100.0)
                logger.info("Downloaded %s successfully (%d bytes)", filename, dest.stat().st_size)
                return dest
            except Exception as exc:
                last_err = exc
                logger.warning("Failed downloading %s from %s: %s", filename, url, exc)
                if tmp.exists():
                    try:
                        tmp.unlink()
                    except OSError:
                        pass

        raise RuntimeError(f"فشل تحميل الموديل {filename}: {last_err}")
