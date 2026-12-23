#!/usr/bin/env python3
"""Offline contact sheets for the new films (F-011, step 2).

Usage:
    ./gradlew :filmengine:testDebugUnitTest --tests '*LookSheetExportTest*' -Plookdev.out=build/lookdev
    python3 tools/lookdev/contact_sheet.py build/lookdev tools/lookdev/photos [more photo folders]

Reads the `.cube` LUTs exported by LookSheetExportTest (the film model of `filmengine`, the single
source of truth) and applies them with trilinear sampling, as the GPU does. It writes
`<out>/index.html`: one row per photo, the original next to the six films. The first row is a
test chart generated here (grey ramp, hue sweeps, skin, sky, foliage).
Only colour and tone are shown: grain, halation and vignette are shader effects.
"""
import base64
import colorsys
import io
import html
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

MAX_SIDE = 1200


def read_cube(path):
    size = None
    rows = []
    for line in path.read_text().splitlines():
        if line.startswith("LUT_3D_SIZE"):
            size = int(line.split()[1])
        elif line and (line[0].isdigit() or line[0] == "-"):
            rows.append([float(v) for v in line.split()])
    # .cube order: red fastest, then green, then blue -> index [b, g, r]
    return np.asarray(rows, dtype=np.float32).reshape(size, size, size, 3), size


def apply_lut(img, lut, size):
    rgb = np.asarray(img, dtype=np.float32) / 255.0
    p = np.clip(rgb, 0, 1) * (size - 1)
    i0 = np.minimum(np.floor(p).astype(np.int32), size - 2)
    f = p - i0
    out = np.zeros_like(rgb)
    for corner in range(8):
        dr, dg, db = corner & 1, (corner >> 1) & 1, (corner >> 2) & 1
        w = ((f[..., 0] if dr else 1 - f[..., 0]) *
             (f[..., 1] if dg else 1 - f[..., 1]) *
             (f[..., 2] if db else 1 - f[..., 2]))
        out += w[..., None] * lut[i0[..., 2] + db, i0[..., 1] + dg, i0[..., 0] + dr]
    return Image.fromarray((np.clip(out, 0, 1) * 255 + 0.5).astype(np.uint8))


def chart():
    w, h = 960, 640
    a = np.zeros((h, w, 3), dtype=np.float32)
    x = np.arange(w) / (w - 1)
    a[0:110] = x[None, :, None]
    for top, (s, v) in zip((120, 220, 320), ((0.85, 0.9), (0.45, 0.95), (0.8, 0.4))):
        a[top:top + 100] = np.array([colorsys.hsv_to_rgb(hh, s, v) for hh in np.arange(w) / w])[None]
    patches = [(242, 200, 175), (224, 170, 140), (196, 140, 108), (150, 100, 72), (96, 62, 44),
               (110, 160, 220), (70, 110, 180), (64, 100, 44), (120, 150, 70), (200, 40, 40),
               (240, 200, 40), (240, 240, 235), (20, 20, 22), (118, 118, 118), (70, 190, 200), (170, 60, 150)]
    pw = w // 8
    for i, c in enumerate(patches):
        y0 = 430 + (i // 8) * 105
        a[y0:y0 + 105, (i % 8) * pw:(i % 8 + 1) * pw] = np.array(c) / 255.0
    return Image.fromarray((a * 255 + 0.5).astype(np.uint8))


def load(path):
    img = ImageOps.exif_transpose(Image.open(path)).convert("RGB")
    img.thumbnail((MAX_SIDE, MAX_SIDE), Image.LANCZOS)
    return img


def main():
    out = Path(sys.argv[1])
    films = [line.split("\t") for line in (out / "films.tsv").read_text().splitlines() if line]
    luts = {fid: read_cube(out / f"{fid}.cube") for fid, _, _ in films}
    photos = []
    for folder in sys.argv[2:]:
        photos += sorted(p for p in Path(folder).iterdir() if p.suffix.lower() in (".jpg", ".jpeg", ".png"))
    sources = [("tavola", chart())] + [(p.stem, load(p)) for p in photos]
    img_dir = out / "img"
    img_dir.mkdir(parents=True, exist_ok=True)
    rows = []
    embedded = []
    for name, img in sources:
        img.save(img_dir / f"{name}__originale.jpg", quality=92)
        cells = [f'<td><img src="img/{html.escape(name)}__originale.jpg"></td>']
        small = [data_uri(img)]
        for fid, _, _ in films:
            lut, size = luts[fid]
            graded = apply_lut(img, lut, size)
            graded.save(img_dir / f"{name}__{fid}.jpg", quality=92)
            cells.append(f'<td><img src="img/{html.escape(name)}__{fid}.jpg"></td>')
            small.append(data_uri(graded))
        rows.append(f"<tr><th>{html.escape(name)}</th>{''.join(cells)}</tr>")
        embedded.append(f"<tr><th>{html.escape(name)}</th>" + "".join(f'<td><img src="{u}"></td>' for u in small) + "</tr>")
    header = "<th></th><th>Originale</th>" + "".join(
        f"<th>{html.escape(n)}<br><small>ISO {iso}</small></th>" for _, n, iso in films)
    page = lambda body_rows: f"""<!DOCTYPE html><html lang="it"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Fogli di confronto pellicole</title>
<style>
body{{background:#1d1b19;color:#efe6d6;font:14px system-ui,sans-serif;margin:16px}}
table{{border-collapse:collapse}} td,th{{padding:4px;text-align:center;vertical-align:middle}}
small{{color:#a89f90;font-weight:400}} .wrap{{overflow-x:auto}}
img{{width:240px;display:block;cursor:zoom-in}} img.big{{width:auto;max-width:96vw;cursor:zoom-out}}
</style></head><body>
<h1>Fogli di confronto · F-011 passo 2</h1>
<p>Solo colori e toni: grana, aloni e bordi scuri si vedranno sul telefono. Tocca un'immagine per ingrandirla.</p>
<div class="wrap"><table><tr>{header}</tr>
{chr(10).join(body_rows)}
</table></div>
<script>document.querySelectorAll('img').forEach(i=>i.onclick=()=>i.classList.toggle('big'))</script>
</body></html>
"""
    (out / "index.html").write_text(page(rows))
    # Self-contained copy (smaller images embedded): one file to send or archive.
    (out / "sheet_embedded.html").write_text(page(embedded))
    print(out / "index.html")


def data_uri(img, side=720):
    small = img.copy()
    small.thumbnail((side, side), Image.LANCZOS)
    buf = io.BytesIO()
    small.save(buf, "JPEG", quality=84)
    return "data:image/jpeg;base64," + base64.b64encode(buf.getvalue()).decode()


if __name__ == "__main__":
    main()
