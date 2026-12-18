"""GPU/CPU parity (P4.2): renders a grid of uniform patches with the real shader for every
preset and compares the patch centres with the Kotlin CPU reference (FilmColorReference).

Usage: ./gradlew :filmengine:testDebugUnitTest && python3 tools/shader_preview/parity_check.py
Exit code 1 if any patch differs by more than the tolerance (dither alone is ±1 LSB).
"""
import sys

import numpy as np
from PIL import Image

from film_gl import load_reference, render

PATCH = 100
TOLERANCE_LSB = 2.0


def main():
    ref = load_reference()
    cols, rows = ref["cols"], ref["rows"]
    w, h = cols * PATCH, rows * PATCH
    src = np.zeros((h, w, 3), np.uint8)
    colours = np.array(ref["colours"])
    for i, c in enumerate(colours):
        cx, ry = i % cols, i // cols            # row counted from the bottom (y up)
        top = h - (ry + 1) * PATCH
        src[top:top + PATCH, cx * PATCH:(cx + 1) * PATCH] = np.round(np.array(c) * 255)
    # The reference used the exact float colours: feed the same 8-bit values back to it.
    quantization = np.abs(np.round(colours * 255) / 255 - colours).max()
    assert quantization < 1e-6, "sample colours must be exact 8-bit values"

    worst_all = 0.0
    for p in ref["presets"]:
        out = np.asarray(render(Image.fromarray(src), p["look"], grain=False, anchor=p.get("anchor"), glow=False)).astype(float)
        worst = 0.0
        for i, exp in enumerate(p["expected"]):
            cx, ry = i % cols, i // cols
            y0 = h - (ry + 1) * PATCH + PATCH // 2
            x0 = cx * PATCH + PATCH // 2
            got = out[y0 - 4:y0 + 4, x0 - 4:x0 + 4].reshape(-1, 3).mean(0)
            worst = max(worst, np.abs(got - np.array(exp) * 255).max())
        worst_all = max(worst_all, worst)
        print(f"{p['name']:<26} max |GPU - CPU| = {worst:.2f} LSB")
    ok = worst_all <= TOLERANCE_LSB
    print("PARITY OK" if ok else f"PARITY FAILED (> {TOLERANCE_LSB} LSB)")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
