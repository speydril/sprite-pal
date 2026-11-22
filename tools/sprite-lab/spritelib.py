"""Shared sprite analysis and pixel-animation primitives for the sprite lab.

Everything works on RGBA uint8 arrays of shape (H, W, 4). The primitives here are the
reference implementation; the Android app ports whichever ones the experiment keeps.
"""
from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image

STAGE = 128  # square working canvas, larger than the 96 px sprite so hops and leans fit


@dataclass(frozen=True)
class Analysis:
    left: int
    top: int
    right: int  # exclusive
    bottom: int  # exclusive; the feet baseline
    com_x: float  # centre of opaque mass
    com_y: float
    foot_x: float  # centre of the opaque run on the lowest rows

    @property
    def width(self) -> int:
        return self.right - self.left

    @property
    def height(self) -> int:
        return self.bottom - self.top


def load(path: Path) -> np.ndarray:
    return np.array(Image.open(path).convert("RGBA"))


def analyze(img: np.ndarray) -> Analysis:
    mask = img[..., 3] > 0
    ys, xs = np.nonzero(mask)
    if len(ys) == 0:
        raise ValueError("empty sprite")
    top, bottom = int(ys.min()), int(ys.max()) + 1
    left, right = int(xs.min()), int(xs.max()) + 1
    # Feet: opaque pixels in the lowest 3 rows.
    foot = mask[max(top, bottom - 3):bottom]
    fx = np.nonzero(foot)[1]
    return Analysis(left, top, right, bottom, float(xs.mean()), float(ys.mean()), float(fx.mean()))


def on_stage(img: np.ndarray, a: Analysis) -> tuple[np.ndarray, Analysis]:
    """Centre the sprite horizontally on the stage with its feet 8 px above the stage floor."""
    stage = np.zeros((STAGE, STAGE, 4), np.uint8)
    crop = img[a.top:a.bottom, a.left:a.right]
    dx = STAGE // 2 - round(a.foot_x - a.left)
    dx = min(max(dx, 0), STAGE - a.width)
    dy = (STAGE - 8) - a.height
    stage[dy:dy + a.height, dx:dx + a.width] = crop
    return stage, analyze(stage)


# ---------------------------------------------------------------- technique A: low-res stage

def affine_nn(img: np.ndarray, a: Analysis, sx=1.0, sy=1.0, shear=0.0, dx=0.0, dy=0.0) -> np.ndarray:
    """Scale/shear about the feet, nearest-neighbour, staying on the sprite's own pixel grid."""
    h, w = img.shape[:2]
    ax, ay = a.foot_x, float(a.bottom)
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    # Inverse map each destination pixel centre back into the source.
    v = (yy + 0.5 - ay - dy) / sy
    u = (xx + 0.5 - ax - dx - shear * v) / sx
    src_x = np.floor(u + ax).astype(int)
    src_y = np.floor(v + ay).astype(int)
    ok = (src_x >= 0) & (src_x < w) & (src_y >= 0) & (src_y < h)
    out = np.zeros_like(img)
    out[ok] = img[src_y[ok], src_x[ok]]
    return out


# ---------------------------------------------------------------- technique B: row/column operations

def _line_cost(img: np.ndarray, axis: int) -> np.ndarray:
    """Cost of duplicating/removing line i: how different it is from line i+1 (lower = safer)."""
    a = img.astype(np.int32)
    if axis == 0:
        d = np.abs(a[1:] - a[:-1]).sum(axis=(1, 2))
    else:
        d = np.abs(a[:, 1:] - a[:, :-1]).sum(axis=(0, 2))
    return d


def pick_rows(img: np.ndarray, a: Analysis, n: int, lo=0.30, hi=0.80) -> list[int]:
    """n rows in the body band whose neighbours are most alike, spread apart."""
    cost = _line_cost(img, 0)
    r0 = a.top + int(a.height * lo)
    r1 = max(r0 + 1, a.top + int(a.height * hi))
    cand = sorted(range(r0, min(r1, len(cost))), key=lambda r: cost[r])
    chosen: list[int] = []
    gap = max(2, (r1 - r0) // (n + 1))
    for r in cand:
        if all(abs(r - c) >= gap for c in chosen):
            chosen.append(r)
        if len(chosen) == n:
            break
    for r in cand:  # relax spacing if the band is too short
        if len(chosen) == n:
            break
        if r not in chosen:
            chosen.append(r)
    return sorted(chosen)


def pick_cols(img: np.ndarray, a: Analysis, n: int) -> list[int]:
    cost = _line_cost(img, 1)
    c0 = a.left + int(a.width * 0.25)
    c1 = max(c0 + 1, a.left + int(a.width * 0.75))
    cand = sorted(range(c0, min(c1, len(cost))), key=lambda c: cost[c])
    chosen: list[int] = []
    gap = max(2, (c1 - c0) // (n + 1))
    for c in cand:
        if all(abs(c - k) >= gap for k in chosen):
            chosen.append(c)
        if len(chosen) == n:
            break
    for c in cand:
        if len(chosen) == n:
            break
        if c not in chosen:
            chosen.append(c)
    return sorted(chosen)


def squash_rows(img: np.ndarray, a: Analysis, n: int, rows: list[int] | None = None) -> np.ndarray:
    """n < 0 removes |n| rows (shorter), n > 0 duplicates n rows (taller). Feet stay put."""
    if n == 0:
        return img
    rows = rows if rows is not None else pick_rows(img, a, abs(n))
    rows = rows[:abs(n)]
    out = img
    if n < 0:
        keep = [r for r in range(img.shape[0]) if r not in rows]
        body = img[keep]
        pad = np.zeros((len(rows),) + img.shape[1:], np.uint8)
        out = np.concatenate([pad, body], axis=0)  # everything above the cut drops down
    else:
        order = []
        for r in range(img.shape[0]):
            order.append(r)
            if r in rows:
                order.append(r)
        out = img[order][len(rows):]  # everything above the seam rises
    return out


def widen_cols(img: np.ndarray, a: Analysis, n: int) -> np.ndarray:
    """n > 0 duplicates n columns (wider), n < 0 removes them. Stays centred on the feet."""
    if n == 0:
        return img
    cols = pick_cols(img, a, abs(n))
    w = img.shape[1]
    if n > 0:
        order = []
        for c in range(w):
            order.append(c)
            if c in cols:
                order.append(c)
        wide = img[:, order]
        off = sum(1 for c in cols if c < a.foot_x)
        return wide[:, off:off + w]
    keep = [c for c in range(w) if c not in cols]
    narrow = img[:, keep]
    off = sum(1 for c in cols if c < a.foot_x)
    out = np.zeros_like(img)
    out[:, off:off + narrow.shape[1]] = narrow
    return out


def squash(img: np.ndarray, a: Analysis, n: int) -> np.ndarray:
    """Volume-ish preserving squash (n<0: shorter and wider) or stretch (n>0: taller, thinner)."""
    out = squash_rows(img, a, n)
    side = -n * a.width / max(a.height, 1)
    return widen_cols(out, a, int(round(side)))


def lean(img: np.ndarray, a: Analysis, px: int) -> np.ndarray:
    """Shift rows sideways in whole pixels, growing from 0 at the feet to px at the top."""
    out = np.zeros_like(img)
    for y in range(a.top, a.bottom):
        t = (a.bottom - 1 - y) / max(a.height - 1, 1)
        s = int(round(px * t))
        out[y] = np.roll(img[y], s, axis=0)
    return out


def shift(img: np.ndarray, dx: int, dy: int) -> np.ndarray:
    out = np.zeros_like(img)
    h, w = img.shape[:2]
    ys0, ys1 = max(0, dy), min(h, h + dy)
    xs0, xs1 = max(0, dx), min(w, w + dx)
    out[ys0:ys1, xs0:xs1] = img[ys0 - dy:ys1 - dy, xs0 - dx:xs1 - dx]
    return out


# ---------------------------------------------------------------- technique C: heuristic features

def luma(img: np.ndarray) -> np.ndarray:
    rgb = img[..., :3].astype(np.float32)
    return 0.299 * rgb[..., 0] + 0.587 * rgb[..., 1] + 0.114 * rgb[..., 2]


def find_eyes(img: np.ndarray, a: Analysis) -> list[tuple[int, int, int, int]]:
    """Guess eye boxes: small near-white blobs touching near-black pixels, in the upper body.

    Returns boxes (x0, y0, x1, y1), exclusive. Deliberately simple: the experiment is whether
    a rule this cheap is reliable across hundreds of sprites.
    """
    opaque = img[..., 3] > 0
    lu = luma(img)
    rgb = img[..., :3].astype(np.int32)
    sat = rgb.max(axis=2) - rgb.min(axis=2)
    white = opaque & (lu > 225) & (sat < 30)
    dark = opaque & (lu < 75)
    h, w = white.shape
    seen = np.zeros_like(white)
    boxes = []
    limit_y = a.top + int(a.height * 0.65)
    for y in range(a.top, limit_y):
        for x in range(a.left, a.right):
            if not white[y, x] or seen[y, x]:
                continue
            stack, blob = [(y, x)], []
            seen[y, x] = True
            while stack:
                cy, cx = stack.pop()
                blob.append((cy, cx))
                for ny, nx in ((cy + 1, cx), (cy - 1, cx), (cy, cx + 1), (cy, cx - 1)):
                    if 0 <= ny < h and 0 <= nx < w and white[ny, nx] and not seen[ny, nx]:
                        seen[ny, nx] = True
                        stack.append((ny, nx))
            if not (1 <= len(blob) <= 10):
                continue
            by = [p[0] for p in blob]
            bx = [p[1] for p in blob]
            y0, y1, x0, x1 = min(by), max(by) + 1, min(bx), max(bx) + 1
            ring = dark[max(0, y0 - 1):y1 + 1, max(0, x0 - 1):x1 + 1]
            if ring.sum() >= 2:
                boxes.append((x0 - 1, y0 - 1, x1 + 1, y1 + 1))
    return boxes


def blink(img: np.ndarray, a: Analysis) -> tuple[np.ndarray, int]:
    """Close guessed eyes: fill each box with its darkest colour on the middle row, skin elsewhere."""
    out = img.copy()
    boxes = find_eyes(img, a)
    lu = luma(img)
    for x0, y0, x1, y1 in boxes:
        x0, y0 = max(x0, 0), max(y0, 0)
        region = img[y0:y1, x0:x1].reshape(-1, 4)
        rl = lu[y0:y1, x0:x1].reshape(-1)
        op = region[:, 3] > 0
        if op.sum() < 3:
            continue
        darkest = region[op][rl[op].argmin()]
        # "Skin" = most common opaque colour just outside the box.
        ring = img[max(0, y0 - 2):y1 + 2, max(0, x0 - 2):x1 + 2].reshape(-1, 4)
        ring = ring[(ring[:, 3] > 0)]
        ringl = 0.299 * ring[:, 0] + 0.587 * ring[:, 1] + 0.114 * ring[:, 2]
        mid = ring[(ringl > 75) & (ringl < 225)]
        if len(mid) == 0:
            continue
        cols, counts = np.unique(mid, axis=0, return_counts=True)
        skin = cols[counts.argmax()]
        my = (y0 + y1) // 2
        for y in range(y0 + 1, y1 - 1):
            for x in range(x0 + 1, x1 - 1):
                if img[y, x, 3] > 0:
                    out[y, x] = darkest if y == my else skin
    return out, len(boxes)


def neck_row(img: np.ndarray, a: Analysis) -> int:
    """Narrowest opaque row between 25% and 60% of the height: a guess at head/body split."""
    mask = img[..., 3] > 0
    widths = mask.sum(axis=1)
    r0 = a.top + int(a.height * 0.25)
    r1 = a.top + int(a.height * 0.60)
    return r0 + int(np.argmin(widths[r0:max(r1, r0 + 1)]))


def head_tilt(img: np.ndarray, a: Analysis, px: int) -> np.ndarray:
    out = img.copy()
    n = neck_row(img, a)
    out[:n] = np.roll(img[:n], px, axis=1)
    return out
