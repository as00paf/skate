#!/usr/bin/env python3
"""GPL-28 (GPL-24g): draws assets/Textures/tattoo_star.png, the bundled placeholder tattoo.

A five-pointed ink star on a transparent background, 256 x 256 RGBA, drawn 4x larger then reduced for smooth edges.
Usage: python3 tools/scripts/tattoo_star.py [out.png]   (needs Pillow)
"""
import math
import sys

from PIL import Image, ImageDraw

SIZE = 256
SCALE = 4
INK = (24, 30, 58, 235)


def star(cx, cy, outer, inner):
    points = []
    for i in range(10):
        r = outer if i % 2 == 0 else inner
        a = -math.pi / 2 + i * math.pi / 5
        points.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    return points


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "assets/Textures/tattoo_star.png"
    big = SIZE * SCALE
    image = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    c = big / 2
    draw.polygon(star(c, c + big * 0.04, big * 0.46, big * 0.19), fill=INK)
    # A hollow centre, so it reads as a tattoo outline rather than a sticker
    draw.polygon(star(c, c + big * 0.04, big * 0.30, big * 0.12), fill=(0, 0, 0, 0))
    image.resize((SIZE, SIZE), Image.LANCZOS).save(out)
    print(out)


if __name__ == "__main__":
    main()
