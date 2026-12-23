#!/usr/bin/env python3
"""GUI-66: draws assets/Textures/overlay_vignette.png and overlay_glow.png, the damage overlays' images.

White 256 x 256 RGBA whose alpha carries the shape, so a UI image's tint colours it. The vignette is clear in the middle
and full in the corners; the glow is full at its centre and clear at its rim.
Usage: python3 -I tools/scripts/screen_overlays.py [out_dir]   (needs Pillow)
"""
import math
import os
import sys

from PIL import Image

SIZE = 256
VIGNETTE_CLEAR = 0.45
VIGNETTE_FULL = 1.35


def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


def draw(path, alpha):
    image = Image.new("RGBA", (SIZE, SIZE))
    pixels = image.load()
    for y in range(SIZE):
        for x in range(SIZE):
            u = (x + 0.5) / SIZE * 2 - 1
            v = (y + 0.5) / SIZE * 2 - 1
            pixels[x, y] = (255, 255, 255, round(255 * alpha(math.hypot(u, v))))
    image.save(path)
    print(path)


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "assets/Textures"
    draw(os.path.join(out, "overlay_vignette.png"),
         lambda r: smooth((r - VIGNETTE_CLEAR) / (VIGNETTE_FULL - VIGNETTE_CLEAR)))
    draw(os.path.join(out, "overlay_glow.png"), lambda r: smooth(1 - r))


if __name__ == "__main__":
    main()
