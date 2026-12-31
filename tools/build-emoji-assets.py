"""Build offline emoji art from Fluent UI Emoji, Twemoji, and Unicode emoji-test.txt."""

import argparse
import io
import json
from pathlib import Path
from zipfile import ZipFile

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
TONE_FOLDERS = ("Default", "Light", "Medium-Light", "Medium", "Medium-Dark", "Dark")


def normalize(codepoints):
    return "-".join(code for code in codepoints.replace("-", " ").lower().split()
                    if code != "fe0f")


def fluent_index(archive):
    names = set(archive.namelist())
    folders = {}
    for name in sorted(names):
        parts = name.split("/")
        if len(parts) < 5 or parts[1] != "assets" or "3D" not in parts or not name.endswith(".png"):
            continue
        folders.setdefault(tuple(parts[:3]), []).append(name)

    result = {}
    for folder, art in folders.items():
        metadata_path = "/".join((*folder, "metadata.json"))
        if metadata_path not in names:
            continue
        metadata = json.loads(archive.read(metadata_path))
        codepoints = metadata.get("unicodeSkintones") or [metadata.get("unicode", "")]
        for image_path in art:
            parts = image_path.split("/")
            tone = parts[3]
            if tone == "3D":
                index = 0
            elif tone in TONE_FOLDERS:
                index = TONE_FOLDERS.index(tone)
            else:
                continue
            if index < len(codepoints) and codepoints[index]:
                result.setdefault(normalize(codepoints[index]), image_path)
    return result


def twemoji_index(archive):
    return {
        normalize(Path(name).stem): name
        for name in sorted(archive.namelist())
        if "/assets/72x72/" in name and name.endswith(".png")
    }


def write_license(archive, file_name, target):
    root = archive.namelist()[0].split("/")[0]
    lines = archive.read(f"{root}/{file_name}").decode("utf-8").splitlines()
    target.write_text("\n".join(line.rstrip() for line in lines) + "\n", encoding="utf-8")


def build(fluent_zip, twemoji_zip, unicode_test, output):
    output.mkdir(parents=True, exist_ok=True)
    with ZipFile(fluent_zip) as fluent, ZipFile(twemoji_zip) as twemoji:
        three_d = fluent_index(fluent)
        flat = twemoji_index(twemoji)
        source_counts = {"Fluent": 0, "Twemoji": 0}
        rows = ["# Unicode Emoji 17.0. © 2025 Unicode, Inc. See unicode-license.txt."]
        page = Image.new("RGBA", (COLUMNS * CELL, COLUMNS * CELL))
        index = 0
        group = None
        omitted = []
        for line in unicode_test.read_text(encoding="utf-8").splitlines():
            if line.startswith("# group: "):
                group = GROUPS.get(line.removeprefix("# group: "))
                if group:
                    rows.append(f"[{group}]")
            if not group or "; fully-qualified" not in line:
                continue
            codepoints, detail = line.split(";", 1)
            code = normalize(codepoints)
            if code in three_d:
                archive, art, source = fluent, three_d[code], "Fluent"
            elif code in flat:
                archive, art, source = twemoji, flat[code], "Twemoji"
            else:
                omitted.append(code)
                continue
            with Image.open(io.BytesIO(archive.read(art))) as original:
                image = original.convert("RGBA")
                image = image.crop(image.getbbox())
                image.thumbnail((CELL - 6, CELL - 6), Image.Resampling.LANCZOS)
                x, y = (index % COLUMNS) * CELL, ((index % PAGE_SIZE) // COLUMNS) * CELL
                page.alpha_composite(image, (x + (CELL - image.width) // 2,
                                             y + (CELL - image.height) // 2))
            glyph = "".join(chr(int(point, 16)) for point in codepoints.split())
            name = detail.partition("#")[2].strip().split(" ", 2)[2]
            rows.append(f"{glyph}\t{name}\t{index}")
            source_counts[source] += 1
            index += 1
            if index % PAGE_SIZE == 0:
                page.save(output / f"emoji-{(index - 1) // PAGE_SIZE}.webp", lossless=True)
                page = Image.new("RGBA", (COLUMNS * CELL, COLUMNS * CELL))
        if index % PAGE_SIZE:
            page.save(output / f"emoji-{index // PAGE_SIZE}.webp", lossless=True)
        (output / "emoji.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
        write_license(fluent, "LICENSE", output / "fluent-emoji-license.txt")
        write_license(twemoji, "LICENSE-GRAPHICS", output / "twemoji-graphics-license.txt")
    print(f"{index} emojis. {source_counts}. Omitted: {omitted}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for argument in ("fluent_zip", "twemoji_zip", "unicode_test", "output"):
        parser.add_argument(argument, type=Path)
    args = parser.parse_args()
    build(args.fluent_zip, args.twemoji_zip, args.unicode_test, args.output)
