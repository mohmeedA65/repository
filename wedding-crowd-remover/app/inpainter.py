"""Full-Resolution Zero-Quality-Loss Big-LaMa Crop & Paste Inpainter."""

from __future__ import annotations

import logging
import math
from typing import List, Optional, Tuple

import cv2
import numpy as np
import torch

from .models_manager import ensure_model_file, get_device

logger = logging.getLogger("wedding_remover.inpainter")


def _pad_to_mod(img: np.ndarray, mod: int = 8) -> Tuple[np.ndarray, int, int]:
    h, w = img.shape[:2]
    pad_h = (mod - (h % mod)) % mod
    pad_w = (mod - (w % mod)) % mod
    if pad_h == 0 and pad_w == 0:
        return img, 0, 0
    padded = cv2.copyMakeBorder(img, 0, pad_h, 0, pad_w, cv2.BORDER_REFLECT_101)
    return padded, pad_h, pad_w


def _merge_boxes(boxes: List[Tuple[int, int, int, int]], gap: int = 24) -> List[Tuple[int, int, int, int]]:
    """Iteratively merge overlapping or near-touching bounding boxes."""
    if not boxes:
        return []
    merged = list(boxes)
    changed = True
    while changed:
        changed = False
        out: List[Tuple[int, int, int, int]] = []
        used = [False] * len(merged)
        for i in range(len(merged)):
            if used[i]:
                continue
            x1, y1, x2, y2 = merged[i]
            used[i] = True
            for j in range(i + 1, len(merged)):
                if used[j]:
                    continue
                ax1, ay1, ax2, ay2 = merged[j]
                if not (ax2 + gap < x1 or ax1 - gap > x2 or ay2 + gap < y1 or ay1 - gap > y2):
                    x1 = min(x1, ax1)
                    y1 = min(y1, ay1)
                    x2 = max(x2, ax2)
                    y2 = max(y2, ay2)
                    used[j] = True
                    changed = True
            out.append((x1, y1, x2, y2))
        merged = out
    return merged


def _match_local_grain(
    orig_crop: np.ndarray,
    inpainted_crop: np.ndarray,
    mask_bin: np.ndarray,
) -> np.ndarray:
    """Match subtle DSLR/high-ISO luminance grain from the untouched surround onto the inpainted area."""
    h, w = mask_bin.shape[:2]
    k_outer = max(15, min(61, int(min(h, w) * 0.08) | 1))
    outer = cv2.dilate(mask_bin, np.ones((k_outer, k_outer), np.uint8), iterations=1)
    ring = (outer > 127) & (mask_bin <= 127)
    inside = mask_bin > 127

    if int(np.count_nonzero(ring)) < 150 or int(np.count_nonzero(inside)) < 50:
        return inpainted_crop

    orig_gray = cv2.cvtColor(orig_crop, cv2.COLOR_RGB2GRAY).astype(np.float32)
    inp_gray = cv2.cvtColor(inpainted_crop, cv2.COLOR_RGB2GRAY).astype(np.float32)

    # High-pass residual isolates fine sensor grain without edges/textures dominating
    orig_hp = orig_gray - cv2.GaussianBlur(orig_gray, (5, 5), 1.0)
    inp_hp = inp_gray - cv2.GaussianBlur(inp_gray, (5, 5), 1.0)

    # Use MAD (median absolute deviation) -> robust noise sigma estimator ignoring strong edges
    ring_sigma = float(np.median(np.abs(orig_hp[ring])) * 1.4826)
    inp_sigma = float(np.median(np.abs(inp_hp[inside])) * 1.4826)

    diff_var = max(0.0, ring_sigma * ring_sigma - inp_sigma * inp_sigma)
    add_sigma = min(7.5, math.sqrt(diff_var))
    if add_sigma < 0.8:
        return inpainted_crop

    rng = np.random.default_rng(42)
    noise = rng.normal(0.0, add_sigma, size=(h, w, 1)).astype(np.float32)
    # Soften slightly to resemble real demosaiced DSLR grain
    noise[:, :, 0] = cv2.GaussianBlur(noise[:, :, 0], (3, 3), 0.55)
    noisy = np.clip(inpainted_crop.astype(np.float32) + noise, 0, 255).astype(np.uint8)
    return noisy


class BigLaMaInpainter:
    """Loads TorchScript Big-LaMa on CUDA (FP32 safe for GTX 1660 SUPER) and inpaints full-res crops."""

    def __init__(self) -> None:
        self.device = get_device()
        self._model: Optional[torch.jit.ScriptModule] = None

    def ensure_loaded(self, progress_cb=None) -> None:
        if self._model is not None:
            return
        model_path = ensure_model_file("big-lama.pt", progress_cb=progress_cb)
        logger.info("Loading Big-LaMa on %s from %s", self.device, model_path)
        self._model = torch.jit.load(str(model_path), map_location=self.device)
        self._model.eval()
        # Keep FP32 on GTX 16xx Turing GPUs to avoid half-precision NaN artifacts
        self._model.to(self.device)

    def _infer_single(self, crop_rgb: np.ndarray, crop_mask: np.ndarray) -> np.ndarray:
        """Run Big-LaMa forward pass on a single RGB crop + binary mask (0/255)."""
        self.ensure_loaded()
        assert self._model is not None

        h, w = crop_rgb.shape[:2]
        img_pad, pad_h, pad_w = _pad_to_mod(crop_rgb, 8)
        mask_pad, _, _ = _pad_to_mod(crop_mask, 8)

        img_t = (
            torch.from_numpy(img_pad)
            .permute(2, 0, 1)
            .unsqueeze(0)
            .to(device=self.device, dtype=torch.float32)
            / 255.0
        )
        mask_t = (
            torch.from_numpy((mask_pad > 127).astype(np.float32))
            .unsqueeze(0)
            .unsqueeze(0)
            .to(device=self.device, dtype=torch.float32)
        )

        with torch.inference_mode():
            out_t = self._model(img_t, mask_t)
            out_np = (
                out_t[0]
                .permute(1, 2, 0)
                .clamp(0.0, 255.0)
                .detach()
                .cpu()
                .numpy()
            )

        # Handle models that output [0..1] vs [0..255]
        if out_np.max() <= 1.5:
            out_np = out_np * 255.0
        out_u8 = np.clip(np.rint(out_np), 0, 255).astype(np.uint8)
        return out_u8[:h, :w]

    def inpaint_full_resolution(
        self,
        orig_rgb: np.ndarray,
        remove_mask: np.ndarray,
        shield_mask: Optional[np.ndarray] = None,
        max_crop_size: int = 1280,
        two_pass: bool = False,
        match_grain: bool = True,
        feather_px: int = 10,
    ) -> np.ndarray:
        """Inpaint ONLY the masked pixels at full resolution via Crop & Paste.

        Guarantees 100% bit-for-bit untouched pixels everywhere outside remove_mask
        and strict zero-modification inside shield_mask (the Bride & Groom).
        """
        self.ensure_loaded()

        mask_bin = (remove_mask > 127).astype(np.uint8) * 255
        if shield_mask is not None:
            mask_bin[shield_mask > 127] = 0

        if not np.any(mask_bin):
            return orig_rgb.copy()

        h, w = orig_rgb.shape[:2]
        result = orig_rgb.copy()

        # Find connected regions of removed people
        num_labels, _, stats, _ = cv2.connectedComponentsWithStats(mask_bin, connectivity=8)
        raw_boxes: List[Tuple[int, int, int, int]] = []

        for lbl in range(1, num_labels):
            area = int(stats[lbl, cv2.CC_STAT_AREA])
            if area < 16:
                continue
            bx = int(stats[lbl, cv2.CC_STAT_LEFT])
            by = int(stats[lbl, cv2.CC_STAT_TOP])
            bw = int(stats[lbl, cv2.CC_STAT_WIDTH])
            bh = int(stats[lbl, cv2.CC_STAT_HEIGHT])

            # Generous surrounding context so Big-LaMa sees real background textures
            pad_x = max(int(bw * 0.85), int(bh * 0.45), 140)
            pad_y = max(int(bh * 0.65), int(bw * 0.45), 140)
            x1 = max(0, bx - pad_x)
            y1 = max(0, by - pad_y)
            x2 = min(w, bx + bw + pad_x)
            y2 = min(h, by + bh + pad_y)
            raw_boxes.append((x1, y1, x2, y2))

        clusters = _merge_boxes(raw_boxes, gap=32)

        for x1, y1, x2, y2 in clusters:
            crop_img = result[y1:y2, x1:x2]
            crop_mask = mask_bin[y1:y2, x1:x2]
            ch, cw = crop_img.shape[:2]

            if not np.any(crop_mask):
                continue

            # Resize ONLY this crop if larger than safe VRAM crop size
            scale = 1.0
            if max(ch, cw) > max_crop_size:
                scale = max_crop_size / float(max(ch, cw))
                rw = max(64, int(round(cw * scale)))
                rh = max(64, int(round(ch * scale)))
                in_img = cv2.resize(crop_img, (rw, rh), interpolation=cv2.INTER_AREA)
                in_mask = cv2.resize(crop_mask, (rw, rh), interpolation=cv2.INTER_NEAREST)
                # Ensure tiny mask structures survive downscaling
                in_mask = cv2.dilate(in_mask, np.ones((3, 3), np.uint8), iterations=1)
            else:
                in_img = crop_img
                in_mask = crop_mask

            try:
                out_small = self._infer_single(in_img, in_mask)
                if two_pass:
                    # Second refinement pass on slightly shrunk interior for big crowds
                    mask_ratio = float(np.count_nonzero(in_mask > 127)) / float(in_mask.size)
                    if mask_ratio > 0.10:
                        k_erode = max(3, int(min(in_mask.shape[:2]) * 0.015) | 1)
                        inner_mask = cv2.erode(in_mask, np.ones((k_erode, k_erode), np.uint8), iterations=1)
                        if np.any(inner_mask):
                            out_small = self._infer_single(out_small, inner_mask)
            except torch.cuda.OutOfMemoryError:
                logger.warning("CUDA OOM on crop %dx%d — retrying at 896px", cw, ch)
                torch.cuda.empty_cache()
                s2 = 896.0 / float(max(ch, cw))
                rw2, rh2 = max(64, int(round(cw * s2))), max(64, int(round(ch * s2)))
                in_img2 = cv2.resize(crop_img, (rw2, rh2), interpolation=cv2.INTER_AREA)
                in_mask2 = cv2.resize(crop_mask, (rw2, rh2), interpolation=cv2.INTER_NEAREST)
                out_small = self._infer_single(in_img2, in_mask2)

            if out_small.shape[:2] != (ch, cw):
                inpainted = cv2.resize(out_small, (cw, ch), interpolation=cv2.INTER_LANCZOS4)
            else:
                inpainted = out_small

            if match_grain:
                inpainted = _match_local_grain(crop_img, inpainted, crop_mask)

            # Soft inward-feathered alpha mask so edges blend seamlessly without leaking outside mask
            alpha = (crop_mask > 127).astype(np.float32)
            f_radius = max(3, min(feather_px, int(min(ch, cw) * 0.06)))
            if f_radius % 2 == 0:
                f_radius += 1
            # Slight inward feathering: erode lightly then blur, clamp strictly to mask_bin
            if f_radius >= 5:
                eroded_alpha = cv2.erode(alpha, np.ones((3, 3), np.uint8), iterations=1)
                soft = cv2.GaussianBlur(eroded_alpha, (f_radius, f_radius), 0)
                alpha = np.where(crop_mask > 127, np.clip(soft * 1.15, 0.0, 1.0), 0.0)

            # Strictly zero out Bride & Groom shield inside this crop
            if shield_mask is not None:
                crop_shield = shield_mask[y1:y2, x1:x2] > 127
                alpha[crop_shield] = 0.0

            alpha_3 = alpha[:, :, None]
            blended = (
                crop_img.astype(np.float32) * (1.0 - alpha_3)
                + inpainted.astype(np.float32) * alpha_3
            )
            result[y1:y2, x1:x2] = np.clip(np.rint(blended), 0, 255).astype(np.uint8)

        if self.device.type == "cuda":
            torch.cuda.empty_cache()

        return result
