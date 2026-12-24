#!/usr/bin/env python3
"""REN-147: draws engine-runtime/src/main/resources/textures/bullet_holes.png, the bullet hole atlas.

Original procedural art, no third-party source: 512 x 512 RGBA, two by two cells in the order of the HoleTexture enum
(default and wood on top, metal and concrete below). Each cell is transparent well before its border, so mip levels do
not bleed into the neighbour, and the colour under transparent texels is the colour of the hole's edge.
Usage: python3 -I tools/scripts/bullet_holes.py out.png   (stdlib only, deterministic)
"""
import math
import random
import struct
import sys
import zlib

CELL = 256
SAMPLES = 2


def smooth(low, high, x):
    t = min(max((x - low) / (high - low), 0.0), 1.0)
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    return tuple(p + (q - p) * t for p, q in zip(a, b))


class Jagged:
    """A radius that varies with the angle: value noise on a circle, about -1 to 1."""

    def __init__(self, seed, *counts):
        rng = random.Random(seed)
        self.octaves = [[rng.uniform(-1, 1) for _ in range(n)] for n in counts]

    def at(self, angle):
        turn = (angle / math.tau) % 1.0
        total, weight, scale = 0.0, 1.0, 0.0
        for ring in self.octaves:
            x = turn * len(ring)
            i = int(x)
            t = smooth(0, 1, x - i)
            total += weight * (ring[i % len(ring)] * (1 - t) + ring[(i + 1) % len(ring)] * t)
            scale += weight
            weight *= 0.6
        return total / scale


class Grain:
    """Value noise on a grid, 0 to 1."""

    def __init__(self, seed, size):
        rng = random.Random(seed)
        self.size = size
        self.values = [rng.random() for _ in range(size * size)]

    def at(self, x, y):
        x, y = (x + 1) / 2 * (self.size - 2), (y + 1) / 2 * (self.size - 2)
        i, j = int(x), int(y)
        u, v = smooth(0, 1, x - i), smooth(0, 1, y - j)
        row = lambda k: self.values[k * self.size + i] * (1 - u) + self.values[k * self.size + i + 1] * u
        return row(j) * (1 - v) + row(j + 1) * v


def plain():
    core, dust, grain = Jagged(1, 9, 23), Jagged(2, 7, 19, 41), Grain(3, 40)

    def shade(x, y):
        r, a = math.hypot(x, y), math.atan2(y, x)
        hole = 1 - smooth(0.0, 0.07, r - 0.24 - 0.03 * core.at(a))
        edge = 1 - smooth(-0.12, 0.14, r - 0.50 - 0.13 * dust.at(a))
        rim = mix((78, 72, 66), (128, 121, 112), grain.at(x, y))
        return mix(rim, (9, 8, 8), hole), max(hole, edge * 0.8)

    return shade


def wood():
    core, splinters, fibres = Jagged(11, 11, 29), Jagged(12, 17, 43), Grain(13, 64)

    def shade(x, y):
        a = math.atan2(y, x)
        hole = 1 - smooth(0.0, 0.06, math.hypot(x * 0.85, y) - 0.21 - 0.035 * core.at(a))
        r = math.hypot(x * 0.62, y * 1.25)
        edge = 1 - smooth(-0.03, 0.05, r - 0.40 - 0.14 * splinters.at(a))
        grain = fibres.at(x * 0.15, y)
        torn = mix((150, 103, 58), (222, 178, 118), grain)
        torn = mix(torn, (70, 42, 22), 0.75 * (1 - smooth(0.0, 0.16, math.hypot(x * 0.85, y) - 0.22)))
        return mix(torn, (14, 8, 5), hole), max(hole, edge * 0.92)

    return shade


def metal():
    core, flakes, scratches = Jagged(21, 9, 21), Jagged(22, 8, 21, 47), Grain(23, 90)

    def shade(x, y):
        r, a = math.hypot(x, y), math.atan2(y, x)
        hole = 1 - smooth(0.0, 0.035, r - 0.23 - 0.012 * core.at(a))
        lip = smooth(0.22, 0.27, r) * (1 - smooth(0.33, 0.39, r))
        light = 0.5 - 0.5 * math.sin(a + 0.7)
        bare = mix((92, 95, 100), (226, 229, 233), light * (0.75 + 0.25 * scratches.at(x, y)))
        dent = mix((44, 45, 48), (104, 106, 110), smooth(0.36, 0.62, r) * (0.6 + 0.4 * scratches.at(x, y)))
        edge = 1 - smooth(-0.16, 0.08, r - 0.55 - 0.08 * flakes.at(a))
        return mix(mix(dent, bare, lip), (6, 6, 7), hole), max(hole, lip, edge * 0.75)

    return shade


def concrete():
    core, chips, grain, cracks = Jagged(31, 9, 25), Jagged(32, 9, 23, 57), Grain(33, 70), random.Random(34)
    lines = [(cracks.uniform(0, math.tau), cracks.uniform(0.66, 0.86), cracks.uniform(4, 9)) for _ in range(5)]

    def shade(x, y):
        r, a = math.hypot(x, y), math.atan2(y, x)
        hole = 1 - smooth(0.0, 0.09, r - 0.17 - 0.03 * core.at(a))
        rim = 0.52 + 0.13 * chips.at(a)
        crater = 1 - smooth(-0.02, 0.025, r - rim)
        slope = smooth(0.15, rim, r)
        stone = mix((86, 83, 79), (206, 202, 194), 0.75 * slope + 0.25 * grain.at(x, y))
        stone = mix(stone, (96, 93, 88), 0.55 * smooth(-0.09, 0.0, r - rim) * (0.5 + 0.5 * math.sin(a + 0.7)))
        crack = 0.0
        for angle, length, wave in lines:
            off = math.sin(a - angle - 0.10 * math.sin(r * wave * 3)) * r
            if math.cos(a - angle) > 0:
                crack = max(crack, (1 - smooth(0.006, 0.018, abs(off))) * (1 - smooth(length - 0.15, length, r)))
        stone = mix((52, 50, 47), stone, crater)
        return mix(stone, (15, 14, 13), hole), max(hole, crater * 0.95, crack * 0.8)

    return shade


def texel(shade, px, py):
    red = green = blue = alpha = 0.0
    for sy in range(SAMPLES):
        for sx in range(SAMPLES):
            x = (px + (sx + 0.5) / SAMPLES) / CELL * 2 - 1
            y = (py + (sy + 0.5) / SAMPLES) / CELL * 2 - 1
            colour, a = shade(x, y)
            a *= 1 - smooth(0.82, 0.92, math.hypot(x, y))
            weight = a + 1e-3
            red, green, blue = red + colour[0] * weight, green + colour[1] * weight, blue + colour[2] * weight
            alpha += a
    n = SAMPLES * SAMPLES
    total = alpha + n * 1e-3
    return bytes(round(v) for v in (red / total, green / total, blue / total, alpha / n * 255))


def png(width, height, rows):
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    body = zlib.compress(b"".join(b"\0" + row for row in rows), 9)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", body) + chunk(b"IEND", b"")


def main():
    rows = []
    for pair in ((plain(), wood()), (metal(), concrete())):
        for y in range(CELL):
            rows.append(b"".join(texel(shade, x, y) for shade in pair for x in range(CELL)))
    with open(sys.argv[1], "wb") as out:
        out.write(png(2 * CELL, 2 * CELL, rows))


if __name__ == "__main__":
    main()
