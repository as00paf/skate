#!/usr/bin/env python3
"""Draws the placeholder weapon sounds: assets/Sounds/Weapons/*.wav.

Synthetic one-shots (mono, 22050 Hz, 16-bit): shots (a general one, shotgun, launcher), dry fire, reload start and end,
bullet impacts per material (wood, metal, stone, glass, soft ground, body), explosions, and the attacks of characters
without a weapon (swing, its punch, area slam). WeaponAudio.kt names the
files and how many there are of each; change both together.
Deterministic: a fixed seed per file gives the same bytes on every run.
Usage: python3 -I tools/scripts/weapon_sounds.py assets/Sounds/Weapons   (stdlib only)
"""
import math
import os
import random
import struct
import sys
import wave

RATE = 22050
FADE = int(RATE * 0.02)


def noise(rng, seconds, decay, low=None, high=None, attack=0.0005):
    """Decaying noise, low-passed at [low] Hz and high-passed at [high] Hz."""
    out, y, z = [], 0.0, 0.0
    a = 1.0 if low is None else 1.0 - math.exp(-2.0 * math.pi * low / RATE)
    b = 0.0 if high is None else 1.0 - math.exp(-2.0 * math.pi * high / RATE)
    for i in range(int(RATE * seconds)):
        t = i / RATE
        y += a * (rng.uniform(-1.0, 1.0) - y)
        z += b * (y - z)
        out.append((y - z) * math.exp(-t / decay) * min(1.0, t / attack))
    return normalized(out)


def tone(seconds, start, end, decay, glide=0.05):
    """A decaying sine falling from [start] to [end] Hz."""
    out, phase = [], 0.0
    for i in range(int(RATE * seconds)):
        t = i / RATE
        phase += 2.0 * math.pi * (end + (start - end) * math.exp(-t / glide)) / RATE
        out.append(math.sin(phase) * math.exp(-t / decay))
    return out


def ring(rng, seconds, modes, decay):
    """Inharmonic (frequency, amplitude) modes; the higher, the shorter."""
    out = [0.0] * int(RATE * seconds)
    for freq, amp in modes:
        f = freq * rng.uniform(0.95, 1.05)
        d = decay * modes[0][0] / freq
        for i in range(len(out)):
            t = i / RATE
            out[i] += amp * math.exp(-t / d) * math.sin(2.0 * math.pi * f * t)
    return normalized(out)


def normalized(samples):
    top = max(1e-9, max(abs(s) for s in samples))
    return [s / top for s in samples]


def mix(seconds, *layers):
    """Sums (samples, gain, start second) layers, softly saturated, and fades the end out."""
    n = int(RATE * seconds)
    out = [0.0] * n
    for samples, gain, start in layers:
        first = int(RATE * start)
        for i, s in enumerate(samples[: max(0, n - first)]):
            out[first + i] += gain * s
    return [math.tanh(1.4 * s) * min(1.0, (n - 1 - i) / FADE) for i, s in enumerate(out)]


def ticks(rng, count, first, last, seconds=0.03, high=2500.0):
    return [
        (noise(rng, seconds, rng.uniform(0.002, 0.006), high=high), rng.uniform(0.1, 0.35), rng.uniform(first, last))
        for _ in range(count)
    ]


def shot(r):
    pitch = r.uniform(0.93, 1.07)
    return mix(
        0.5, (noise(r, 0.08, 0.010, high=1500.0), 1.0, 0.0), (noise(r, 0.3, 0.045, low=2200.0 * pitch), 0.9, 0.0),
        (tone(0.25, 260.0 * pitch, 70.0, 0.05, 0.02), 0.9, 0.0), (noise(r, 0.48, 0.13, low=800.0, attack=0.02), 0.3, 0.02),
    )


def shotgun(r):
    return mix(
        0.7, (noise(r, 0.1, 0.014, high=900.0), 1.0, 0.0), (noise(r, 0.5, 0.08, low=1500.0), 1.1, 0.0),
        (tone(0.4, 190.0, 48.0, 0.09, 0.03), 1.1, 0.0), (noise(r, 0.68, 0.2, low=600.0, attack=0.02), 0.4, 0.02),
    )


def launcher(r):
    return mix(
        0.5, (tone(0.4, 240.0 * r.uniform(0.95, 1.05), 80.0, 0.09, 0.06), 1.0, 0.0),
        (noise(r, 0.35, 0.07, low=700.0, attack=0.004), 0.7, 0.0), (noise(r, 0.05, 0.006, high=1800.0), 0.3, 0.0),
    )


def clack(r, start, gain, freq=1800.0):
    return [
        (noise(r, 0.05, 0.005, high=1200.0), gain, start),
        (ring(r, 0.09, [(freq, 1.0), (freq * 1.62, 0.6), (freq * 2.71, 0.3)], 0.018), 0.6 * gain, start),
    ]


def dry_fire(r):
    return mix(0.14, *clack(r, 0.0, 0.7, 2300.0), *clack(r, 0.035, 0.35, 1700.0))


def reload_start(r):
    scrape = (noise(r, 0.12, 0.08, low=4500.0, high=1800.0, attack=0.03), 0.22, 0.07)
    return mix(0.32, *clack(r, 0.0, 0.6, 1500.0), scrape, *clack(r, 0.18, 0.8, 950.0))


def reload_end(r):
    scrape = (noise(r, 0.08, 0.05, low=5000.0, high=2000.0, attack=0.02), 0.25, 0.03)
    return mix(0.3, *clack(r, 0.0, 0.6, 1300.0), scrape, *clack(r, 0.12, 1.0, 1700.0))


def impact_wood(r):
    return mix(
        0.28, (ring(r, 0.2, [(240.0, 1.0), (410.0, 0.7), (760.0, 0.4)], 0.035), 0.9, 0.0),
        (noise(r, 0.08, 0.012, low=3500.0), 0.7, 0.0), *ticks(r, 4, 0.03, 0.15),
    )


def impact_metal(r):
    return mix(
        0.45, (ring(r, 0.44, [(820.0, 1.0), (1370.0, 0.8), (2290.0, 0.7), (3610.0, 0.4)], 0.12), 0.8, 0.0),
        (noise(r, 0.05, 0.005, high=2500.0), 0.8, 0.0),
    )


def impact_stone(r):
    return mix(
        0.32, (noise(r, 0.06, 0.007, high=1800.0), 1.0, 0.0), (noise(r, 0.2, 0.03, low=1800.0), 0.6, 0.0),
        *ticks(r, 9, 0.03, 0.24),
    )


def impact_glass(r):
    pings = [
        (ring(r, 0.1, [(r.uniform(3000.0, 6500.0), 1.0)], 0.02), r.uniform(0.15, 0.4), r.uniform(0.0, 0.2))
        for _ in range(8)
    ]
    return mix(0.35, (noise(r, 0.06, 0.007, high=3000.0), 0.9, 0.0), *pings)


def impact_soft(r):
    return mix(
        0.25, (noise(r, 0.2, 0.035, low=600.0, attack=0.002), 1.0, 0.0), (tone(0.12, 130.0, 60.0, 0.03), 0.6, 0.0),
        (noise(r, 0.2, 0.05, low=3000.0, high=900.0, attack=0.01), 0.2, 0.02),
    )


def impact_body(r):
    return mix(
        0.2, (tone(0.15, 170.0, 75.0, 0.03, 0.02), 1.0, 0.0), (noise(r, 0.12, 0.018, low=900.0, attack=0.002), 0.8, 0.0),
    )


def explosion(r):
    return mix(
        1.7, (noise(r, 0.1, 0.02, high=700.0), 0.8, 0.0), (noise(r, 1.0, 0.16, low=1400.0), 1.2, 0.0),
        (tone(0.9, 110.0, 34.0, 0.22, 0.08), 1.2, 0.0), (noise(r, 1.68, 0.45, low=300.0, attack=0.04), 0.8, 0.02),
        *ticks(r, 14, 0.25, 1.2, high=1200.0),
    )


def swing(r):
    pitch = r.uniform(0.9, 1.1)
    return mix(
        0.32, (noise(r, 0.3, 0.05, low=2600.0 * pitch, high=500.0, attack=0.09), 0.9, 0.0),
        (noise(r, 0.3, 0.04, low=900.0 * pitch, attack=0.11), 0.5, 0.0),
    )


def punch(r):
    return mix(
        0.25, (tone(0.2, 210.0 * r.uniform(0.92, 1.08), 62.0, 0.045, 0.02), 1.1, 0.0),
        (noise(r, 0.05, 0.006, low=5000.0, high=700.0), 0.8, 0.0), (noise(r, 0.2, 0.03, low=700.0, attack=0.002), 0.7, 0.0),
    )


def slam(r):
    return mix(
        0.6, (tone(0.5, 130.0, 42.0, 0.12, 0.05), 1.2, 0.0), (noise(r, 0.5, 0.09, low=900.0, attack=0.003), 0.8, 0.0),
        *ticks(r, 6, 0.08, 0.4, high=1200.0),
    )


SOUNDS = {
    "shot": (3, shot),
    "shotgun": (2, shotgun),
    "launcher": (2, launcher),
    "dry_fire": (1, dry_fire),
    "reload": (2, reload_start),
    "reload_end": (1, reload_end),
    "impact_wood": (3, impact_wood),
    "impact_metal": (3, impact_metal),
    "impact_stone": (3, impact_stone),
    "impact_glass": (3, impact_glass),
    "impact_soft": (3, impact_soft),
    "impact_body": (3, impact_body),
    "explosion": (3, explosion),
    "swing": (3, swing),
    "punch": (3, punch),
    "slam": (2, slam),
}


def write(path, samples, peak=0.8):
    frames = b"".join(struct.pack("<h", int(32767 * peak * s)) for s in normalized(samples))
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(frames)


def main(root):
    os.makedirs(root, exist_ok=True)
    for name, (count, draw) in SOUNDS.items():
        for i in range(1, count + 1):
            write(os.path.join(root, f"{name}_{i:02d}.wav"), draw(random.Random(f"{name}/{i}")))


if __name__ == "__main__":
    main(sys.argv[1])
