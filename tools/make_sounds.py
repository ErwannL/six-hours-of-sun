"""Makes every sound of the game from scratch, so there is nothing to license. Needs numpy.

python3 tools/make_sounds.py app/src/main/assets/audio
"""
import sys
import wave
from pathlib import Path

import numpy as np

RATE = 48000
random = np.random.default_rng(6)


def seconds(length):
    return np.arange(int(length * RATE)) / RATE


def save(name, sound, peak):
    sound = sound * peak / np.abs(sound).max()
    with wave.open(str(Path(sys.argv[1]) / f"{name}.wav"), "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(RATE)
        f.writeframes((sound * 32767).astype("<i2").tobytes())


def soft_ends(sound, start=0.002, end=0.03):
    a, b = int(start * RATE), int(end * RATE)
    sound[:a] *= np.linspace(0, 1, a)
    sound[-b:] *= np.linspace(1, 0, b)
    return sound


def pitch(note):
    return 440 * 2 ** ((note - 69) / 12)


def pluck(note, length=1.4):
    """A thumb piano: a tine, its high overtone that dies at once, and the tap of the thumb."""
    t, f = seconds(length), pitch(note)
    tine = np.sin(2 * np.pi * f * t) * np.exp(-4.2 * t)
    body = 0.25 * np.sin(2 * np.pi * 2 * f * t) * np.exp(-7 * t)
    ring = 0.16 * np.sin(2 * np.pi * 5.4 * f * t) * np.exp(-26 * t)
    return soft_ends(tine + body + ring)


def band(sound, low, high):
    """Keeps a band of the sound. It works on the circle, so a loop stays a loop."""
    spectrum = np.fft.rfft(sound)
    f = np.fft.rfftfreq(len(sound), 1 / RATE)
    return np.fft.irfft(spectrum / (1 + (low / np.maximum(f, 1)) ** 4) / (1 + (f / high) ** 4), len(sound))


def knock(f, length=0.16, dull=2200):
    """Wood on wood."""
    t = seconds(length)
    wood = np.sin(2 * np.pi * f * t) * np.exp(-38 * t) + 0.5 * np.sin(2 * np.pi * 2.76 * f * t) * np.exp(-60 * t)
    tap = band(random.normal(size=len(t)), 300, dull) * np.exp(-120 * t)
    return soft_ends(wood + 1.4 * tap / np.abs(tap).max() * 0.5, 0.001)


def mix(length, *parts):
    out = np.zeros(int(length * RATE))
    for at, sound in parts:
        i = int(at * RATE)
        out[i : i + len(sound)] += sound[: len(out) - i]
    return soft_ends(out)


def chirp(start, end, length):
    t = seconds(length)
    x = t / length
    f = start + (end - start) * x + 180 * np.sin(2 * np.pi * 28 * t)
    return np.sin(2 * np.pi * np.cumsum(f) / RATE) * np.sin(np.pi * x) ** 1.5


def garden(length=24):
    """A quiet garden in the morning: wind in the leaves and two birds that talk now and then."""
    n = length * RATE
    t = np.arange(n) / RATE
    gust = 0.6 + 0.25 * np.sin(2 * np.pi * t * 2 / length) + 0.15 * np.sin(2 * np.pi * t * 5 / length + 1)
    wind = band(random.normal(size=n), 180, 900)
    leaves = band(random.normal(size=n), 2500, 6000)
    out = 0.5 * gust * wind / wind.std() + 0.16 * gust**2 * leaves / leaves.std()
    for at, calls in ((2.5, 3), (7.8, 2), (9.1, 4), (15.4, 3), (20.2, 2)):
        high = at in (7.8, 15.4)
        for i in range(calls):
            call = chirp(4300, 3500, 0.11) if high else chirp(2900, 3600, 0.15)
            j = int((at + i * (0.17 if high else 0.24)) * RATE)
            out[j : j + len(call)] += call * (1.1 if high else 1.5)
    return out


# The sun climbs a pentatonic scale to noon and comes down again.
for step, note in enumerate((62, 64, 66, 69, 71, 74, 76, 78)):
    save(f"sun{step}", pluck(note), 0.5)
save("pick", knock(620), 0.4)
save("put", mix(0.3, (0, knock(330, 0.2, 1500)), (0.035, 0.4 * knock(410, 0.16, 1500))), 0.6)
save("turn", mix(0.35, (0, 0.7 * knock(520)), (0.13, knock(390, 0.2))), 0.5)
t = seconds(0.75)
roll = band(random.normal(size=len(t)), 120, 700) * np.sin(np.pi * t / 0.75) ** 1.2 * (1 + 0.5 * np.sin(2 * np.pi * 17 * t))
save("table", mix(0.95, (0, roll / np.abs(roll).max()), (0.7, 0.8 * knock(240, 0.22, 1200))), 0.45)
save("happy", mix(1.5, (0, pluck(74)), (0.09, pluck(78))), 0.55)
save("unhappy", mix(1.2, (0, pluck(62)), (0.12, 0.8 * pluck(59))), 0.35)
save("solved", mix(3.2, *[(0.13 * i, pluck(n, 2)) for i, n in enumerate((62, 66, 69, 74, 78, 81))], (0.95, 0.7 * pluck(74, 2)), (0.95, 0.7 * pluck(86, 2))), 0.65)
save("garden", garden(), 0.5)
