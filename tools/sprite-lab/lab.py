"""Animation experiment: render each technique on a test set and write contact sheets.

    python3 lab.py <sprite-dir> <out-dir>

Outputs, per sheet of 8 sprites:
  sheet-N.gif      animated grid, one row per sprite, one column per technique
  strip-<id>.png   still filmstrips (written with --strips) for frame-by-frame inspection
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

import spritelib as sl

# Chosen to be awkward: smallest, largest, tallest, widest, floating, plus ordinary bipeds/quadrupeds.
TEST_SET = [
    "0025", "0001", "0004", "0007", "0133", "0143", "0094", "0150",
    "0201", "0602", "0175", "0173", "0250", "0643", "0249", "0644",
    "0358", "0594", "0505", "0161", "0333", "0264", "0074", "0081",
]
FRAMES = 24  # one loop
FRAME_MS = 90
SCALE = 2
BG = (38, 44, 58, 255)
COLUMNS = ["still", "A breathe", "B breathe", "A hop", "B hop", "B lean", "C blink", "C head tilt"]


def breathe_a(img, a, t):
    s = math.sin(2 * math.pi * t)
    return sl.affine_nn(img, a, sx=1 - 0.025 * s, sy=1 + 0.035 * s)


def breathe_b(img, a, t):
    # 4 phases: rest, in (+1 row), rest, out (-1 row). Same seam row every time, so no shimmer.
    phase = int(t * 4) % 4
    n = (0, 1, 0, -1)[phase]
    return sl.squash_rows(img, a, n)


def _hop_curve(t):
    """Returns (height 0..1, squash -1..1) for anticipation, flight, landing, settle."""
    if t < 0.15:   # crouch
        return 0.0, -t / 0.15
    if t < 0.25:   # launch
        return 0.0, -1 + 2 * (t - 0.15) / 0.10
    if t < 0.65:   # flight
        u = (t - 0.25) / 0.40
        return 4 * u * (1 - u), 1 - u
    if t < 0.80:   # land
        return 0.0, -(1 - abs((t - 0.725) / 0.075))
    return 0.0, 0.0


def hop_a(img, a, t):
    hgt, sq = _hop_curve(t)
    return sl.affine_nn(img, a, sx=1 - 0.10 * sq, sy=1 + 0.14 * sq, dy=-18 * hgt)


def hop_b(img, a, t):
    hgt, sq = _hop_curve(t)
    n = int(round(sq * max(2, a.height * 0.08)))
    return sl.shift(sl.squash(img, a, n), 0, -int(round(18 * hgt)))


def lean_b(img, a, t):
    px = int(round(3 * math.sin(2 * math.pi * t)))
    return sl.lean(img, a, px)


def blink_c(img, a, t):
    return sl.blink(img, a)[0] if 0.45 < t < 0.60 else img


def tilt_c(img, a, t):
    px = int(round(1.5 * math.sin(2 * math.pi * t)))
    return sl.head_tilt(img, a, px)


TECHNIQUES = [lambda i, a, t: i, breathe_a, breathe_b, hop_a, hop_b, lean_b, blink_c, tilt_c]


def cell(frame: np.ndarray) -> Image.Image:
    bg = Image.new("RGBA", (sl.STAGE, sl.STAGE), BG)
    bg.alpha_composite(Image.fromarray(frame))
    return bg.resize((sl.STAGE * SCALE, sl.STAGE * SCALE), Image.NEAREST)


def render_sheet(ids: list[str], sprite_dir: Path, out: Path, strips: bool) -> None:
    c = sl.STAGE * SCALE
    header = 18
    label_w = 44
    w = label_w + c * len(TECHNIQUES)
    h = header + c * len(ids)
    stages = []
    for sid in ids:
        img = sl.load(sprite_dir / f"{sid}.png")
        stages.append(sl.on_stage(img, sl.analyze(img)))
    frames = []
    for f in range(FRAMES):
        t = f / FRAMES
        sheet = Image.new("RGBA", (w, h), (20, 22, 30, 255))
        d = ImageDraw.Draw(sheet)
        for ci, name in enumerate(COLUMNS):
            d.text((label_w + ci * c + 4, 3), name, fill=(230, 230, 230, 255))
        for ri, (sid, (img, a)) in enumerate(zip(ids, stages)):
            d.text((4, header + ri * c + c // 2), sid, fill=(230, 230, 230, 255))
            for ci, fn in enumerate(TECHNIQUES):
                sheet.paste(cell(fn(img, a, t)), (label_w + ci * c, header + ri * c))
        frames.append(sheet.convert("P", palette=Image.ADAPTIVE, colors=128))
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=FRAME_MS, loop=0)
    if strips:
        for sid, (img, a) in zip(ids, stages):
            write_strip(sid, img, a, out.parent)


def write_strip(sid: str, img, a, out_dir: Path) -> None:
    """One PNG per sprite: rows = techniques, columns = 8 evenly spaced frames, at 3x."""
    n, s = 8, 3
    c = sl.STAGE * s
    strip = Image.new("RGBA", (c * n, c * (len(TECHNIQUES) - 1)), (20, 22, 30, 255))
    for ri, fn in enumerate(TECHNIQUES[1:]):
        for k in range(n):
            bg = Image.new("RGBA", (sl.STAGE, sl.STAGE), BG)
            bg.alpha_composite(Image.fromarray(fn(img, a, k / n)))
            strip.paste(bg.resize((c, c), Image.NEAREST), (k * c, ri * c))
    strip.save(out_dir / f"strip-{sid}.png")


def main() -> None:
    args = [x for x in sys.argv[1:] if not x.startswith("--")]
    sprite_dir, out_dir = Path(args[0]), Path(args[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    strips = "--strips" in sys.argv
    for i in range(0, len(TEST_SET), 8):
        render_sheet(TEST_SET[i:i + 8], sprite_dir, out_dir / f"sheet-{i // 8 + 1}.gif", strips)
        print("wrote", out_dir / f"sheet-{i // 8 + 1}.gif")


if __name__ == "__main__":
    main()
