"""Cuts a song into a loop that starts over on the beat, at a wanted loudness, and prints how the seam measures (AST-132).

Usage: blender --background --factory-startup --python-exit-code 1 --python tools/scripts/music_loop.py -- <song> <out.ogg|out.mp3> <start s> <length in samples> <LUFS> [kbit/s]
Needs Blender 5 (its numpy, and its aud module to read and write sound).
"""
import sys

import aud
import numpy as np

FADE = .03          # seconds before the first beat, where the end of the loop turns into the lead-in of its start


def read(path):
    sound = aud.Sound(path)
    return sound.data().astype(np.float64), int(sound.specs[0])


def biquad(x, b, a):
    """The filter's response applied to the whole of x at once, by its spectrum."""
    n = len(x) + 48000
    z = np.exp(-2j * np.pi * np.fft.rfftfreq(n))
    h = (b[0] + b[1] * z + b[2] * z * z) / (1 + a[0] * z + a[1] * z * z)
    return np.fft.irfft(np.fft.rfft(x, n, axis=0) * h[:, None], n, axis=0)[:len(x)]


def loudness(x, rate):
    """Integrated loudness in LUFS, ITU-R BS.1770 with its two gates; its filters are given for 48 kHz."""
    if rate != 48000:
        at = np.arange(int(len(x) * 48000 / rate)) * rate / 48000
        x = np.stack([np.interp(at, np.arange(len(x)), c) for c in x.T], 1)
    x = biquad(x, (1.53512485958697, -2.69169618940638, 1.19839281085285), (-1.69065929318241, .73248077421585))
    x = biquad(x, (1, -2, 1), (-1.99004745483398, .99007225036621))
    total = np.concatenate([[0], np.cumsum((x ** 2).sum(1))])
    starts = np.arange(0, len(x) - 19200, 4800)
    power = (total[starts + 19200] - total[starts]) / 19200
    level = lambda p: -.691 + 10 * np.log10(p.mean())
    loud = power[power > 10 ** ((-70 + .691) / 10)]
    return level(loud[loud > 10 ** ((level(loud) - 10 + .691) / 10)])


def seam(x, rate):
    """The step across the seam and the quietest 5 ms in the 100 ms around it, each beside what is usual in the song."""
    y = np.roll(x, rate, 0)                                 # the seam is now at one second
    step = np.abs(np.diff(y, axis=0)).max(1)
    level = lambda i, n: 10 * np.log10((y[i:i + n] ** 2).mean() + 1e-12)
    n = rate // 200
    dips = [min(level(c + k * n, n) for k in range(-10, 10)) for c in range(rate, len(y) - rate, rate // 8)]
    near = int(.4 * rate)
    found = {"step": step[rate - 1], "99% of the steps": np.percentile(step, 99), "largest step": step.max(),
             "quietest 5 ms, dB": dips[0], "elsewhere, dB": min(dips[1:]), "median, dB": np.median(dips),
             "0.4 s before, dB": level(rate - near, near), "0.4 s after, dB": level(rate, near)}
    return ", ".join(f"{name} {value:.4g}" for name, value in found.items())


def main(song, out, start, length, lufs, kbit=128):
    x, rate = read(song)
    first, length, fade = int(float(start) * rate), int(length), int(FADE * rate)
    loop = x[first:first + length].copy()
    t = np.linspace(0, np.pi / 2, fade)[:, None]
    loop[-fade:] = loop[-fade:] * np.cos(t) + x[first - fade:first] * np.sin(t)
    loop *= 10 ** ((float(lufs) - loudness(loop, rate)) / 20)
    print("cut", len(loop), "samples,", round(len(loop) / rate, 3), "s, peak", round(float(np.abs(loop).max()), 3), "|", seam(loop, rate))
    ogg = out.endswith(".ogg")
    container, codec = (aud.CONTAINER_OGG, aud.CODEC_VORBIS) if ogg else (aud.CONTAINER_MP3, aud.CODEC_MP3)
    aud.Sound.buffer(loop.astype(np.float32), rate).write(out, rate, loop.shape[1], aud.FORMAT_S16, container, codec, int(kbit) * 1000)
    back, rate = read(out)
    print("file", len(back), "samples, LUFS", round(float(loudness(back, rate)), 2), "|", seam(back, rate))


if __name__ == "__main__":
    main(*sys.argv[sys.argv.index("--") + 1:])
