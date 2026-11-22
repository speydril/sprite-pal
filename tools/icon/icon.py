"""Launcher icon: one pixel grid, rendered to a PNG preview and to Android vector drawables.

    python3 icon.py preview.png                    # look at it (circle, squircle, themed)
    python3 icon.py preview.png ../../app/src/main/res   # and write the drawables
"""
import sys
from PIL import Image, ImageDraw

GRID = [
    "......G.GG....",
    ".......GG.....",
    "...########...",
    "..##########..",
    ".############.",
    ".##E######E##.",
    ".##E######E##.",
    ".####M##M####.",
    ".#####MM#####.",
    ".############.",
    "..##########..",
    "...########...",
]
BODY, SHADE, EYE, LEAF = "#FFC53D", "#E0A21F", "#1B1404", "#5BD68A"
BG_TOP, BG_BOTTOM = "#2A2A34", "#131317"
CELL = 4            # dp per grid cell on the 108dp adaptive canvas
W, H = len(GRID[0]), len(GRID)
OX, OY = (108 - W * CELL) / 2, (108 - H * CELL) / 2 + 1

def colour(ch, row):
    if ch == "#": return SHADE if row >= H - 2 else BODY   # a darker belly line gives it weight
    return {"E": EYE, "M": EYE, "G": LEAF}.get(ch)

def runs(pred):
    """Horizontal runs of cells matching pred, as (x, y, w)."""
    out = []
    for y, line in enumerate(GRID):
        x = 0
        while x < W:
            if pred(line[x], y):
                x0 = x
                while x < W and pred(line[x], y): x += 1
                out.append((x0, y, x - x0))
            else:
                x += 1
    return out

def path(pred):
    return "".join(f"M{OX + x * CELL:g},{OY + y * CELL:g}h{w * CELL:g}v{CELL}h{-w * CELL:g}z" for x, y, w in runs(pred))

def vector(body):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n    android:height="108dp"\n    android:viewportWidth="108"\n    android:viewportHeight="108">\n'
            + body + "</vector>\n")

def p(fill, d):
    return f'    <path\n        android:fillColor="{fill}"\n        android:pathData="{d}" />\n'

def write(res):
    fg = (p(BODY, path(lambda c, y: c == "#" and y < H - 2)) + p(SHADE, path(lambda c, y: c == "#" and y >= H - 2))
          + p(LEAF, path(lambda c, y: c == "G")) + p(EYE, path(lambda c, y: c in "EM")))
    open(f"{res}/drawable/ic_launcher_foreground.xml", "w").write(vector(fg))
    # Themed icons take one colour: eyes and mouth are left as holes.
    open(f"{res}/drawable/ic_launcher_monochrome.xml", "w").write(vector(p("#FFFFFF", path(lambda c, y: c in "#G"))))
    bg = ('    <path android:pathData="M0,0h108v108h-108z">\n        <aapt:attr name="android:fillColor">\n'
          '            <gradient android:type="linear" android:startX="54" android:startY="0" android:endX="54" android:endY="108">\n'
          f'                <item android:offset="0" android:color="{BG_TOP}" />\n                <item android:offset="1" android:color="{BG_BOTTOM}" />\n'
          '            </gradient>\n        </aapt:attr>\n    </path>\n')
    open(f"{res}/drawable/ic_launcher_background.xml", "w").write(
        vector(bg).replace('xmlns:android="http://schemas.android.com/apk/res/android"',
                           'xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"'))

def preview(out):
    s = 6
    sheet = Image.new("RGB", (3 * 108 * s + 4 * 20, 108 * s + 40), "#808890")
    for i, shape in enumerate(("circle", "squircle", "mono")):
        im = Image.new("RGB", (108 * s, 108 * s))
        d = ImageDraw.Draw(im)
        for y in range(108 * s):
            t = y / (108 * s)
            a = [int(BG_TOP[k:k+2], 16) for k in (1, 3, 5)]; b = [int(BG_BOTTOM[k:k+2], 16) for k in (1, 3, 5)]
            d.line([(0, y), (108 * s, y)], fill=tuple(int(a[k] + (b[k] - a[k]) * t) for k in range(3)))
        if shape == "mono": d.rectangle([0, 0, 108 * s, 108 * s], fill="#DDE6F0")
        for y, line in enumerate(GRID):
            for x, ch in enumerate(line):
                c = colour(ch, y)
                if shape == "mono": c = "#30506E" if ch in "#G" else None
                if c: d.rectangle([(OX + x * CELL) * s, (OY + y * CELL) * s, (OX + (x + 1) * CELL) * s - 1, (OY + (y + 1) * CELL) * s - 1], fill=c)
        # Launchers show the middle 72dp of the 108dp canvas, masked.
        crop = im.crop((18 * s, 18 * s, 90 * s, 90 * s))
        mask = Image.new("L", crop.size, 0)
        md = ImageDraw.Draw(mask)
        if shape == "circle": md.ellipse([0, 0, crop.size[0] - 1, crop.size[1] - 1], fill=255)
        else: md.rounded_rectangle([0, 0, crop.size[0] - 1, crop.size[1] - 1], radius=crop.size[0] // 4, fill=255)
        sheet.paste(crop, (20 + i * (108 * s + 20) + 18 * s, 20 + 18 * s - 18 * s + 20), mask)
    sheet.save(out)

if __name__ == "__main__":
    preview(sys.argv[1])
    if len(sys.argv) > 2: write(sys.argv[2])
