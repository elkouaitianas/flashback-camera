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
    return {
        "vert": part("VERTEX"),
        "film": part("HEADER_2D") + part("FRAGMENT_BODY"),
        "down": part("KAWASE_DOWN"),
        "up": part("KAWASE_UP"),
    }


def load_reference():
    if not REFERENCE.exists():
        raise SystemExit(f"{REFERENCE} missing: run ./gradlew :filmengine:testDebugUnitTest first")
    return json.loads(REFERENCE.read_text())


IDENT3 = (1, 0, 0, 0, 1, 0, 0, 0, 1)


def _set(prog, values):
    for k, v in values.items():
        if k in prog:
            prog[k].value = v


def render(img, look, effect=True, seed=1, grain=True, anchor=None, glow=True, mipmaps=False, out_size=None,
           flash=None, flash_map=None):
    """Renders a PIL image (the upright photo) through the shader; returns a PIL image.

    Mirrors FilmRenderer: optional glow pyramid (FilmGlow) before the film pass.
    mipmaps=True samples the source like the photo path (mipmapped bitmap texture);
    False like the viewfinder (camera texture, no mipmaps). out_size defaults to the input size.
    flash: None, "map" (flash_map = PIL grey image of the flash share, rows top-first, like
    FlashMap.toArgb) or "preview" (generic viewfinder map). Style from build/flash/style.json.
    """
    sh = load_shaders()
    ref_glow = load_reference()["glow"]
    ctx = moderngl.create_standalone_context(backend="egl")
    w, h = img.size
    ow, oh = out_size or (w, h)
    film = ctx.program(vertex_shader=sh["vert"], fragment_shader=sh["film"])
    tex = ctx.texture((w, h), 3, np.asarray(img.convert("RGB"))[::-1].tobytes())
    if mipmaps:
        tex.build_mipmaps()
        tex.filter = (moderngl.LINEAR_MIPMAP_LINEAR, moderngl.LINEAR)
    else:
        tex.filter = (moderngl.LINEAR, moderngl.LINEAR)
    tex.repeat_x = tex.repeat_y = False
    tex.use(0)
    if look.get("lut"):
        n = look["lutSize"]
        lut = ctx.texture3d((n, n, n), 3, bytes(look["lut"]))
    else:
        n = 2
        lut = ctx.texture3d((2, 2, 2), 3, bytes(
            [v for b in (0, 255) for g in (0, 255) for r in (0, 255) for v in (r, g, b)]))
    lut.filter = (moderngl.LINEAR, moderngl.LINEAR)
    lut.repeat_x = lut.repeat_y = lut.repeat_z = False
    lut.use(1)
    black = ctx.texture((1, 1), 4, bytes([0, 0, 0, 255]))
    amount = look["halationAmount"]
    uniforms = {
        "uTex": 0, "uViewToImage": IDENT3, "uImageToBuffer": IDENT3,
        "uStMatrix": tuple(np.eye(4).flatten()), "uImageAspect": w / h, "uEffect": int(effect),
        "uDistortion": look["distortion"],
        "uCa": look["chromaticAberration"], "uSoftness": look["edgeSoftness"],
        "uVignetteK": look["vignetteK"], "uExposure": 2.0 ** look["exposureEv"],
        "uWbGain": tuple(look["wbGain"]), "uSaturation": look["saturation"],
        "uContrast": look["contrast"], "uPivot": tuple(look["pivot"]), "uLift": tuple(look["blackLift"]),
        "uWhite": look["white"], "uLut": 1, "uAnchor": tuple(anchor) if anchor else IDENT3,
        "uLutSize": float(n), "uLutAmount": 1.0 if look.get("lut") else 0.0,
        "uGlowThreshold": look["glowThreshold"], "uHalation": 2, "uBloom": 3, "uGlow": 0,
        "uHalationTint": tuple(c * amount for c in look["halationTint"]), "uBloomAmount": look["bloomAmount"],
        "uShadowTint": tuple(look["shadowTint"]), "uHighlightTint": tuple(look["highlightTint"]),
        "uGrainAmount": look["grainAmount"] if grain else 0.0,
        "uGrainCells": look["grainCellsPerHeight"], "uGrainChroma": look["grainChroma"], "uSeed": seed,
    }
    _set(film, uniforms)
    vbo = ctx.buffer(np.array([-1, -1, 1, -1, -1, 1, 1, 1], dtype="f4").tobytes())
    vao = lambda prog: ctx.vertex_array(prog, [(vbo, "2f", "aPos")])

    use_glow = glow and effect and (look["halationAmount"] > 0 or look["bloomAmount"] > 0)
    black.use(2)
    black.use(3)
    black.use(4)
    if flash:
        style = json.loads((ROOT / "filmengine/build/flash/style.json").read_text())
        drop = 2.0 ** -style["ambientDropStops"]
        _set(film, {
            "uFlash": 1 if flash == "map" else 2, "uFlashMap": 4,
            "uFlashAmbient": tuple(c * drop for c in style["ambientTint"]),
            "uFlashSubject": 2.0 ** (style["subjectGainStops"] + (style["previewBoostStops"] if flash == "preview" else 0)),
            "uFlashHotspot": style["hotspot"],
            "uFlashPreview": (style["previewStrength"], style["previewSpread"]),
        })
        if flash == "map":
            m = np.asarray(flash_map.convert("L"))[::-1]  # bottom row first, like toTextureBytes
            fm = ctx.texture((m.shape[1], m.shape[0]), 1, np.ascontiguousarray(m).tobytes())
            fm.filter = (moderngl.LINEAR, moderngl.LINEAR)
            fm.repeat_x = fm.repeat_y = False
            fm.use(4)
    else:
        _set(film, {"uFlash": 0, "uFlashMap": 4})
    if use_glow:
        down = ctx.program(vertex_shader=sh["vert"], fragment_shader=sh["down"])
        up = ctx.program(vertex_shader=sh["vert"], fragment_shader=sh["up"])
        wh = ref_glow["workHeight"]
        sizes = [(max(1, round(wh * w / h)), wh)]
        for _ in range(ref_glow["levels"]):
            pw, ph = sizes[-1]
            sizes.append((max(1, (pw + 1) // 2), max(1, (ph + 1) // 2)))

        def target(size):
            t = ctx.texture(size, 4, dtype="f2")
            t.filter = (moderngl.LINEAR, moderngl.LINEAR)
            t.repeat_x = t.repeat_y = False
            return t, ctx.framebuffer([t])

        # Same order as FilmGlow: L0, D1..D4, U3, U2, halation (L1), bloom (L1).
        tg = [target(sizes[i]) for i in (0, 1, 2, 3, 4, 3, 2, 1, 1)]
        tg[0][1].use()
        _set(film, {"uEffect": 2})
        vao(film).render(moderngl.TRIANGLE_STRIP)

        def blur(prog, s, d):
            tg[d][1].use()
            tg[s][0].use(0)
            sw, shh = tg[s][0].size
            _set(prog, {"uSrc": 0, "uTexel": (1 / sw, 1 / shh), "uOffset": look["glowRadius"], "uViewToImage": IDENT3})
            vao(prog).render(moderngl.TRIANGLE_STRIP)

        for prog, s, d in ((down, 0, 1), (down, 1, 2), (up, 2, 7), (down, 2, 3), (down, 3, 4),
                           (up, 4, 5), (up, 5, 6), (up, 6, 8)):
            blur(prog, s, d)
        tex.use(0)
        if flash == "map":
            fm.use(4)
        tg[7][0].use(2)
        tg[8][0].use(3)
        _set(film, {"uEffect": int(effect), "uGlow": 1})

    fbo = ctx.simple_framebuffer((ow, oh))
    fbo.use()
    vao(film).render(moderngl.TRIANGLE_STRIP)
    out = np.frombuffer(fbo.read(components=3), dtype=np.uint8).reshape(oh, ow, 3)[::-1]
    ctx.release()
    return Image.fromarray(out.copy())
