#!/usr/bin/env python3
"""Draws the placeholder engine sounds of vehicles: assets/Sounds/Vehicles/engine_*.wav.

A synthetic four-cylinder four-stroke (two firings per crank turn): every firing is a pressure pulse ringing through a
few exhaust resonances, with a little noise. Loops: load_low (1500 rpm, throttle open), load_high (4500 rpm, throttle
open), coast (1800 rpm, throttle closed; also the idle) and limiter (6000 rpm, ignition cut in bursts). One-shot: shift
(clutch thump and exhaust burp). VehicleEngineAudio.kt names the rpm each loop was drawn at; change both together.
Mono, 22050 Hz, 16-bit. A loop holds whole engine cycles and its tails wrap around, so it repeats without a seam.
Deterministic: a fixed seed per file gives the same bytes on every run.
Usage: python3 -I tools/scripts/vehicle_engine_sounds.py assets/Sounds/Vehicles   (stdlib only)
"""
import math
import os
import random
import struct
import sys
import wave

RATE = 22050
CYLINDERS = 4


def lowpass_loop(samples, cutoff):
    """One-pole low-pass run twice around the loop, so the end flows into the start."""
    a = 1.0 - math.exp(-2.0 * math.pi * cutoff / RATE)
    y, out = 0.0, samples
    for _ in range(2):
        out = []
        for s in samples:
            y += a * (s - y)
            out.append(y)
    return out


def without_mean(samples):
    mean = sum(samples) / len(samples)
    return [s - mean for s in samples]


def normalized(samples):
    top = max(1e-9, max(abs(s) for s in samples))
    return [s / top for s in samples]


def pulse(rng, resonances, noise, seconds):
    """One firing: damped (frequency, amplitude, decay) sines under a short burst of noise."""
    out = []
    for i in range(int(RATE * seconds)):
        t = i / RATE
        s = sum(amp * math.exp(-t / decay) * math.sin(2.0 * math.pi * freq * t) for freq, amp, decay in resonances)
        out.append(s + noise * math.exp(-t / 0.004) * rng.uniform(-1.0, 1.0))
    return out


def engine_loop(rng, rpm, cycles, resonances, noise, jitter, cutoff, cut=None):
    """[cycles] engine cycles (two crank turns each); [cut] says which firings the ignition skips."""
    cycle = RATE * 120.0 / rpm
    if abs(cycle - round(cycle)) > 1e-6:
        raise ValueError(f"{rpm} rpm has no whole number of samples per cycle")
    n = int(round(cycle)) * cycles
    out = [0.0] * n
    uneven = [1.0 + rng.uniform(-0.18, 0.18) for _ in range(CYLINDERS)]
    for k in range(cycles * CYLINDERS):
        amp = uneven[k % CYLINDERS] * (1.0 + rng.uniform(-jitter, jitter))
        if cut is not None and cut(k):
            amp *= 0.12
        start = int(round(k * cycle / CYLINDERS))
        for i, s in enumerate(pulse(rng, resonances, noise, 0.06)):
            out[(start + i) % n] += amp * s
    return lowpass_loop(without_mean(out), cutoff)


def shift(rng):
    n = int(RATE * 0.24)
    out = []
    low = 0.0
    for i in range(n):
        t = i / RATE
        thump = math.exp(-t / 0.03) * math.sin(2.0 * math.pi * 75.0 * t)
        clunk = 0.35 * math.exp(-t / 0.008) * math.sin(2.0 * math.pi * 640.0 * t)
        low += 0.18 * (rng.uniform(-1.0, 1.0) - low)
        burp = 1.6 * low * math.exp(-((t - 0.07) / 0.03) ** 2)
        out.append((thump + clunk + burp) * min(1.0, i / 40.0) * min(1.0, (n - 1 - i) / 400.0))
    return out


OPEN_LOW = [(95.0, 1.0, 0.022), (190.0, 0.7, 0.014), (410.0, 0.4, 0.007), (900.0, 0.15, 0.003)]
OPEN_HIGH = [(150.0, 0.8, 0.010), (310.0, 1.0, 0.007), (720.0, 0.6, 0.004), (1500.0, 0.3, 0.002)]
CLOSED = [(80.0, 1.0, 0.020), (165.0, 0.45, 0.012), (330.0, 0.15, 0.006)]

SOUNDS = {
    "engine_load_low": lambda r: engine_loop(r, 1500, 13, OPEN_LOW, 0.35, 0.10, 3200.0),
    "engine_load_high": lambda r: engine_loop(r, 4500, 38, OPEN_HIGH, 0.40, 0.08, 5200.0),
    "engine_coast": lambda r: engine_loop(r, 1800, 15, CLOSED, 0.12, 0.14, 1400.0),
    "engine_limiter": lambda r: engine_loop(r, 6000, 48, OPEN_HIGH, 0.5, 0.10, 5200.0, cut=lambda k: k % 16 >= 9),
    "engine_shift": shift,
}


def write(path, samples, peak=0.7):
    frames = b"".join(struct.pack("<h", int(32767 * peak * s)) for s in normalized(samples))
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(frames)


def main(root):
    os.makedirs(root, exist_ok=True)
    for name, draw in SOUNDS.items():
        write(os.path.join(root, f"{name}.wav"), draw(random.Random(f"{name}/1")))


if __name__ == "__main__":
    main(sys.argv[1])
