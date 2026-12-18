"""Glow check (P4.F1): runs the real multi-pass glow (FilmGlow + film shader) offscreen.

1. Uniform fields: the glow must change nothing (halation only appears around lights, bloom only
   moves energy). Output with glow vs without glow, max difference in LSB.
2. Viewfinder vs photo: a synthetic night scene with lights is rendered
   - like the viewfinder: 1080x1440 source, no mipmaps;
   - like the photo: 3060x4080 source, mipmaps, full-resolution output.
   Both are reduced to 270x360 and compared with ΔE2000 (target: mean <= 2, as for P4.3).

Usage: ./gradlew :filmengine:testDebugUnitTest && python3 tools/shader_preview/glow_check.py
Exit code 1 if a check fails. Writes glow_check.png (viewfinder | photo | difference x8).
"""
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from film_gl import load_reference, render


def srgb_to_lab(rgb):
    c = rgb / 255.0
    lin = np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
    m = np.array([[0.4124, 0.3576, 0.1805], [0.2126, 0.7152, 0.0722], [0.0193, 0.1192, 0.9505]])
    xyz = lin @ m.T / np.array([0.95047, 1.0, 1.08883])
    f = np.where(xyz > 216 / 24389, np.cbrt(xyz), (24389 / 27 * xyz + 16) / 116)
    return np.stack([116 * f[..., 1] - 16, 500 * (f[..., 0] - f[..., 1]), 200 * (f[..., 1] - f[..., 2])], -1)


def delta_e2000(lab1, lab2):
    L1, a1, b1 = np.moveaxis(lab1, -1, 0)
    L2, a2, b2 = np.moveaxis(lab2, -1, 0)
    C1, C2 = np.hypot(a1, b1), np.hypot(a2, b2)
    Cm = (C1 + C2) / 2
    G = 0.5 * (1 - np.sqrt(Cm ** 7 / (Cm ** 7 + 25 ** 7)))
    a1p, a2p = (1 + G) * a1, (1 + G) * a2
    C1p, C2p = np.hypot(a1p, b1), np.hypot(a2p, b2)
    h1p = np.degrees(np.arctan2(b1, a1p)) % 360
    h2p = np.degrees(np.arctan2(b2, a2p)) % 360
    dLp, dCp = L2 - L1, C2p - C1p
    dh = h2p - h1p
    dh = np.where(C1p * C2p == 0, 0, np.where(dh > 180, dh - 360, np.where(dh < -180, dh + 360, dh)))
    dHp = 2 * np.sqrt(C1p * C2p) * np.sin(np.radians(dh / 2))
    Lm, Cmp = (L1 + L2) / 2, (C1p + C2p) / 2
    hs = h1p + h2p
    hm = np.where(C1p * C2p == 0, hs,
                  np.where(np.abs(h1p - h2p) <= 180, hs / 2, np.where(hs < 360, (hs + 360) / 2, (hs - 360) / 2)))
    T = (1 - 0.17 * np.cos(np.radians(hm - 30)) + 0.24 * np.cos(np.radians(2 * hm))
         + 0.32 * np.cos(np.radians(3 * hm + 6)) - 0.20 * np.cos(np.radians(4 * hm - 63)))
    dTheta = 30 * np.exp(-(((hm - 275) / 25) ** 2))
    Rc = 2 * np.sqrt(Cmp ** 7 / (Cmp ** 7 + 25 ** 7))
    Sl = 1 + 0.015 * (Lm - 50) ** 2 / np.sqrt(20 + (Lm - 50) ** 2)
    Sc, Sh = 1 + 0.045 * Cmp, 1 + 0.015 * Cmp * T
    Rt = -np.sin(np.radians(2 * dTheta)) * Rc
    return np.sqrt((dLp / Sl) ** 2 + (dCp / Sc) ** 2 + (dHp / Sh) ** 2 + Rt * (dCp / Sc) * (dHp / Sh))


def night_scene(w=3060, h=4080):
    """Dark street with lamps, a lit window, a neon sign and a face-like patch (all synthetic)."""
    y = np.linspace(0, 1, h)[:, None, None]
    bg = (np.array([18, 20, 34]) * (1 - y) + np.array([46, 38, 30]) * y) * np.ones((1, w, 1))
    img = Image.fromarray(bg.astype(np.uint8))
    d = ImageDraw.Draw(img)
    d.rectangle([int(0.08 * w), int(0.55 * h), int(0.42 * w), int(0.95 * h)], fill=(70, 62, 55))   # wall
    d.rectangle([int(0.14 * w), int(0.62 * h), int(0.34 * w), int(0.75 * h)], fill=(255, 236, 190))  # window
    d.ellipse([int(0.55 * w), int(0.50 * h), int(0.85 * w), int(0.80 * h)], fill=(196, 140, 112))  # face-like
    for (cx, cy, r, col) in [(0.20, 0.12, 0.012, (255, 255, 255)), (0.50, 0.10, 0.006, (255, 250, 235)),
                             (0.80, 0.15, 0.020, (255, 214, 150)), (0.35, 0.30, 0.003, (255, 255, 255)),
                             (0.70, 0.35, 0.009, (255, 120, 40))]:
        d.ellipse([int((cx - r) * w), int(cy * h - r * w), int((cx + r) * w), int(cy * h + r * w)], fill=col)
    d.rectangle([int(0.45 * w), int(0.42 * h), int(0.95 * w), int(0.45 * h)], fill=(255, 60, 160))  # neon
    return img.filter(ImageFilter.GaussianBlur(1.5))


def main():
    ref = load_reference()
    glow_presets = [p for p in ref["presets"] if p["look"]["halationAmount"] > 0 or p["look"]["bloomAmount"] > 0]
    ok = True

    print("1. Uniform fields (glow must not change them)")
    for p in glow_presets:
        flat = dict(p["look"], vignetteK=0.0)
        worst = 0
        for v in (40, 128, 200, 235, 255):
            for col in ((v, v, v), (v, int(v * 0.8), int(v * 0.6))):
                src = Image.new("RGB", (120, 160), col)
                a = np.asarray(render(src, flat, grain=False, glow=True)).astype(int)
                b = np.asarray(render(src, flat, grain=False, glow=False)).astype(int)
                worst = max(worst, np.abs(a - b).max())
        print(f"   {p['name']:<12} max |glow - no glow| = {worst} LSB")
        ok &= worst <= 1

    print("2. Viewfinder vs photo (same scene, different source resolution)")
    scene = night_scene()
    small = scene.resize((1080, 1440), Image.LANCZOS)
    for p in glow_presets:
        look = p["look"]
        vf = render(small, look, grain=False, mipmaps=False)
        ph = render(scene, look, grain=False, mipmaps=True)
        vf_s = np.asarray(vf.resize((270, 360), Image.BOX)).astype(float)
        ph_s = np.asarray(ph.resize((270, 360), Image.BOX)).astype(float)
        de = delta_e2000(srgb_to_lab(vf_s), srgb_to_lab(ph_s))
        no_glow = np.asarray(render(small, look, grain=False, glow=False).resize((270, 360), Image.BOX)).astype(float)
        glow_area = np.abs(vf_s - no_glow).max(-1) > 3
        print(f"   {p['name']:<12} ΔE2000 mean {de.mean():.2f}, p99 {np.percentile(de, 99):.2f}, "
              f"in glow area {de[glow_area].mean():.2f} ({glow_area.mean() * 100:.0f}% of frame)")
        ok &= de.mean() <= 2.0
        diff = np.clip(np.abs(vf_s - ph_s) * 8, 0, 255).astype(np.uint8)
        sheet = Image.new("RGB", (270 * 3 + 20, 360), (20, 20, 20))
        for i, im in enumerate((vf_s.astype(np.uint8), ph_s.astype(np.uint8), diff)):
            sheet.paste(Image.fromarray(im), (i * 280, 0))
        sheet.save("glow_check.png")

    print("GLOW OK" if ok else "GLOW FAILED")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
