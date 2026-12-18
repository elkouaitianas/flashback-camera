"""Photo-path orientation check (P4.3): a bitmap in sensor orientation (row 0 = top, as
uploaded by GLUtils) must come out upright, top row first, for every CameraX rotation.

Uses the matrices of FrameGeometry: BITMAP_TEXTURE_MATRIX, imageToBuffer, viewToImage with
flipViewY. Exit code 1 on any pixel difference.
"""
import sys

import moderngl
import numpy as np
from PIL import Image, ImageDraw

from film_gl import load_shaders

IDENT = (1, 0, 0, 0, 1, 0, 0, 0, 1)
IMAGE_TO_BUFFER = {0: IDENT, 90: (0, 1, 0, -1, 0, 0, 1, 0, 1), 180: (-1, 0, 0, 0, -1, 0, 1, 1, 1),
                   270: (0, -1, 0, 1, 0, 0, 0, 1, 1)}
BITMAP_TEXTURE_MATRIX = (1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1)
VIEW_TO_IMAGE_FLIPPED = (1, 0, 0, 0, -1, 0, 0, 1, 1)


def main():
    up = Image.new("RGB", (300, 400), (40, 40, 40))
    d = ImageDraw.Draw(up)
    d.rectangle([0, 0, 80, 60], fill=(255, 0, 0))          # marker top-left
    d.rectangle([220, 340, 299, 399], fill=(0, 0, 255))    # marker bottom-right
    upright = np.asarray(up)
    sh = load_shaders()
    vert, frag = sh["vert"], sh["film"]
    ok = True
    for rot in (0, 90, 180, 270):
        buf = np.ascontiguousarray(np.rot90(upright, k=rot // 90))   # turning it clockwise by rot gives upright
        bh, bw = buf.shape[:2]
        ow, oh = (bh, bw) if rot % 180 else (bw, bh)
        ctx = moderngl.create_standalone_context(backend="egl")
        prog = ctx.program(vertex_shader=vert, fragment_shader=frag)
        ctx.texture((bw, bh), 3, buf.tobytes()).use(0)
        ctx.texture3d((2, 2, 2), 3, bytes([v for b in (0, 255) for g in (0, 255) for r in (0, 255) for v in (r, g, b)])).use(1)
        uniforms = {"uTex": 0, "uLut": 1, "uViewToImage": VIEW_TO_IMAGE_FLIPPED, "uImageToBuffer": IMAGE_TO_BUFFER[rot],
                    "uStMatrix": BITMAP_TEXTURE_MATRIX, "uImageAspect": ow / oh, "uEffect": 0, "uAnchor": IDENT}
        for k, v in uniforms.items():
            if k in prog:
                prog[k].value = v
        vbo = ctx.buffer(np.array([-1, -1, 1, -1, -1, 1, 1, 1], dtype="f4").tobytes())
        fbo = ctx.simple_framebuffer((ow, oh))
        fbo.use()
        ctx.vertex_array(prog, [(vbo, "2f", "aPos")]).render(moderngl.TRIANGLE_STRIP)
        out = np.frombuffer(fbo.read(components=3), dtype=np.uint8).reshape(oh, ow, 3)
        diff = np.abs(out.astype(int) - upright.astype(int)).mean() if out.shape == upright.shape else float("inf")
        print(f"rotation {rot:3d}: mean |diff| = {diff:.3f}")
        ok &= diff == 0
        ctx.release()
    print("ORIENTATION OK" if ok else "ORIENTATION FAILED")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
