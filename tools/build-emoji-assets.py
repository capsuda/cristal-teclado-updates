"""Build the Android emoji sheets from Google Noto 3D Emoji and Unicode data."""

import argparse
import io
from pathlib import Path

import uharfbuzz as hb
from fontTools.ttLib import TTFont
from PIL import Image

CELL = 72
COLUMNS = 10
PAGE_SIZE = COLUMNS ** 2
GROUPS = {
    "Smileys & Emotion": "Caras",
    "People & Body": "Personas",
    "Animals & Nature": "Naturaleza",
    "Food & Drink": "Comida",
    "Travel & Places": "Lugares",
    "Activities": "Actividades",
    "Objects": "Objetos",
    "Symbols": "Símbolos",
    "Flags": "Banderas",
}


def shape(font, face, glyph):
    buffer = hb.Buffer()
    buffer.add_str(glyph)
    buffer.guess_segment_properties()
    hb.shape(face, buffer)
    if len(buffer.glyph_infos) != 1 or buffer.glyph_infos[0].codepoint == 0:
        raise ValueError(f"Emoji ausente en Noto: {glyph}")
    return font.getGlyphName(buffer.glyph_infos[0].codepoint)


def build(font_path, unicode_test, output):
    output.mkdir(parents=True, exist_ok=True)
    face = hb.Font(hb.Face(font_path.read_bytes()))
    font = TTFont(font_path)
    strikes = font["sbix"].strikes
    art = strikes[max(strikes)].glyphs
    rows = ["# Unicode Emoji 17.0. © 2025 Unicode, Inc. See unicode-license.txt."]
    page = Image.new("RGBA", (COLUMNS * CELL, COLUMNS * CELL))
    index = 0
    group = None
    for line in unicode_test.read_text(encoding="utf-8").splitlines():
        if line.startswith("# group: "):
            group = GROUPS.get(line.removeprefix("# group: "))
            if group:
                rows.append(f"[{group}]")
        if not group or "; fully-qualified" not in line:
            continue
        codepoints, detail = line.split(";", 1)
        glyph = "".join(chr(int(point, 16)) for point in codepoints.split())
        bitmap = art[shape(font, face, glyph)]
        if bitmap.graphicType != "png ":
            raise ValueError(f"Emoji sin PNG en la fuente: {glyph}")
        with Image.open(io.BytesIO(bitmap.imageData)) as original:
            image = original.convert("RGBA")
            image = image.crop(image.getbbox())
            image.thumbnail((CELL - 6, CELL - 6), Image.Resampling.LANCZOS)
            x = (index % COLUMNS) * CELL
            y = ((index % PAGE_SIZE) // COLUMNS) * CELL
            page.alpha_composite(image, (x + (CELL - image.width) // 2,
                                         y + (CELL - image.height) // 2))
        name = detail.partition("#")[2].strip().split(" ", 2)[2]
        rows.append(f"{glyph}\t{name}\t{index}")
        index += 1
        if index % PAGE_SIZE == 0:
            page.save(output / f"emoji-{(index - 1) // PAGE_SIZE}.webp", lossless=True)
            page = Image.new("RGBA", (COLUMNS * CELL, COLUMNS * CELL))
    if index % PAGE_SIZE:
        page.save(output / f"emoji-{index // PAGE_SIZE}.webp", lossless=True)
    (output / "emoji.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
    print(f"{index} emojis de Google Noto verificados.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for argument in ("noto_font", "unicode_test", "output"):
        parser.add_argument(argument, type=Path)
    args = parser.parse_args()
    build(args.noto_font, args.unicode_test, args.output)
