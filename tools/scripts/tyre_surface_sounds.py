#!/usr/bin/env python3
"""Draws the placeholder tyre and skid loops of vehicles: assets/Sounds/Surfaces/<surface>/tyre_01.wav and skid_01.wav.

Surfaces: asphalt, concrete, dirt, gravel, grass, sand, snow and water. Synthetic, in the style of the other
surface placeholders (mono, 22050 Hz, 16-bit): a tyre is a band of road noise with the surface's grit on top (joints on
concrete, pebbles on gravel, swish on grass, spray on water); a skid is a tonal squeal on hard ground and a scrape or
spray on loose ground. Each loop is faded at both ends of a constant body so it loops without a pop.
Deterministic: a fixed seed per file gives the same bytes on every run.
Usage: python3 -I tools/scripts/tyre_surface_sounds.py assets/Sounds/Surfaces   (stdlib only)
"""
import math
import os
import random
import struct
import sys
import wave

RATE = 22050
TYRE_SECONDS = 1.0
SKID_SECONDS = 0.8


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


def normalized(samples):
    top = max(1e-9, max(abs(s) for s in samples))
    return [s / top for s in samples]


def mix(*layers):
    return [sum(parts) for parts in zip(*layers)]


def scaled(samples, amp):
    return [s * amp for s in samples]


def loop_env(n, fade):
    return [min(1.0, i / fade, (n - 1 - i) / fade) for i in range(n)]


def grains(rng, n, rate, decay, lo, hi, amp=1.0):
    """Short noise bursts (pebbles, crackles, snow crunch) at [rate] per second, band-passed to lo..hi Hz."""
    out = [0.0] * n
    for _ in range(int(n / RATE * rate)):
        start = rng.randrange(n)
        a = amp * rng.uniform(0.3, 1.0)
        for i in range(int(RATE * decay * 4)):
            j = start + i
            if j >= n:
                break
            out[j] += a * math.exp(-i / (RATE * decay)) * rng.uniform(-1.0, 1.0)
    return band(out, lo, hi)


def thumps(n, count, freq, decay):
    """Evenly spaced low knocks: the joints of concrete slabs."""
    out = [0.0] * n
    for k in range(count):
        start = int(n * (k + 0.5) / count)
        for i in range(int(RATE * decay * 4)):
            j = start + i
            if j >= n:
                break
            out[j] += math.exp(-i / (RATE * decay)) * math.sin(2.0 * math.pi * freq * i / RATE)
    return out


def squeal(rng, n, freq, vibrato):
    """A rubber squeal: a few harmonics wandering around [freq], over a little hiss."""
    out = []
    phase = 0.0
    drift = rng.uniform(0.0, 2.0 * math.pi)
    for i in range(n):
        t = i / RATE
        f = freq * (1.0 + vibrato * math.sin(2.0 * math.pi * 5.5 * t + drift) + 0.4 * vibrato * math.sin(2.0 * math.pi * 1.3 * t))
        phase += 2.0 * math.pi * f / RATE
        out.append(math.sin(phase) + 0.45 * math.sin(2.0 * phase) + 0.2 * math.sin(3.0 * phase))
    return mix(normalized(out), scaled(normalized(band(noise(rng, n), 1500.0, 6000.0)), 0.25))


def rumble(rng, n, lo, hi):
    return normalized(band(noise(rng, n), lo, hi))


def tyre(surface, rng, n):
    if surface == "asphalt":
        return mix(rumble(rng, n, 60.0, 500.0), scaled(rumble(rng, n, 800.0, 2500.0), 0.15))
    if surface == "concrete":
        return mix(rumble(rng, n, 80.0, 800.0), scaled(rumble(rng, n, 1000.0, 3000.0), 0.2),
                   scaled(normalized(thumps(n, 2, 70.0, 0.02)), 0.8))
    if surface == "dirt":
        return mix(rumble(rng, n, 50.0, 400.0), scaled(normalized(grains(rng, n, 120, 0.004, 300.0, 2000.0)), 0.6))
    if surface == "gravel":
        return mix(scaled(rumble(rng, n, 60.0, 500.0), 0.6), normalized(grains(rng, n, 450, 0.0025, 800.0, 5000.0)))
    if surface == "grass":
        return mix(scaled(rumble(rng, n, 50.0, 300.0), 0.5), rumble(rng, n, 1500.0, 5000.0))
    if surface == "sand":
        return mix(scaled(rumble(rng, n, 50.0, 250.0), 0.5), rumble(rng, n, 400.0, 2200.0))
    if surface == "snow":
        return mix(scaled(rumble(rng, n, 50.0, 300.0), 0.4), normalized(grains(rng, n, 300, 0.006, 900.0, 4000.0)))
    if surface == "water":
        wobble = [0.75 + 0.25 * math.sin(2.0 * math.pi * 4.0 * i / n) for i in range(n)]
        return mix([s * w for s, w in zip(rumble(rng, n, 1800.0, 8000.0), wobble)], scaled(rumble(rng, n, 100.0, 600.0), 0.4))
    raise ValueError(surface)


def skid(surface, rng, n):
    if surface == "asphalt":
        return squeal(rng, n, 1100.0, 0.03)
    if surface == "concrete":
        return squeal(rng, n, 1350.0, 0.04)
    if surface == "dirt":
        return mix(rumble(rng, n, 200.0, 2500.0), scaled(normalized(grains(rng, n, 200, 0.005, 300.0, 3000.0)), 0.7))
    if surface == "gravel":
        return mix(scaled(rumble(rng, n, 300.0, 3000.0), 0.5), normalized(grains(rng, n, 900, 0.003, 1000.0, 6000.0)))
    if surface == "grass":
        return mix(rumble(rng, n, 800.0, 4000.0), scaled(normalized(grains(rng, n, 150, 0.008, 200.0, 1200.0)), 0.5))
    if surface == "sand":
        return mix(rumble(rng, n, 600.0, 4000.0), scaled(rumble(rng, n, 80.0, 400.0), 0.4))
    if surface == "snow":
        return mix(normalized(grains(rng, n, 600, 0.005, 1200.0, 5000.0)), scaled(rumble(rng, n, 500.0, 2000.0), 0.4))
    if surface == "water":
        return mix(rumble(rng, n, 2500.0, 9000.0), scaled(rumble(rng, n, 300.0, 1500.0), 0.5))
    raise ValueError(surface)


SURFACES = ["asphalt", "concrete", "dirt", "gravel", "grass", "sand", "snow", "water"]
SETS = [("tyre", tyre, TYRE_SECONDS), ("skid", skid, SKID_SECONDS)]


def write(path, samples, peak=0.7):
    samples = normalized(samples)
    frames = b"".join(struct.pack("<h", int(32767 * peak * s)) for s in samples)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(frames)


def main(root):
    for surface in SURFACES:
        folder = os.path.join(root, surface)
        os.makedirs(folder, exist_ok=True)
        for kind, draw, seconds in SETS:
            rng = random.Random(f"{surface}/{kind}/1")
            n = int(RATE * seconds)
            body = draw(surface, rng, n)
            write(os.path.join(folder, f"{kind}_01.wav"), [s * e for s, e in zip(body, loop_env(n, int(RATE * 0.02)))])


if __name__ == "__main__":
    main(sys.argv[1])
