#!/usr/bin/env python3
"""Draws the placeholder sets of the zone-only surfaces: assets/Sounds/Surfaces/puddle and glass_shards.

Synthetic, in the style of the other surface placeholders (mono, 22050 Hz, 16-bit): puddle splashes are band-passed
noise with a few bubble chirps, glass crunches are clusters of bright clicks and short pings. Footsteps (3), landings
(2), and roll and slide loops (1 each, faded at both ends of a constant body so they loop without a pop).
Deterministic: a fixed seed per file gives the same bytes on every run.
Usage: python3 tools/scripts/surface_overlay_sounds.py assets/Sounds/Surfaces   (stdlib only)
"""
import math
import os
import random
import struct
import sys
import wave

RATE = 22050


def lowpass(samples, cutoff):
    a = 1.0 - math.exp(-2.0 * math.pi * cutoff / RATE)
    out, y = [], 0.0
    for s in samples:
        y += a * (s - y)
        out.append(y)
    return out


def highpass(samples, cutoff):
    low = lowpass(samples, cutoff)
    return [s - l for s, l in zip(samples, low)]


def band(samples, lo, hi):
    return lowpass(highpass(samples, lo), hi)


def noise(rng, n):
    return [rng.uniform(-1.0, 1.0) for _ in range(n)]


def chirp(out, start, length, f0, f1, amp):
    phase = 0.0
    for i in range(length):
        t = i / length
        phase += 2.0 * math.pi * (f0 + (f1 - f0) * t) / RATE
        j = start + i
        if j < len(out):
            out[j] += amp * math.sin(phase) * math.sin(math.pi * t) * (1.0 - t)


def click(out, rng, start, amp, decay, ping=0.0):
    freq = rng.uniform(3000.0, 6500.0)
    for i in range(int(RATE * decay * 4)):
        j = start + i
        if j >= len(out):
            break
        env = math.exp(-i / (RATE * decay))
        out[j] += amp * env * (rng.uniform(-1.0, 1.0) + ping * math.sin(2.0 * math.pi * freq * i / RATE))


def burst_env(n, attack, decay):
    return [min(1.0, i / max(1, attack)) * math.exp(-i / (RATE * decay)) for i in range(n)]


def loop_env(n, fade):
    return [min(1.0, i / fade, (n - 1 - i) / fade) for i in range(n)]


def puddle(rng, seconds, kind):
    n = int(RATE * seconds)
    if kind in ("footstep", "land"):
        decay = 0.06 if kind == "footstep" else 0.14
        body = band(noise(rng, n), 700.0, 3200.0)
        out = [s * e for s, e in zip(body, burst_env(n, int(RATE * 0.004), decay))]
        for _ in range(3 if kind == "footstep" else 6):
            start = int(rng.uniform(0.01, seconds * 0.6) * RATE)
            chirp(out, start, int(RATE * rng.uniform(0.02, 0.05)), rng.uniform(350, 600), rng.uniform(900, 1500), 0.5)
        return out
    body = band(noise(rng, n), 500.0, 2500.0 if kind == "roll" else 4000.0)
    wobble = [0.7 + 0.3 * math.sin(2.0 * math.pi * 3.0 * i / n) for i in range(n)]
    out = [s * w for s, w in zip(body, wobble)]
    for _ in range(int(seconds * (10 if kind == "roll" else 6))):
        start = int(rng.uniform(0.0, seconds - 0.06) * RATE)
        chirp(out, start, int(RATE * rng.uniform(0.015, 0.04)), rng.uniform(400, 700), rng.uniform(900, 1600), 0.35)
    return [s * e for s, e in zip(out, loop_env(n, int(RATE * 0.02)))]


def glass(rng, seconds, kind):
    n = int(RATE * seconds)
    out = [0.0] * n
    if kind in ("footstep", "land"):
        count, spread = (28, 0.08) if kind == "footstep" else (60, 0.18)
        for _ in range(count):
            start = int(rng.expovariate(1.0 / spread) * RATE) % n
            click(out, rng, start, rng.uniform(0.3, 1.0), rng.uniform(0.002, 0.006), ping=rng.uniform(0.0, 0.8))
        return highpass(out, 1500.0)
    rate = 70 if kind == "roll" else 160
    for _ in range(int(seconds * rate)):
        start = int(rng.uniform(0.0, seconds) * RATE)
        click(out, rng, start, rng.uniform(0.2, 0.8), rng.uniform(0.0015, 0.004), ping=rng.uniform(0.0, 0.5))
    if kind == "slide":
        hiss = band(noise(rng, n), 2500.0, 7000.0)
        out = [s + 0.25 * h for s, h in zip(out, hiss)]
    return [s * e for s, e in zip(highpass(out, 1500.0), loop_env(n, int(RATE * 0.02)))]


SETS = [("footstep", 3, 0.22), ("land", 2, 0.45), ("roll", 1, 1.0), ("slide", 1, 0.8)]
SURFACES = {"puddle": puddle, "glass_shards": glass}


def write(path, samples, peak=0.7):
    top = max(1e-9, max(abs(s) for s in samples))
    frames = b"".join(struct.pack("<h", int(32767 * peak * s / top)) for s in samples)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(frames)


def main(root):
    for surface, draw in SURFACES.items():
        folder = os.path.join(root, surface)
        os.makedirs(folder, exist_ok=True)
        for kind, count, seconds in SETS:
            for index in range(1, count + 1):
                rng = random.Random(f"{surface}/{kind}/{index}")
                write(os.path.join(folder, f"{kind}_{index:02d}.wav"), draw(rng, seconds, kind))


if __name__ == "__main__":
    main(sys.argv[1])
