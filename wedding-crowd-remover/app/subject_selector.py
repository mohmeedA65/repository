"""Smart Wedding Subject Selector: distinguishes Bride & Groom from background crowd."""

from __future__ import annotations

from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

import cv2
import numpy as np


@dataclass
class DetectedPerson:
    """Single detected person instance with mask, geometry, and wedding scoring."""

    person_id: int
    bbox: Tuple[int, int, int, int]  # (x1, y1, x2, y2) at full image resolution
    confidence: float
    mask: np.ndarray  # uint8 0/255 at full image resolution
    area_ratio: float = 0.0
    height_ratio: float = 0.0
    sharpness_score: float = 0.0
    center_score: float = 0.0
    ground_score: float = 0.0
    attire_bonus: float = 0.0
    edge_penalty: float = 0.0
    face_similarity: Optional[float] = None
    face_matched: bool = False
    dominance_score: float = 0.0
    keep: bool = False
    reason: str = ""
    polygon_norm: List[List[float]] = field(default_factory=list)


def _compute_sharpness_map(rgb_small: np.ndarray) -> np.ndarray:
    """Compute local focus/sharpness energy map using Sobel + Laplacian magnitude."""
    gray = cv2.cvtColor(rgb_small, cv2.COLOR_RGB2GRAY).astype(np.float32)
    lap = np.abs(cv2.Laplacian(gray, cv2.CV_32F, ksize=3))
    gx = cv2.Sobel(gray, cv2.CV_32F, 1, 0, ksize=3)
    gy = cv2.Sobel(gray, cv2.CV_32F, 0, 1, ksize=3)
    grad = np.sqrt(gx * gx + gy * gy)
    return 0.55 * lap + 0.45 * (grad * 0.25)


def _white_bridal_dress_ratio(rgb_small: np.ndarray, mask_small: np.ndarray) -> float:
    """Subtle bridal gown cue: proportion of clean bright low-saturation pixels inside person."""
    pts = mask_small > 127
    count = int(np.count_nonzero(pts))
    if count < 50:
        return 0.0
    hsv = cv2.cvtColor(rgb_small, cv2.COLOR_RGB2HSV)
    s_ch = hsv[:, :, 1][pts]
    v_ch = hsv[:, :, 2][pts]
    white_like = (s_ch < 48) & (v_ch > 188)
    return float(np.count_nonzero(white_like)) / float(count)


def _boxes_proximity(b1: Tuple[int, int, int, int], b2: Tuple[int, int, int, int], img_w: int) -> float:
    """Return 1.0 if two people overlap or stand right next to each other, decaying to 0."""
    x1, y1, x2, y2 = b1
    ax1, ay1, ax2, ay2 = b2

    # Horizontal gap between boxes (0 if overlapping)
    dx = max(0, max(x1 - ax2, ax1 - x2))
    dy = max(0, max(y1 - ay2, ay1 - y2))

    ref_w = max(float(x2 - x1 + ax2 - ax1) * 0.5, img_w * 0.06)
    dist = float(np.hypot(dx, dy)) / ref_w
    if dist <= 0.15:
        return 1.0
    if dist >= 1.25:
        return 0.0
    return max(0.0, 1.0 - (dist - 0.15) / 1.10)


def extract_normalized_polygon(mask: np.ndarray, max_points: int = 48) -> List[List[float]]:
    """Extract a lightweight simplified normalized polygon [[x, y], ...] for UI overlay."""
    h, w = mask.shape[:2]
    # Downscale for super-fast contour extraction
    scale = min(1.0, 640.0 / float(max(h, w)))
    if scale < 1.0:
        ms = cv2.resize(mask, (max(1, int(w * scale)), max(1, int(h * scale))), interpolation=cv2.INTER_NEAREST)
    else:
        ms = mask
    sh, sw = ms.shape[:2]
    contours, _ = cv2.findContours(ms, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not contours:
        return []
    largest = max(contours, key=cv2.contourArea)
    peri = cv2.arcLength(largest, True)
    approx = cv2.approxPolyDP(largest, 0.008 * peri, True)
    pts = approx.reshape(-1, 2)
    if len(pts) > max_points:
        idx = np.linspace(0, len(pts) - 1, max_points, dtype=int)
        pts = pts[idx]
    return [[round(float(x) / sw, 4), round(float(y) / sh, 4)] for x, y in pts]


def classify_wedding_subjects(
    full_rgb: np.ndarray,
    people: List[DetectedPerson],
    mode: str = "auto",
    face_threshold: float = 0.35,
    min_remove_area_ratio: float = 0.0,
) -> List[DetectedPerson]:
    """Score every detected person and decide who is KEEP (Bride/Groom) vs REMOVE (Background).

    Modes:
      - 'auto': Smart wedding mode — keeps 1 or 2 dominant foreground subjects (+ face matches)
      - 'couple': Always keeps top 2 foreground subjects (+ face matches)
      - 'single': Keeps only top 1 foreground subject (+ face matches)
      - 'face_only': Keeps matched faces; falls back to 'auto' on backshots (no face match)
      - 'remove_all': Marks ALL detected people for removal (empty venue / decor shots)
    """
    if not people:
        return people

    h, w = full_rgb.shape[:2]
    img_area = float(h * w)

    # Downscale once for fast sharpness + attire analysis
    analysis_scale = min(1.0, 1024.0 / float(max(h, w)))
    aw = max(32, int(w * analysis_scale))
    ah = max(32, int(h * analysis_scale))
    rgb_small = cv2.resize(full_rgb, (aw, ah), interpolation=cv2.INTER_AREA)
    sharp_map = _compute_sharpness_map(rgb_small)

    raw_sharpness: List[float] = []
    max_area = 1e-9
    max_height = 1e-9

    for p in people:
        x1, y1, x2, y2 = p.bbox
        bw = max(1, x2 - x1)
        bh = max(1, y2 - y1)
        p.height_ratio = float(bh) / float(h)
        mask_px = float(np.count_nonzero(p.mask > 127))
        p.area_ratio = mask_px / img_area
        max_area = max(max_area, p.area_ratio)
        max_height = max(max_height, p.height_ratio)

        # Downscaled mask for sharpness & bridal dress check
        m_small = cv2.resize(p.mask, (aw, ah), interpolation=cv2.INTER_NEAREST)
        # Slightly erode to avoid measuring background edge contrast
        eroded = cv2.erode(m_small, np.ones((5, 5), np.uint8), iterations=1)
        roi = eroded > 127
        if int(np.count_nonzero(roi)) < 25:
            roi = m_small > 127

        if int(np.count_nonzero(roi)) > 10:
            # Top 35% highest-gradient pixels inside person (captures face/dress/suit crisp details)
            vals = sharp_map[roi]
            k = max(5, int(len(vals) * 0.35))
            top_vals = np.partition(vals, -k)[-k:]
            sharp_val = float(np.mean(top_vals))
        else:
            sharp_val = 0.0
        raw_sharpness.append(sharp_val)

        # Center composition weight (wedding subjects live near center or rule-of-thirds)
        cx = ((x1 + x2) * 0.5) / float(w)
        cy = ((y1 + y2) * 0.5) / float(h)
        dx_center = abs(cx - 0.5) / 0.5  # 0 at center, 1 at border
        dy_center = abs(cy - 0.54) / 0.54
        p.center_score = float(np.exp(-1.6 * (dx_center ** 2) - 0.5 * (dy_center ** 2)))

        # Ground proximity (people closer to bottom of frame are usually foreground)
        p.ground_score = min(1.0, float(y2) / float(h))

        # Edge-clip penalty for partial bystanders cut off at far left/right border
        touches_left = x1 <= int(w * 0.012)
        touches_right = x2 >= int(w * 0.988)
        if (touches_left or touches_right) and dx_center > 0.65 and p.area_ratio < 0.16:
            p.edge_penalty = 0.28
        else:
            p.edge_penalty = 0.0

        # Subtle wedding dress bonus (bright low-sat fabric covering >= 18% of figure)
        white_ratio = _white_bridal_dress_ratio(rgb_small, m_small)
        if white_ratio >= 0.18 and p.height_ratio >= 0.20:
            p.attire_bonus = min(0.14, (white_ratio - 0.15) * 0.35)
        else:
            p.attire_bonus = 0.0

        # Face match status
        if p.face_similarity is not None and p.face_similarity >= face_threshold:
            p.face_matched = True
        else:
            p.face_matched = False

    max_sharp = max(raw_sharpness) if raw_sharpness else 1.0
    max_sharp = max(max_sharp, 1e-6)

    for p, raw_s in zip(people, raw_sharpness):
        p.sharpness_score = min(1.0, raw_s / max_sharp)
        rel_area = min(1.0, p.area_ratio / max_area)
        rel_height = min(1.0, p.height_ratio / max_height)

        # Multi-signal foreground dominance score
        score = (
            0.34 * rel_area
            + 0.26 * rel_height
            + 0.20 * p.sharpness_score
            + 0.14 * p.center_score
            + 0.06 * p.ground_score
            + p.attire_bonus
            - p.edge_penalty
        )
        if p.face_matched:
            score += 1.50

        p.dominance_score = round(float(score), 4)
        p.keep = False
        p.reason = "شخص في الخلفية"

    if mode == "remove_all":
        for p in people:
            p.keep = False
            p.reason = "مسح الكل"
        return people

    # Sort descending by dominance score
    ordered = sorted(people, key=lambda x: x.dominance_score, reverse=True)

    # First, always protect explicitly matched faces
    matched_ids = set()
    for p in ordered:
        if p.face_matched:
            p.keep = True
            p.reason = f"تطابق وجه العرسان ({p.face_similarity:.2f})"
            matched_ids.add(p.person_id)

    effective_mode = mode
    if mode == "face_only":
        if matched_ids:
            # Faces matched successfully!
            return people
        # Backshot fallback so couple is never accidentally erased
        effective_mode = "auto"

    if effective_mode == "single":
        if not matched_ids and ordered:
            ordered[0].keep = True
            ordered[0].reason = "الشخص الرئيسي"
        return people

    if effective_mode == "couple":
        # Ensure at least top 2 are kept
        kept_count = len(matched_ids)
        # Re-rank candidates considering proximity to #1 subject
        anchor = ordered[0]
        if not anchor.keep:
            anchor.keep = True
            anchor.reason = "العريس/العروسة (الأساسي)"
            kept_count += 1

        if kept_count < 2 and len(ordered) >= 2:
            candidates = [p for p in ordered if not p.keep]
            def partner_score(cand: DetectedPerson) -> float:
                prox = _boxes_proximity(anchor.bbox, cand.bbox, w)
                h_sim = min(cand.height_ratio, anchor.height_ratio) / max(anchor.height_ratio, 1e-6)
                return cand.dominance_score + 0.28 * prox + 0.12 * h_sim
            candidates.sort(key=partner_score, reverse=True)
            best_partner = candidates[0]
            # Still guard against protecting a tiny distant background dot if solo photo forced to couple
            if best_partner.height_ratio >= anchor.height_ratio * 0.30 or best_partner.area_ratio >= anchor.area_ratio * 0.12:
                best_partner.keep = True
                best_partner.reason = "الشريك (العريس/العروسة)"
        return people

    # Default 'auto' smart wedding mode: keeps #1 always, and keeps #2 if genuinely part of the couple
    anchor = ordered[0]
    if not anchor.keep:
        anchor.keep = True
        anchor.reason = "العريس/العروسة (الأساسي)"

    if len(ordered) >= 2:
        # Check if there is a clear second main subject (the partner)
        candidates = [p for p in ordered if not p.keep]
        if candidates:
            def partner_rank(cand: DetectedPerson) -> Tuple[float, float]:
                prox = _boxes_proximity(anchor.bbox, cand.bbox, w)
                return (cand.dominance_score + 0.30 * prox, prox)

            candidates.sort(key=lambda c: partner_rank(c)[0], reverse=True)
            second = candidates[0]
            prox = _boxes_proximity(anchor.bbox, second.bbox, w)
            h_ratio = second.height_ratio / max(anchor.height_ratio, 1e-6)
            a_ratio = second.area_ratio / max(anchor.area_ratio, 1e-6)

            is_partner = (
                (prox >= 0.35 and h_ratio >= 0.50 and second.sharpness_score >= 0.32)
                or (h_ratio >= 0.65 and a_ratio >= 0.32 and second.sharpness_score >= 0.45 and second.edge_penalty == 0.0)
                or (second.dominance_score >= anchor.dominance_score * 0.72 and h_ratio >= 0.55)
            )
            if is_partner:
                second.keep = True
                second.reason = "العريس/العروسة (الشريك)"

    return people
