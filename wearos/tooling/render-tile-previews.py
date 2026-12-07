#!/usr/bin/env python3
"""Regenerate checked-in carousel previews (Pillow + Noto Sans; no Gradle dependency).
These are illustrations of the offline shortcut, not Play Store screenshots.
"""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

from PIL import Image, ImageChops, ImageDraw, ImageFont

wear = Path(__file__).resolve().parents[1]
font_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("/usr/share/fonts/truetype/noto")
source = (wear / "src/main/java/app/kiloquest/wear/PausePlannerTile.java").read_text()
palette = {name: "#" + value for name, value in re.findall(r"int (\w+) = 0xff([0-9a-f]{6});", source)}


def render(strings, rounded, background):
    # Supersample text and the round mask for clean picker downscaling.
    canvas = Image.new("RGB", (800, 800), "black" if rounded else background)
    draw = ImageDraw.Draw(canvas)
    if rounded:
        draw.ellipse((0, 0, 799, 799), fill=background)
    draw.rounded_rectangle((120, 239, 679, 430), radius=88, fill=palette["TEAL"])
    draw.rounded_rectangle((120, 448, 679, 639), radius=88, fill=palette["SUBTLE"])
    for y, value, size, weight, color in (
        (191, strings["pause_tile_title"], 29, "Bold", "WHITE"),
        (334, strings["pause_tile_open"], 29, "Bold", "INK"),
        (543, strings["pause_tile_intervals"], 29, "Bold", "WHITE"),
    ):
        font = ImageFont.truetype(str(font_dir / f"NotoSans-{weight}.ttf"), size * 2)
        draw.text((400, y), value, font=font, fill=palette[color], anchor="mm")
    return canvas.resize((400, 400), Image.Resampling.LANCZOS)


for locale in ("en", "de"):
    strings = {element.attrib["name"]: element.text for element in ET.parse(wear / f"strings-{locale}.xml").getroot()}
    for rounded in (False, True):
        previous = render(strings, rounded, palette["INK"])
        current = render(strings, rounded, palette["TILE_BACKGROUND"])
        # Preserve the old quantized text and card pixels where the background
        # cannot affect them. Use the new render only for changed pixels.
        channels = ImageChops.difference(previous, current).split()
        mask = ImageChops.lighter(ImageChops.lighter(channels[0], channels[1]), channels[2])
        mask = mask.point([0] + [255] * 255)
        previous_palette = previous.quantize(
            colors=128, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert("RGB")
        preview = Image.composite(current, previous_palette, mask)
        assert preview.getpixel((200, 18)) == (0, 0, 0)
        qualifiers = ("-de" if locale == "de" else "") + ("-round" if rounded else "")
        output = wear / "tile-previews" / ("drawable" + qualifiers + "-nodpi") / "pause_planner_tile_preview.png"
        output.parent.mkdir(parents=True, exist_ok=True)
        preview.save(output, optimize=True)
