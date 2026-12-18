"""Runs the app's film shader offscreen with OpenGL (desktop GPU or Mesa llvmpipe).

The GLSL is read straight from FilmShaders.kt (the photo variant, HEADER_2D + FRAGMENT_BODY:
the same body the viewfinder uses). Preset parameters come from the reference exported by the
JVM test `ParityReferenceExportTest` (run `./gradlew :filmengine:testDebugUnitTest` first), so
Kotlin stays the single source of truth.

Dependencies: moderngl (MIT), numpy (BSD), Pillow (HPND).
"""
import json
import re
from pathlib import Path

import moderngl
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SHADERS = ROOT / "filmengine/src/main/java/dev/rullino/filmengine/FilmShaders.kt"
REFERENCE = ROOT / "filmengine/build/parity/reference.json"


def load_shaders():
    src = SHADERS.read_text()
    part = lambda name: re.search(name + r' = """(.*?)"""', src, re.S).group(1)
    return part("VERTEX"), part("HEADER_2D") + part("FRAGMENT_BODY")


def load_reference():
    if not REFERENCE.exists():
        raise SystemExit(f"{REFERENCE} missing: run ./gradlew :filmengine:testDebugUnitTest first")
    return json.loads(REFERENCE.read_text())


def render(img, look, effect=True, seed=1, grain=True, anchor=None):
    """Renders a PIL image (the upright photo) through the shader; returns a PIL image."""
    vert, frag = load_shaders()
    ctx = moderngl.create_standalone_context(backend="egl")
    w, h = img.size
    prog = ctx.program(vertex_shader=vert, fragment_shader=frag)
    tex = ctx.texture((w, h), 3, np.asarray(img.convert("RGB"))[::-1].tobytes())
    tex.filter = (moderngl.LINEAR, moderngl.LINEAR)
    tex.repeat_x = tex.repeat_y = False
    tex.use(0)
    lut = ctx.texture3d((2, 2, 2), 3, bytes(
        [v for b in (0, 255) for g in (0, 255) for r in (0, 255) for v in (r, g, b)]))
    lut.use(1)
    ident3 = (1, 0, 0, 0, 1, 0, 0, 0, 1)
    uniforms = {
        "uTex": 0, "uViewToImage": ident3, "uImageToBuffer": ident3,
        "uStMatrix": tuple(np.eye(4).flatten()), "uImageAspect": w / h, "uEffect": int(effect),
        "uCa": look["chromaticAberration"], "uSoftness": look["edgeSoftness"],
        "uVignetteK": look["vignetteK"], "uExposure": 2.0 ** look["exposureEv"],
        "uWbGain": tuple(look["wbGain"]), "uSaturation": look["saturation"],
        "uContrast": look["contrast"], "uPivot": tuple(look["pivot"]), "uLift": tuple(look["blackLift"]),
        "uWhite": look["white"], "uLut": 1, "uAnchor": tuple(anchor) if anchor else ident3, "uLutSize": 2.0, "uLutAmount": 0.0,
        "uShadowTint": tuple(look["shadowTint"]), "uHighlightTint": tuple(look["highlightTint"]),
        "uGrainAmount": look["grainAmount"] if grain else 0.0,
        "uGrainCells": look["grainCellsPerHeight"], "uGrainChroma": look["grainChroma"], "uSeed": seed,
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
    return Image.fromarray(out.copy())
