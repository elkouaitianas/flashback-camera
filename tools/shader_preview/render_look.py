"""Contact sheet of the six presets: renders an image (or a synthetic test chart) through the
real film shader for every preset.

Usage: ./gradlew :filmengine:testDebugUnitTest
       python3 tools/shader_preview/render_look.py [input.png] [output.png]
Without an input image a synthetic test chart is used (no third-party photos).
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from film_gl import load_reference, render


def test_chart(w=1080, h=1440):
    img = Image.new("RGB", (w, h), (118, 118, 118))
    d = ImageDraw.Draw(img)
    steps = 12   # grey step wedge
    for i in range(steps):
        v = round(255 * i / (steps - 1))
        d.rectangle([i * w // steps, 0, (i + 1) * w // steps, 220], fill=(v, v, v))
    ramp = np.tile(np.linspace(0, 255, w, dtype=np.float32), (120, 1))
    img.paste(Image.fromarray(np.stack([ramp] * 3, -1).astype(np.uint8)), (0, 240))
    hh = 420   # hue x lightness field
    x = np.linspace(0, 1, w)[None, :]
    y = np.linspace(1, 0, hh)[:, None]
    hue = np.stack([np.clip(np.abs((x * 6 + o) % 6 - 3) - 1, 0, 1) for o in (0, 4, 2)], -1)
    field = np.where(y[..., None] > 0.5, hue + (1 - hue) * (y[..., None] - 0.5) * 2, hue * y[..., None] * 2)
    img.paste(Image.fromarray((np.broadcast_to(field, (hh, w, 3)) * 255).astype(np.uint8)), (0, 380))
    patches = [(115, 82, 68), (194, 150, 130), (98, 122, 157), (87, 108, 67), (133, 128, 177), (103, 189, 170),
               (214, 126, 44), (80, 91, 166), (193, 90, 99), (94, 60, 108), (157, 188, 64), (224, 163, 46),
               (56, 61, 150), (70, 148, 73), (175, 54, 60), (231, 199, 31), (187, 86, 149), (8, 133, 161)]
    pw, ph = w // 6, 180   # approximate ColorChecker values
    for k, c in enumerate(patches):
        x0, y0 = (k % 6) * pw, 830 + (k // 6) * ph
        d.rectangle([x0 + 6, y0 + 6, x0 + pw - 6, y0 + ph - 6], fill=c)
    return img


def contact_sheet(src, scale=0.5):
    ref = load_reference()
    tiles = [("Originale", render(src, ref["presets"][0]["look"], effect=False))]
    tiles += [(p["name"], render(src, p["look"])) for p in ref["presets"] if "+" not in p["name"]]
    tw, th = int(src.width * scale), int(src.height * scale)
    gap, label = 12, 36
    sheet = Image.new("RGB", (4 * tw + 5 * gap, 2 * (th + label) + 3 * gap), (28, 28, 30))
    d = ImageDraw.Draw(sheet)
    for i, (name, im) in enumerate(tiles):
        x, y = gap + (i % 4) * (tw + gap), gap + (i // 4) * (th + label + gap)
        sheet.paste(im.resize((tw, th), Image.LANCZOS), (x, y + label))
        d.text((x + 4, y + 8), name, fill=(237, 230, 214), font_size=24)
    return sheet


if __name__ == "__main__":
    src = Image.open(sys.argv[1]).convert("RGB") if len(sys.argv) > 1 and sys.argv[1] else test_chart()
    dst = Path(sys.argv[2] if len(sys.argv) > 2 else "look_preview.png")
    contact_sheet(src).save(dst)
    print(f"contact sheet -> {dst}")
