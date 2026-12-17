#!/usr/bin/env python3
"""TLG-138: draws assets/Textures/splash_neutral.png, the engine's default game splash.

A new project's export shows it until the project sets its own splash, so it carries no game art: a dark charcoal
field with a soft vignette and "Made with Skate" in Victor Mono (SIL OFL 1.1, bundled in assets/Fonts).
Deterministic: no randomness, and the same Pillow version gives the same bytes. 1280 x 720 RGB.
Usage: python3 tools/scripts/neutral_splash.py assets/Fonts/VictorMono-Regular.ttf out.png   (needs Pillow)
"""
import math, sys
from PIL import Image, ImageDraw, ImageFont

W, H = 1280, 720
font_path, out = sys.argv[1], sys.argv[2]
img = Image.new("RGB", (W, H))
px = img.load()
cx, cy, reach = W / 2, H / 2, math.hypot(W / 2, H / 2)
for y in range(H):
    for x in range(W):
        d = math.hypot(x - cx, y - cy) / reach
        v = 34 - 18 * d * d  # centre #222428-ish, corners darker
        px[x, y] = (int(v), int(v + 1), int(v + 4))
draw = ImageDraw.Draw(img)
title = ImageFont.truetype(font_path, 56)
small = ImageFont.truetype(font_path, 22)


def centred(text, font, y, fill):
    box = draw.textbbox((0, 0), text, font=font)
    draw.text(((W - (box[2] - box[0])) / 2 - box[0], y), text, font=font, fill=fill)


centred("Made with", small, H / 2 - 62, (140, 144, 152))
centred("SKATE", title, H / 2 - 30, (226, 228, 232))
draw.line([(W / 2 - 60, H / 2 + 52), (W / 2 + 60, H / 2 + 52)], fill=(90, 94, 102), width=2)
img.save(out, optimize=True)
