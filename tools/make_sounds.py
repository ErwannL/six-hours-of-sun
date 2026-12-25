"""Makes every sound of the game from scratch, so there is nothing to license. Needs numpy.

python3 tools/make_sounds.py app/src/main/assets/audio

They are WAV because the documentation of the SDK names no other format, and only as fine as each
sound needs. The files are saved at the level they have in the mix: the game only fades them between silent and
full. So the table printed at the end, and the loudest moment of the whole mix, are what is heard.
Loudness is in LUFS (ITU-R BS.1770): the average for a loop, the loudest 0.4 s for an effect.
"""
import sys
import wave
from pathlib import Path

import numpy as np

RATE = 48000
random = np.random.default_rng(6)

# The score: 12 bars of 4 beats at 72 a minute are exactly 40 seconds, in D major, like the sun's notes.
BEAT = 60 / 72
BAR = 4 * BEAT
LOOP = 12 * BAR
# Six bars, played twice. D, B minor, G, D over F sharp, E minor, A with a fourth: no chord has a note
# that quarrels with the D pentatonic scale of the sun.
CHORDS = [(50, 57, 62, 64, 66), (47, 54, 62, 66, 69), (43, 50, 59, 62, 66), (42, 50, 57, 62, 69), (40, 52, 59, 62, 67), (45, 52, 57, 62, 64)]

report = []
mixes = {}


# --- Tools -------------------------------------------------------------------------------------------


def seconds(length):
    return np.arange(round(length * RATE)) / RATE


def pitch(note):
    return 440 * 2 ** ((note - 69) / 12)


def soft_ends(sound, start=0.002, end=0.03):
    a, b = int(start * RATE), int(end * RATE)
    sound[:a] *= np.linspace(0, 1, a)
    sound[-b:] *= np.linspace(1, 0, b)
    return sound


def band(sound, low, high, steep=4):
    """Keeps a band of the sound. It works on the circle, so a loop stays a loop."""
    spectrum = np.fft.rfft(sound)
    f = np.fft.rfftfreq(len(sound), 1 / RATE)
    return np.fft.irfft(spectrum / (1 + (low / np.maximum(f, 1)) ** steep) / (1 + (f / high) ** steep), len(sound))


def noise(length, low, high, steep=4):
    n = band(random.normal(size=round(length * RATE)), low, high, steep)
    return n / n.std()


def slow(length, fastest, power=1.0):
    """A slow random curve from 0 to 1 that ends where it starts."""
    count = round(length * RATE)
    t = np.arange(count) / count
    out = sum(random.normal() / k**0.5 * np.sin(2 * np.pi * (k * t + random.random())) for k in range(1, max(2, int(fastest * length)) + 1))
    return ((out - out.min()) / (out.max() - out.min())) ** power


def add(track, at, sound):
    """Puts a sound on a loop. What rings past the end is heard at the start, so there is no seam."""
    i = (round(at * RATE) + np.arange(len(sound))) % len(track)
    np.add.at(track, i, sound)


def mix(length, *parts):
    out = np.zeros(round(length * RATE))
    for at, sound in parts:
        i = int(at * RATE)
        out[i : i + len(sound)] += sound[: len(out) - i]
    return soft_ends(out)


def room(sound, wet, length=1.8, dark=4500, loop=False):
    """Air around the sound: an echo made of noise that dies away, the high part of it first."""
    t = seconds(length)
    fall = 6.9 / length
    echo = noise(length, 180, dark / 3) * np.exp(-fall * t) + 0.5 * noise(length, dark / 3, dark) * np.exp(-2.2 * fall * t)
    echo *= np.minimum(1, t / 0.02)
    echo /= np.sqrt((echo**2).sum())
    size = len(sound) if loop else len(sound) + len(echo)
    if size < len(echo):
        raise ValueError("the loop is shorter than its echo")
    far = np.fft.irfft(np.fft.rfft(sound, size) * np.fft.rfft(echo, size), size)[: len(sound)]
    return sound + wet * far


def k_weighted(sound, rate):
    """The loudness filter of BS.1770, made for any rate by moving its two parts to analogue form."""
    f = np.maximum(np.fft.rfftfreq(len(sound), 1 / rate), 1e-3)
    s = 1j * f
    f0, q, high, mid = 1681.97, 0.7072, 10 ** (3.99984 / 20), 10 ** (3.99984 / 20 * 0.4996667)
    shelf = (high * s**2 + mid * f0 / q * s + f0**2) / (s**2 + f0 / q * s + f0**2)
    f1, q1 = 38.135, 0.5003
    cut = s**2 / (s**2 + f1 / q1 * s + f1**2)
    return np.fft.irfft(np.fft.rfft(sound) * shelf * cut, len(sound))


def loudness(sound, rate, loop):
    power = k_weighted(sound, rate) ** 2
    window = int(0.4 * rate)
    if not loop:
        # A sound shorter than the window is measured with the silence around it, as the ear does.
        total = np.concatenate([[0], np.cumsum(np.concatenate([power, np.zeros(window)]))])
        power = (total[window:] - total[:-window]).max() / window
    return -0.691 + 10 * np.log10(np.mean(power))


def at_rate(sound, rate):
    """The spectrum is cut, not faded: a loop has no seam to protect, and an effect ends in silence."""
    count = round(len(sound) * rate / RATE)
    spectrum = np.fft.rfft(sound)[: count // 2 + 1]
    f = np.fft.rfftfreq(count, 1 / rate)
    spectrum = spectrum * np.clip((rate / 2 - f) / (0.08 * rate / 2), 0, 1)
    return np.fft.irfft(spectrum, count) * count / len(sound)


def limit(sound, ceiling):
    """Round shoulders: nothing changes under two thirds of the ceiling, and nothing goes above it."""
    knee = ceiling * 2 / 3
    over = np.maximum(np.abs(sound) - knee, 0) / (ceiling - knee)
    return np.where(over > 0, np.sign(sound) * (knee + (ceiling - knee) * np.tanh(over)), sound)


def save(name, sound, lufs, ceiling, rate=RATE, loop=False):
    sound = at_rate(sound - sound.mean() if loop else sound, rate)
    if not loop:
        ends = int(0.004 * rate)
        sound[-ends:] *= np.linspace(1, 0, ends)
    sound = limit(sound * 10 ** ((lufs - loudness(sound, rate, loop)) / 20), ceiling)
    with wave.open(str(Path(sys.argv[1]) / f"{name}.wav"), "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(rate)
        f.writeframes(np.round(sound * 32767).astype("<i2").tobytes())
    level = loudness(sound, rate, loop)
    peak, rms = np.abs(sound).max(), sound.std()
    line = f"{name:11} {len(sound) / rate:6.2f} s {rate:6} Hz  {level:6.1f} LUFS  peak {20 * np.log10(peak):6.1f}  rms {20 * np.log10(rms):6.1f} dBFS"
    if loop:
        # The step over the seam, next to the largest step inside: a click would stand out.
        line += f"  seam {abs(sound[0] - sound[-1]) / np.abs(np.diff(sound)).max():.2f}"
    report.append(line)
    mixes[name] = (sound, rate)


# --- Instruments -------------------------------------------------------------------------------------


def pluck(note, length=1.6, bright=1.0):
    """A thumb piano: a tine, its high overtone that dies at once, and the tap of the thumb."""
    t, f = seconds(length), pitch(note)
    tine = np.sin(2 * np.pi * f * t) * np.exp(-3.6 * t)
    body = 0.25 * np.sin(2 * np.pi * 2 * f * t) * np.exp(-7 * t)
    ring = 0.14 * bright * np.sin(2 * np.pi * 5.4 * f * t) * np.exp(-26 * t)
    tap = 0.05 * bright * noise(length, 300, 1800) * np.exp(-90 * t)
    return soft_ends(tine + body + ring + tap)


def string(note, length=2.6, bright=1.0):
    """A nylon string: the high partials are weaker and die sooner, and are a hair sharp."""
    t, f = seconds(length), pitch(note)
    out = np.zeros(len(t))
    for n in range(1, 13):
        g = f * n * np.sqrt(1 + 0.00012 * n * n)
        if g > 9000:
            break
        out += np.sin(np.pi * n * 0.21) / n ** (1.7 - 0.4 * bright) * np.sin(2 * np.pi * g * t) * np.exp(-(1.3 + 0.55 * n) * t)
    return soft_ends(out, 0.003, 0.3)


def pad(note, length, warmth, attack, release):
    """Many players on one note: each a little out of tune, the sound opening and closing like breath."""
    t, f = seconds(length + release), pitch(note)
    env = np.clip(t / attack, 0, 1) * np.clip((length + release - t) / release, 0, 1)
    env = np.sin(np.pi / 2 * env) ** 2
    out = np.zeros(len(t))
    for cents in (-7, -2.5, 3, 7.5):
        g = f * 2 ** (cents / 1200)
        turn = random.random() * 2 * np.pi
        drift = 2 * np.pi * g * t + turn + 0.5 * np.sin(2 * np.pi * (0.11 + 0.1 * random.random()) * t + turn)
        for n in range(1, 9):
            if g * n > 6000:
                break
            out += n**-warmth * env ** (1 + 0.35 * n) * np.sin(n * drift)
    return out / 4


def flute(note, length, breath=0.05):
    t, f = seconds(length + 0.25), pitch(note)
    env = np.clip(t / 0.14, 0, 1) * np.clip((length + 0.25 - t) / 0.3, 0, 1)
    env = np.sin(np.pi / 2 * env) ** 2
    shake = 0.0035 * np.clip((t - 0.35) / 0.6, 0, 1) * np.sin(2 * np.pi * 4.7 * t)
    phase = 2 * np.pi * np.cumsum(f * (1 + shake)) / RATE
    tone = np.sin(phase) + 0.22 * env * np.sin(2 * phase) + 0.07 * env * np.sin(3 * phase)
    return env * (tone + breath * noise(length + 0.25, f, 3 * f))


def bell(note, length=3.0):
    t, f = seconds(length), pitch(note)
    return soft_ends(sum(a * np.sin(2 * np.pi * r * f * t) * np.exp(-d * t) for r, a, d in ((1, 1, 1.6), (2.0, 0.35, 2.6), (3.01, 0.16, 5), (5.2, 0.05, 11))), 0.004, 0.2)


# --- The score ---------------------------------------------------------------------------------------


def bars():
    return ((bar, bar * BAR, CHORDS[bar % 6]) for bar in range(12))


def human():
    return random.uniform(-0.012, 0.012)


def dawn():
    """High and thin, more air than sound, with a few drops of light."""
    out = np.zeros(round(LOOP * RATE))
    for bar, at, chord in bars():
        for i, note in enumerate(chord[1:]):
            high = 12 if i < 2 or bar >= 6 and i == 2 else 0
            add(out, at + 0.12 * i, 0.5 * pad(note + high, BAR, 1.9, 1.5, 2.2))
        add(out, at, 0.35 * pad(chord[0] + 12, BAR, 2.4, 1.2, 1.8))
    for beat, note in ((2.5, 81), (6, 78), (11, 74), (12.5, 76), (18, 79), (21.5, 76), (26, 81), (28.5, 83), (32, 78), (34.5, 81), (37, 86), (42, 79), (45, 76)):
        add(out, beat * BEAT + human(), 0.28 * bell(note))
    return room(out, 1.0, 3.2, 5000, loop=True)


def noon():
    """A thumb piano over a nylon string, light on its feet."""
    out = np.zeros(round(LOOP * RATE))
    pattern = (0, 2, 3, 4, 2, 3, 1, 3)
    for bar, at, chord in bars():
        add(out, at, 0.5 * string(chord[0], 3.0, 0.4))
        for i, step in enumerate(pattern):
            if i == 0 or bar in (5, 11) and i > 5:
                continue
            weight = 0.34 if i % 2 == 0 else 0.24
            add(out, at + i * BEAT / 2 + human(), weight * random.uniform(0.85, 1.1) * string(chord[step] + (12 if chord[step] < 52 else 0)))
        for note in chord[2:]:
            add(out, at, 0.05 * pad(note, BAR, 2.4, 0.9, 1.2))
    tune = [
        (0, 78), (1.5, 81), (2, 78), (3, 76), (4, 74), (5.5, 76), (6, 78), (8, 74), (9, 71), (10.5, 74), (12, 69), (13.5, 74), (14, 76), (15, 78), (16, 79), (17.5, 78), (18, 76), (20, 76), (21, 74), (22.5, 69),
        (24, 81), (25.5, 83), (26, 81), (27, 78), (28, 78), (29.5, 76), (30, 74), (32, 71), (33, 74), (34, 78), (36, 81), (37.5, 78), (38, 76), (39, 74), (40, 71), (41.5, 74), (42, 76), (44, 74), (45.5, 71), (46, 69),
    ]
    for beat, note in tune:
        add(out, beat * BEAT + human(), 0.5 * random.uniform(0.8, 1.05) * pluck(note, 2.0, 0.8))
        if beat % 8 == 0:
            add(out, beat * BEAT + human(), 0.22 * pluck(note - 12, 2.0, 0.5))
    return room(out, 0.45, 1.6, 5000, loop=True)


def dusk():
    """Low and warm, with an old electric piano that has nowhere to go."""
    out = np.zeros(round(LOOP * RATE))
    for bar, at, chord in bars():
        for i, note in enumerate(chord):
            low = -12 if i > 3 and bar < 6 else 0
            add(out, at + 0.05 * i, (0.34 if i == 0 else 0.42) * pad(note + low, BAR, 1.75 if bar % 2 else 2.0, 1.1, 2.0))
    shake = 1 + 0.16 * np.sin(2 * np.pi * np.arange(len(out)) / len(out) * round(3.1 * LOOP))
    keys = np.zeros(len(out))
    for beat, note in ((1, 69), (2, 66), (3.5, 64), (5, 66), (6, 62), (9, 66), (10.5, 62), (11, 59), (14, 64), (15, 62), (17, 67), (18.5, 64), (21, 64), (22, 62), (23, 57), (26, 74), (27, 69), (28.5, 66), (31, 69), (33, 71), (34.5, 66), (38, 69), (39.5, 64), (41, 62), (42.5, 67), (45, 64), (46, 57)):
        t = seconds(3)
        f = pitch(note)
        tone = np.sin(2 * np.pi * f * t + 0.9 * np.exp(-5 * t) * np.sin(2 * np.pi * f * t)) * np.exp(-1.5 * t)
        add(keys, beat * BEAT + human(), 0.42 * soft_ends(tone, 0.006, 0.3))
    return room(out + keys * shake, 0.8, 2.8, 3200, loop=True)


def company():
    """The first bed is happy: somebody whistles along."""
    out = np.zeros(round(LOOP * RATE))
    for beat, length, note in (
        (1, 2, 69), (3, 1, 71), (4, 3, 74), (9, 1.5, 74), (10.5, 0.5, 71), (11, 1, 69), (12, 3, 66), (17, 1, 67), (18, 1, 71), (19, 1, 74), (20, 2.5, 76), (22.5, 1, 74),
        (25, 1, 74), (26, 1, 76), (27, 1, 78), (28, 2.5, 74), (31, 1, 71), (32, 3, 71), (36, 1.5, 69), (37.5, 0.5, 71), (38, 2, 74), (41, 1.5, 71), (42.5, 1.5, 67), (44, 3, 69),
    ):
        add(out, beat * BEAT + human(), flute(note, length * BEAT * 0.96))
    return room(out, 0.7, 2.2, 4500, loop=True)


def full():
    """Every bed is happy: a heartbeat below and small bells above. Half a loop, which fits twice."""
    out = np.zeros(round(LOOP / 2 * RATE))
    for bar in range(6):
        at, chord = bar * BAR, CHORDS[bar]
        root = chord[0] if chord[0] >= 43 else chord[0] + 12
        for beat, weight in ((0, 1), (1.5, 0.55), (2, 0.8)):
            t = seconds(0.9)
            add(out, at + beat * BEAT, weight * soft_ends((np.sin(2 * np.pi * pitch(root) * t) + 0.35 * np.sin(4 * np.pi * pitch(root) * t)) * np.exp(-4 * t), 0.012, 0.1))
        for i in range(8):
            note = chord[2 + (i * 2 + bar) % 3] + 24
            add(out, at + i * BEAT / 2 + human(), (0.17 if i % 2 else 0.1) * bell(note, 1.8))
        for i in range(16):
            t = seconds(0.07)
            add(out, at + i * BEAT / 4 + human() / 2, (0.05 if i % 4 == 2 else 0.022) * soft_ends(noise(0.07, 4500, 9500) * np.exp(-55 * t), 0.006, 0.01))
    return room(out, 0.6, 2.0, 6000, loop=True)


# --- The garden --------------------------------------------------------------------------------------


def grains(length, count, low, high, when, longest=0.03):
    """Many tiny brushes: leaves against leaves, grit under a pot. [when] gives the time of each."""
    out = np.zeros(round(length * RATE))
    for _ in range(count):
        size = random.uniform(0.004, longest)
        x = seconds(size) / size
        middle = np.exp(random.uniform(np.log(low), np.log(high)))
        add(out, when() % length, random.uniform(0.15, 1) ** 2 * noise(size, middle * 0.7, middle * 1.5, 2) * np.sin(np.pi * x**0.6) ** 2)
    return out


def wind():
    length = 12
    gust = slow(length, 0.4, 1.4)
    air = noise(length, 140, 700, 2) * (0.25 + 0.75 * gust)
    leaves = noise(length, 1500, 6000, 2) * (0.1 + gust**2) * (0.6 + 0.4 * slow(length, 9))
    # A gust has more leaves moving in it.
    peak = np.cumsum(gust**2) / (gust**2).sum()
    touch = grains(length, 900, 1800, 7000, lambda: np.searchsorted(peak, random.random()) / RATE)
    return 0.5 * air + 0.45 * leaves + 0.5 * touch / touch.std() * (0.1 + gust)


def whistle(points, length, shake=0.0, speed=0, rich=0.12):
    """One note of a bird: the pitch glides through [points], in Hz."""
    t = seconds(length)
    x = t / length
    f = np.exp(np.interp(x, np.linspace(0, 1, len(points)), np.log(points))) * (1 + shake * np.sin(2 * np.pi * speed * t))
    phase = 2 * np.pi * np.cumsum(f) / RATE
    env = np.sin(np.pi * np.clip(x * 1.02, 0, 1) ** 0.75) ** 1.2
    return env * (np.sin(phase) + rich * np.sin(2 * phase))


def birds():
    length = 16
    near, far = np.zeros(length * RATE), np.zeros(length * RATE)
    # A blackbird on the ridge: slow round notes, then a hurried scribble.
    for at, notes in (
        (0.6, ((1900, 2150, 0.24), (2500, 2300, 0.2), (1750, 1700, 0.3), (2300, 2850, 0.22))),
        (6.1, ((2200, 2050, 0.28), (1800, 2250, 0.26), (2700, 2600, 0.18), (2100, 1650, 0.34))),
        (11.4, ((1700, 1800, 0.3), (2400, 2700, 0.2), (2150, 1900, 0.32))),
    ):
        for a, b, size in notes:
            add(near, at, 0.8 * whistle((a, (a + b) / 2 * 1.04, b), size, 0.012, 23))
            at += size + random.uniform(0.03, 0.09)
        for _ in range(6):
            a = random.uniform(3200, 5200)
            add(near, at, 0.22 * whistle((a, a * random.uniform(0.75, 1.3), a), 0.05, 0.03, 60))
            at += random.uniform(0.05, 0.08)
    # A great tit, which knows two notes.
    for at in (3.3, 9.6):
        for i in range(4):
            add(far, at + 0.36 * i, 0.7 * whistle((4300, 4350, 4250), 0.11))
            add(far, at + 0.36 * i + 0.15, 0.6 * whistle((3250, 3300, 3200), 0.15))
    # A robin, high and thin, falling like water.
    for at in (4.9, 13.9):
        for i in range(14):
            a = 6400 * np.exp(-0.05 * i) * random.uniform(0.85, 1.12)
            add(far, at + 0.075 * i, 0.32 * whistle((a, a * random.uniform(0.8, 1.2)), 0.06, 0.02, 45))
    # Sparrows in the hedge.
    for at in (2.4, 2.75, 5.6, 8.6, 8.85, 9.2, 10.9, 13.2, 15.2):
        add(far, at, 0.35 * whistle((3500, 4700, 3300), 0.09, 0.06, 95, 0.4))
    return room(near, 0.5, 1.6, 6500, loop=True) + room(0.7 * far, 0.9, 2.2, 6500, loop=True)


def bees():
    length = 8
    t = seconds(length)
    out = np.zeros(len(t))
    for wings, visits in ((205, 2), (228, 3), (251, 1), (172, 1)):
        # Whole turns only, so that the wings beat through the seam.
        pass_by = np.clip(np.sin(2 * np.pi * (visits * t / length + random.random())), 0, 1) ** 1.6
        sway = 5 * np.cos(2 * np.pi * (visits * t / length + random.random())) + 2.2 * np.sin(2 * np.pi * (round(1.7 * length) * t / length + random.random()))
        phase = 2 * np.pi * (wings * t + np.cumsum(sway - sway.mean()) / RATE)
        buzz = sum(n**-1.1 * np.sin(n * phase + n * n) for n in range(1, 13))
        out += pass_by * buzz * (0.8 + 0.2 * slow(length, 14))
    return band(out, 180, 2200, 2) + 0.04 * noise(length, 600, 2500)


def cicadas():
    length = 8
    t = seconds(length)
    out = np.zeros(len(t))
    # Each one scrapes in its own time. The sound is a narrow hiss chopped by the clicks of the drum skin.
    for middle, bursts, clicks, level in ((4700, 37, 190, 1), (5400, 43, 215, 0.6), (4200, 33, 172, 0.45)):
        x = (bursts * t / length + random.random()) % 1
        burst = np.clip(x / 0.12, 0, 1) * np.clip((0.78 - x) / 0.2, 0, 1)
        skin = (0.5 + 0.5 * np.sin(2 * np.pi * clicks * t)) ** 3
        out += level * (0.18 + burst) * (0.35 + skin) * noise(length, middle * 0.88, middle * 1.14, 8) * (0.7 + 0.3 * slow(length, 0.6))
    return room(out, 0.4, 0.9, 7000, loop=True)


def crickets():
    length = 8
    near = np.zeros(length * RATE)
    for tone, chirps, level in ((4550, 19, 1), (4820, 23, 0.45), (4330, 17, 0.3)):
        start = random.random()
        for i in range(chirps):
            if random.random() < 0.08:
                continue
            for k in range(3 if i % 4 else 4):
                at = (i + start) * length / chirps + 0.031 * k
                add(near, at, level * (0.6 + 0.2 * k) * whistle((tone * 1.01, tone, tone * 0.985), 0.021, rich=0.05))
    # A tree cricket behind them: one soft steady note.
    t = seconds(length)
    trill = np.sin(2 * np.pi * 2650 * t) * (0.5 + 0.5 * np.sin(2 * np.pi * 42 * t)) ** 1.5 * (0.3 + 0.7 * slow(length, 0.5))
    return room(near + 0.16 * trill, 0.5, 1.4, 6000, loop=True)


# --- What the hand does ------------------------------------------------------------------------------


def struck(length, f, modes):
    t = seconds(length)
    return sum(a * np.sin(2 * np.pi * f * r * t + random.random()) * np.exp(-d * t) for r, a, d in modes)


def wood(f, length=0.3):
    return soft_ends(struck(length, f, ((1, 1, 34), (2.76, 0.5, 55), (4.9, 0.22, 90), (1.6, 0.3, 45))) + 0.5 * noise(length, 300, 3200) * np.exp(-140 * seconds(length)), 0.001)


def thump(length=0.3, f=95):
    """Something heavy on soft ground."""
    t = seconds(length)
    return soft_ends(np.sin(2 * np.pi * (f * t + 1.1 * (1 - np.exp(-28 * t)))) * np.exp(-19 * t) + 0.35 * noise(length, 90, 500) * np.exp(-32 * t), 0.002)


def grass(length, count, fall):
    return 0.5 * grains(length, count, 1500, 7000, lambda: random.exponential(fall), 0.02)


def clay(f, length=0.35):
    """A flowerpot: hollow and short, with a dry edge."""
    return soft_ends(struck(length, f, ((1, 1, 24), (1.52, 0.55, 30), (2.31, 0.5, 38), (3.4, 0.28, 60), (5.1, 0.12, 90))) + 0.35 * noise(length, 900, 5000) * np.exp(-160 * seconds(length)), 0.0008)


def rustle(length, count, rise=0.3):
    return grains(length, count, 1700, 8500, lambda: length * 0.92 * random.beta(1.6, 1.6 / rise), 0.028)


def creak(length, start, end):
    """Dry wood that sticks and slips."""
    t = seconds(length)
    turns = np.cumsum(np.interp(t / length, [0, 1], [start, end]) * (1 + 0.1 * slow(length, 20))) / RATE
    slips = np.exp(-9 * (turns % 1)) * np.sin(np.pi * t / length) ** 0.8
    return band(slips * noise(length, 300, 3000), 350, 2600, 2)


def turntable():
    t = seconds(0.75)
    roll = noise(0.75, 90, 650) * np.sin(np.pi * t / 0.75) ** 1.2 * (1 + 0.45 * np.sin(2 * np.pi * 17 * t))
    return mix(1.0, (0, 0.28 * roll), (0.08, 0.12 * creak(0.5, 45, 70)), (0.7, 0.75 * wood(230)), (0.705, 0.5 * thump(0.25, 120)))


def page():
    """A leaf of thick paper: it lifts, sweeps through the air and lies down."""
    length = 0.62
    t = seconds(length)
    out = np.zeros(len(t))
    for i in range(7):
        middle, at = 900 * 1.36**i, 0.08 + 0.045 * i
        out += noise(length, middle * 0.75, middle * 1.35, 2) * np.exp(-(((t - at) / 0.06) ** 2)) * (0.5 + 0.08 * i)
    crackle = grains(length, 90, 1800, 9000, lambda: random.uniform(0.02, 0.4), 0.006)
    down = noise(length, 250, 2600, 2) * np.where(t > 0.43, np.exp(-45 * np.maximum(t - 0.43, 0)), 0) * np.clip((t - 0.43) / 0.004, 0, 1)
    return soft_ends(out * (0.7 + 0.3 * slow(length, 40)) + 0.7 * crackle + 1.1 * down, 0.01, 0.05)


def hour():
    """The hand of a brass clock: a tick with a D in it, the note the score rests on."""
    ring = struck(0.5, pitch(98), ((1, 1, 13), (2.756, 0.3, 26), (0.5, 0.25, 20)))
    return soft_ends(ring + 1.2 * noise(0.5, 2500, 8000) * np.exp(-700 * seconds(0.5)), 0.0006, 0.05)


def solved():
    """Up the chord, then the whole garden on one long D."""
    parts = [(0.11 * i, (0.55 + 0.05 * i) * pluck(n, 2.4)) for i, n in enumerate((62, 66, 69, 74, 76, 78, 81))]
    parts += [(0.11 * i, 0.3 * string(n - 12, 3)) for i, n in enumerate((62, 66, 69, 74, 76, 78, 81))]
    parts += [(0.8, 0.6 * pluck(86, 2.4)), (0.8, 0.4 * bell(86, 3)), (0.8, 0.5 * string(50, 3.4)), (1.22, 0.24 * bell(90, 2.6)), (1.63, 0.18 * bell(93, 2.4))]
    parts += [(0.45, 0.2 * pad(n, 1.9, 1.9, 0.6, 2.0)) for n in (50, 57, 62, 66, 69, 76)]
    return room(mix(4.6, *parts), 0.6, 2.2, 5500)


def cool():
    """A shadow reaches somebody: a breath of air that opens bright and goes away dark, with a few leaves in it."""
    length = 2.3
    t = seconds(length)
    swell = np.sin(np.pi * (t / length) ** 0.6) ** 2
    darker = np.clip(t / 1.4, 0, 1)
    air = noise(length, 350, 1500, 2) * (1 - darker) + 1.2 * noise(length, 160, 650, 2) * darker
    leaves = grains(length, 60, 1600, 5000, lambda: 0.2 + 1.4 * random.beta(2, 3), 0.025)
    return soft_ends(swell * (air + 0.5 * leaves), 0.02, 0.2)


def warm():
    """The light is back: one long D with its fifth and third, that opens as slowly as the skin gets warm."""
    parts = [(at, level * pad(note, 0.7, 2.1, 0.4, 1.2)) for at, level, note in ((0, 0.7, 50), (0, 1, 62), (0.06, 0.45, 69), (0.12, 0.3, 66))]
    return room(mix(2.4, *parts, (0.1, 0.1 * bell(74, 1.8))), 0.35, 1.2, 3200)


# --- Everything, at the level it has in the mix ------------------------------------------------------

for name, score, lufs, rate in (("dawn", dawn, -30, 16000), ("noon", noon, -29, 24000), ("dusk", dusk, -30, 16000), ("company", company, -34, 24000), ("full", full, -34, 24000)):
    save(name, score(), lufs, 0.25, rate, loop=True)
for name, life, lufs, rate in (("wind", wind, -42, 24000), ("birds", birds, -37, 24000), ("bees", bees, -41, 16000), ("cicadas", cicadas, -41, 24000), ("crickets", crickets, -40, 24000)):
    save(name, life(), lufs, 0.15, rate, loop=True)

# The sun climbs a pentatonic scale to noon and comes down again.
for step, note in enumerate((62, 64, 66, 69, 71, 74, 76, 78)):
    save(f"sun{step}", room(np.concatenate([pluck(note, 1.5), np.zeros(RATE // 5)]), 0.25, 1.0), -24, 0.35, 24000)
save("hour", hour(), -33, 0.2)

# Two of each, so that the same gesture never sounds quite the same twice.
for i in range(2):
    k = 1 + 0.07 * i
    save(f"pick_wood{i}", mix(0.35, (0, 0.8 * wood(410 * k)), (0.01, grass(0.3, 40, 0.06))), -29, 0.4)
    save(f"put_wood{i}", mix(0.45, (0, thump(0.35, 92 * k)), (0.004, 0.7 * wood(265 * k)), (0.045, 0.3 * wood(330 / k)), (0, grass(0.4, 80, 0.06))), -25, 0.36)
    save(f"pick_clay{i}", mix(0.4, (0, 0.4 * grains(0.15, 40, 1200, 5000, lambda: random.uniform(0, 0.12), 0.01)), (0.07, 0.8 * clay(690 * k))), -29, 0.4)
    save(f"put_clay{i}", mix(0.5, (0, 0.9 * thump(0.35, 105 * k)), (0.006, 0.8 * clay(540 * k)), (0.07, 0.35 * clay(610 / k)), (0.02, 0.4 * grains(0.3, 60, 900, 4500, lambda: random.exponential(0.06), 0.012))), -25, 0.36)
    save(f"pick_leaves{i}", rustle(0.5, 190), -31, 0.4)
    save(f"put_leaves{i}", mix(0.75, (0, thump(0.35, 88 * k)), (0.0, 0.5 * wood(190 * k)), (0.0, 0.8 * rustle(0.75, 260, 0.45))), -26, 0.36)
save("turn", mix(0.5, (0, 0.5 * creak(0.26, 60, 95)), (0.03, grass(0.4, 60, 0.1)), (0.2, 0.7 * wood(350)), (0.2, 0.6 * thump(0.25, 110))), -27, 0.4)
save("table", turntable(), -27, 0.4)
save("page", page(), -30, 0.35)

save("happy", room(mix(2.0, (0, pluck(74)), (0.1, pluck(78)), (0.2, 0.8 * pluck(81)), (0.2, 0.15 * bell(86, 1.7))), 0.4, 1.4), -23, 0.4, 24000)
save("unhappy", room(mix(1.6, (0, 0.9 * pluck(62, bright=0.4)), (0.14, 0.8 * pluck(59, bright=0.4))), 0.3, 1.2), -27, 0.35, 24000)
save("solved", solved(), -20, 0.36, 24000)
# Felt more than heard: under everything the hand does. The last ones, so that no other sound draws new numbers.
save("cool", cool(), -33, 0.2, 16000)
save("warm", warm(), -32, 0.2, 16000)

print("\n".join(report))


def together(names, start=LOOP / 2):
    """The loudest sample of these files at once: loops go round, effects all begin in the same instant."""
    out = np.zeros(round(LOOP * RATE))
    for name in names:
        sound, rate = mixes[name]
        sound = np.interp(np.arange(round(len(sound) * RATE / rate)) * rate / RATE, np.arange(len(sound)), sound)
        if name in LOOPS:
            out += np.tile(sound, -(-len(out) // len(sound)))[: len(out)]
        else:
            add(out, start, sound)
    return np.abs(out).max(), loudness(out, RATE, True)


LOOPS = ["dawn", "noon", "dusk", "company", "full", "wind", "birds", "bees", "cicadas", "crickets"]
for label, names in (
    ("sunrise", ["dawn", "wind", "birds"]),
    ("noon in June", ["noon", "company", "full", "wind", "birds", "bees", "cicadas"]),
    ("sunset", ["dusk", "company", "full", "wind", "birds", "crickets"]),
    ("noon, solved", ["noon", "company", "full", "wind", "birds", "bees", "cicadas", "solved", "sun7", "hour", "put_wood0"]),
    ("shade at noon", ["noon", "company", "wind", "cool"]),
    ("light at noon", ["noon", "company", "wind", "birds", "bees", "warm"]),
    ("everything", LOOPS + ["cool", "warm", "solved", "happy", "sun7", "hour", "put_clay0", "put_wood0", "table", "page"]),
):
    peak, level = together(names)
    print(f"{label:14} peak {20 * np.log10(peak):6.1f} dBFS  {level:6.1f} LUFS")
size = sum(f.stat().st_size for f in Path(sys.argv[1]).glob("*.wav"))
print(f"{size / 1e6:.2f} MB")
