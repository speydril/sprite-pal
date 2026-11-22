"""Close-up key-frame panels for judging pixel quality (the GIF sheets are for judging motion).

    python3 inspect_frames.py <sprite-dir> <out-dir> [id ...]

One PNG per group of 4 sprites; each row is a sprite, each column a key frame, cropped to the
sprite and enlarged so individual pixels are visible.
"""
from __future__ import annotations

import sys
from pathlib import Path

from PIL import Image, ImageDraw

import lab
import spritelib as sl

KEYS = [
    ("still", lambda i, a: i),
    ("A in", lambda i, a: lab.breathe_a(i, a, 0.25)),
    ("B in", lambda i, a: sl.squash_rows(i, a, 1)),
    ("A out", lambda i, a: lab.breathe_a(i, a, 0.75)),
    ("B out", lambda i, a: sl.squash_rows(i, a, -1)),
    ("A crouch", lambda i, a: lab.hop_a(i, a, 0.15)),
    ("B crouch", lambda i, a: lab.hop_b(i, a, 0.15)),
    ("A stretch", lambda i, a: sl.affine_nn(i, a, sx=0.90, sy=1.14)),
    ("B stretch", lambda i, a: sl.squash(i, a, int(round(max(2, a.height * 0.08))))),
    ("B lean", lambda i, a: sl.lean(i, a, 3)),
    ("C blink", lambda i, a: sl.blink(i, a)[0]),
    ("C tilt", lambda i, a: sl.head_tilt(i, a, 2)),
]
CELL = 168


def panel(ids: list[str], sprite_dir: Path, out: Path) -> None:
    head = 16
    sheet = Image.new("RGBA", (CELL * len(KEYS), head + CELL * len(ids)), (20, 22, 30, 255))
    d = ImageDraw.Draw(sheet)
    for ci, (name, _) in enumerate(KEYS):
        d.text((ci * CELL + 4, 2), name, fill=(230, 230, 230, 255))
    for ri, sid in enumerate(ids):
        raw = sl.load(sprite_dir / f"{sid}.png")
        img, a = sl.on_stage(raw, sl.analyze(raw))
        m = 8
        box = (max(0, a.left - m), max(0, a.top - m - 6), min(sl.STAGE, a.right + m), min(sl.STAGE, a.bottom + 2))
        bw, bh = box[2] - box[0], box[3] - box[1]
        k = max(1, min(CELL // bw, CELL // bh))
        for ci, (_, fn) in enumerate(KEYS):
            bg = Image.new("RGBA", (sl.STAGE, sl.STAGE), lab.BG)
            bg.alpha_composite(Image.fromarray(fn(img, a)))
            crop = bg.crop(box).resize((bw * k, bh * k), Image.NEAREST)
            sheet.paste(crop, (ci * CELL + (CELL - bw * k) // 2, head + ri * CELL + (CELL - bh * k)))
        d.text((2, head + ri * CELL + 2), sid, fill=(255, 220, 120, 255))
    sheet.save(out)


def main() -> None:
    sprite_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
    ids = sys.argv[3:] or lab.TEST_SET
    out_dir.mkdir(parents=True, exist_ok=True)
    for i in range(0, len(ids), 4):
        out = out_dir / f"keys-{i // 4 + 1}.png"
        panel(ids[i:i + 4], sprite_dir, out)
        print("wrote", out)


if __name__ == "__main__":
    main()
