"""Render the viewfinder film shader offscreen on a desktop GPU (or Mesa llvmpipe).

The GLSL is read straight from FilmShaders.kt, so this exercises the exact shader the app ships.
The only change: the camera's samplerExternalOES becomes a plain sampler2D.

Usage:  python3 render_look.py [input.png] [output.png]
Without an input image a synthetic test chart is used (no third-party photos).
Dependencies: moderngl (MIT), numpy (BSD), Pillow (HPND).
"""
import re
import sys
from pathlib import Path

import moderngl
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
SHADERS = ROOT / "filmengine/src/main/java/dev/rullino/filmengine/FilmShaders.kt"
LOOK = ROOT / "filmengine/src/main/java/dev/rullino/filmengine/FilmLook.kt"


def load_shaders():
    src = SHADERS.read_text()
    vert = re.search(r'VERTEX = """(.*?)"""', src, re.S).group(1)
    frag = re.search(r'FRAGMENT_OES = """(.*?)"""', src, re.S).group(1)
    frag = frag.replace("#extension GL_OES_EGL_image_external_essl3 : require\n", "")
    frag = frag.replace("samplerExternalOES", "sampler2D")
    return vert, frag


def load_look(name="DisposableV0"):
    """Parses the named FilmLook preset from FilmLook.kt (single source of truth)."""
    src = LOOK.read_text()
    body = re.search(name + r" = FilmLook\((.*?)\n        \)", src, re.S).group(1)
    look = {}
    for key, val in re.findall(r"(\w+) = (.+?),\n", body + ",\n"):
        nums = [float(x) for x in re.findall(r"-?\d+\.?\d*", val)]
        look[key] = nums[0] if len(nums) == 1 else tuple(nums)
    return look


def test_chart(w=1080, h=1440):
    img = Image.new("RGB", (w, h), (118, 118, 118))
    d = ImageDraw.Draw(img)
    # Grey step wedge (sRGB code values).
    steps = 12
    for i in range(steps):
        v = round(255 * i / (steps - 1))
        d.rectangle([i * w // steps, 0, (i + 1) * w // steps, 220], fill=(v, v, v))
    # Smooth ramp.
    ramp = np.tile(np.linspace(0, 255, w, dtype=np.float32), (120, 1))
    img.paste(Image.fromarray(np.stack([ramp] * 3, -1).astype(np.uint8)), (0, 240))
    # Hue x lightness field.
    hh, ww = 420, w
    x = np.linspace(0, 1, ww)[None, :]
    y = np.linspace(1, 0, hh)[:, None]
    hue = np.stack([np.clip(np.abs((x * 6 + o) % 6 - 3) - 1, 0, 1) for o in (0, 4, 2)], -1)
    field = np.where(y[..., None] > 0.5, hue + (1 - hue) * (y[..., None] - 0.5) * 2, hue * y[..., None] * 2)
    img.paste(Image.fromarray((np.broadcast_to(field, (hh, ww, 3)) * 255).astype(np.uint8)), (0, 380))
    # Approximate ColorChecker-like patches (published sRGB averages, rounded).
    patches = [(115, 82, 68), (194, 150, 130), (98, 122, 157), (87, 108, 67), (133, 128, 177), (103, 189, 170),
               (214, 126, 44), (80, 91, 166), (193, 90, 99), (94, 60, 108), (157, 188, 64), (224, 163, 46),
               (56, 61, 150), (70, 148, 73), (175, 54, 60), (231, 199, 31), (187, 86, 149), (8, 133, 161)]
    pw, ph = w // 6, 180
    for k, c in enumerate(patches):
        x0, y0 = (k % 6) * pw, 830 + (k // 6) * ph
        d.rectangle([x0 + 6, y0 + 6, x0 + pw - 6, y0 + ph - 6], fill=c)
    return img


def render(img, look, effect=True, seed=1):
    vert, frag = load_shaders()
    ctx = moderngl.create_standalone_context(backend="egl")
    w, h = img.size
    prog = ctx.program(vertex_shader=vert, fragment_shader=frag)
    tex = ctx.texture((w, h), 3, np.asarray(img.convert("RGB"))[::-1].tobytes())
    tex.filter = (moderngl.LINEAR, moderngl.LINEAR)
    tex.use(0)
    ident3 = (1, 0, 0, 0, 1, 0, 0, 0, 1)
    uniforms = {
        "uTex": 0, "uViewToImage": ident3, "uImageToBuffer": ident3,
        "uStMatrix": tuple(np.eye(4).flatten()), "uImageAspect": w / h,
        "uEffect": int(effect), "uExposure": 2.0 ** look["exposureEv"], "uWbGain": look["wbGain"],
        "uContrast": look["contrast"], "uPivot": look["pivot"], "uLift": look["blackLift"],
        "uWhite": look["white"], "uSaturation": look["saturation"], "uVignetteK": look["vignetteK"],
        "uGrainAmount": look["grainAmount"], "uGrainCells": look["grainCellsPerHeight"], "uSeed": seed,
    }
    for k, v in uniforms.items():
        if k in prog:
            prog[k].value = v
    vbo = ctx.buffer(np.array([-1, -1, 1, -1, -1, 1, 1, 1], dtype="f4").tobytes())
    vao = ctx.vertex_array(prog, [(vbo, "2f", "aPos")])
    fbo = ctx.simple_framebuffer((w, h))
    fbo.use()
    vao.render(moderngl.TRIANGLE_STRIP)
    out = np.frombuffer(fbo.read(components=3), dtype=np.uint8).reshape(h, w, 3)[::-1]
    ctx.release()
    return Image.fromarray(out)


if __name__ == "__main__":
    src = Image.open(sys.argv[1]).convert("RGB") if len(sys.argv) > 1 else test_chart()
    dst = Path(sys.argv[2] if len(sys.argv) > 2 else "look_preview.png")
    look = load_look()
    a, b = render(src, look, effect=False), render(src, look, effect=True)
    sheet = Image.new("RGB", (a.width * 2 + 20, a.height), (30, 30, 30))
    sheet.paste(a, (0, 0))
    sheet.paste(b, (a.width + 20, 0))
    sheet.save(dst)
    print(f"original | film -> {dst}")
