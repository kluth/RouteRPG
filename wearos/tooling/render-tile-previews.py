#!/usr/bin/env python3
"""Regenerate checked-in carousel previews (Pillow + Noto Sans; no Gradle dependency).
These are illustrations of the offline shortcut, not Play Store screenshots.
"""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw, ImageFont

wear = Path(__file__).resolve().parents[1]
font_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/usr/share/fonts/truetype/noto")
source = (wear / "src/main/java/app/kiloquest/wear/PausePlannerTile.java").read_text()
palette = {name: "#" + value for name, value in re.findall(r"int (\w+) = 0xff([0-9a-f]{6});", source)}
for locale in ("en", "de"):
    strings = {element.attrib["name"]: element.text for element in ET.parse(wear / f"strings-{locale}.xml").getroot()}
    for rounded in (False, True):
        # Supersample text and the round mask for clean picker downscaling.
        canvas = Image.new("RGB", (800, 800), "black" if rounded else palette["INK"])
        draw = ImageDraw.Draw(canvas)
        if rounded:
            draw.ellipse((0, 0, 799, 799), fill=palette["INK"])
        draw.rounded_rectangle((120, 239, 679, 430), radius=88, fill=palette["TEAL"])
        draw.rounded_rectangle((120, 448, 679, 639), radius=88, fill=palette["SUBTLE"])
        for y, value, size, weight, color in (
            (191, strings["pause_tile_title"], 29, "Bold", "WHITE"),
            (334, strings["pause_tile_open"], 29, "Bold", "INK"),
            (543, strings["pause_tile_intervals"], 29, "Bold", "WHITE"),
        ):
            font = ImageFont.truetype(str(font_dir / f"NotoSans-{weight}.ttf"), size * 2)
            draw.text((400, y), value, font=font, fill=palette[color], anchor="mm")
        qualifiers = ("-de" if locale == "de" else "") + ("-round" if rounded else "")
        output = wear / "tile-previews" / ("drawable" + qualifiers + "-nodpi") / "pause_planner_tile_preview.png"
        output.parent.mkdir(parents=True, exist_ok=True)
        preview = canvas.resize((400, 400), Image.Resampling.LANCZOS)
        assert preview.getpixel((0, 0)) == ((0, 0, 0) if rounded else (10, 18, 23))
        preview.quantize(colors=128, method=Image.Quantize.MEDIANCUT,
                         dither=Image.Dither.NONE).save(output, optimize=True)
