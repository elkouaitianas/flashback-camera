"""Flash layer sheet (P4.F2): a synthetic flash/no-flash pair (exported by the JVM test
FlashExportTest together with the flash map computed by FlashMap) rendered with the real shader.

Usage: ./gradlew :filmengine:testDebugUnitTest
       python3 tools/shader_preview/flash_sheet.py [output.png] [preset_id ...]
Columns: viewfinder (no flash) | photo with flash | flash map | film, no flash layer |
film + flash layer | viewfinder preview (generic map).
"""
import sys

from PIL import Image, ImageDraw

from film_gl import ROOT, load_reference, render

FLASH = ROOT / "filmengine/build/flash"


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "flash_sheet.png"
    ids = sys.argv[2:] or ["usa_e_getta", "compatta"]
    ref = load_reference()
    vf = Image.open(FLASH / "viewfinder.ppm").convert("RGB")
    ph = Image.open(FLASH / "photo.ppm").convert("RGB")
    fmap = Image.open(FLASH / "map.ppm").convert("L")
    tw, th, gap, label = 240, 320, 8, 28
    cols = ["Mirino (senza flash)", "Foto col flash", "Mappa del flash", "Pellicola, senza strato",
            "Pellicola + strato flash", "Anteprima mirino"]
    sheet = Image.new("RGB", (len(cols) * (tw + gap) + gap, len(ids) * (th + label + gap) + gap), (28, 28, 30))
    d = ImageDraw.Draw(sheet)
    for r, pid in enumerate(ids):
        look = next(p for p in ref["presets"] if p["id"] == pid)["look"]
        tiles = [vf, ph, fmap.convert("RGB"),
                 render(ph, look, grain=False, mipmaps=True),
                 render(ph, look, grain=False, mipmaps=True, flash="map", flash_map=fmap),
                 render(vf, look, grain=False, flash="preview")]
        y = gap + r * (th + label + gap)
        for c, (name, im) in enumerate(zip(cols, tiles)):
            x = gap + c * (tw + gap)
            sheet.paste(im.resize((tw, th), Image.LANCZOS), (x, y + label))
            d.text((x + 2, y + 6), name if c > 2 else (f"{name}" if r == 0 else ""), fill=(237, 230, 214), font_size=15)
        d.text((gap + 2, y + 6), "" if r == 0 else f"preset: {pid}", fill=(232, 131, 74), font_size=15)
        if r == 0:
            d.text((gap + 2, y + label + 4), f"preset: {pid}", fill=(232, 131, 74), font_size=15)
    sheet.save(out)
    print(f"flash sheet -> {out}")


if __name__ == "__main__":
    main()
