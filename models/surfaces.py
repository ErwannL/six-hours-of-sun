"""Walls seen from a step away: small pictures that repeat without a seam, each with its own relief.

A wall is 80 square metres. One picture for all of it is a blur to somebody who stands before it, so a wall wears a
picture of a metre or two, over and over, laid out in true metres. Only doors, windows and stones get paint of their own."""
import numpy as np

from kit import linear, picture


def srgb(px):
    px = np.clip(px, 0, 1)
    return np.where(px <= 0.0031308, px * 12.92, 1.055 * px ** (1 / 2.4) - 0.055)


def tones(*names):
    return np.array([linear(n)[:3] for n in names])


class Cloth:
    """Random patterns over a square that meets itself on every side."""

    def __init__(self, size, seed):
        self.size, self.rng = size, np.random.default_rng(seed)

    def grain(self, low, high, fall=1.0, wide=1.0, tall=1.0):
        """Noise with [low] to [high] waves to the picture; [wide] and [tall] draw it out. About -2 to 2."""
        n = self.size
        fy, fx = np.meshgrid(np.fft.fftfreq(n) * n * tall, np.fft.fftfreq(n) * n * wide, indexing="ij")
        f = np.hypot(fx, fy)
        keep = np.where(f > 0, np.maximum(f, 1e-6) ** -fall, 0) / (1 + (f / high) ** 8) / (1 + (low / np.maximum(f, 1e-6)) ** 8)
        out = np.fft.ifft2(np.fft.fft2(self.rng.normal(size=(n, n))) * keep).real
        return out / out.std()

    def bend(self, px, dx, dy):
        """[px] pushed about by so many dots."""
        n = self.size
        y, x = np.mgrid[0:n, 0:n]
        x, y = x + dx, y + dy
        i, j = np.floor(x).astype(int), np.floor(y).astype(int)
        u, v = x - i, y - j
        at = lambda a, b: px[b % n, a % n]
        return (at(i, j) * (1 - u) + at(i + 1, j) * u) * (1 - v) + (at(i, j + 1) * (1 - u) + at(i + 1, j + 1) * u) * v


def relief(high, metres):
    """The way each dot looks, from a picture of heights in metres."""
    step = metres / high.shape[1]
    dx = (np.roll(high, -1, 1) - np.roll(high, 1, 1)) / (2 * step)
    dy = (np.roll(high, -1, 0) - np.roll(high, 1, 0)) / (2 * step)
    n = np.stack([-dx, -dy, np.ones_like(high)], -1)
    return n / np.linalg.norm(n, axis=-1, keepdims=True) * 0.5 + 0.5


def soft(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def render(size=1024, metres=1.2):
    """Lime render, floated by hand: long soft strokes, sand that catches the sun, warm as bread."""
    c = Cloth(size, 11)
    px, py = c.grain(2, 6) * 26, c.grain(2, 6) * 26
    stroke = 0.6 * c.bend(c.grain(5, 42, 1.2, 0.45, 1.2), px, py) + 0.5 * c.bend(c.grain(5, 42, 1.2, 1.2, 0.5), py, px)
    sand, crumbs = c.grain(110, 330, 0.2), np.clip(c.grain(60, 200, 0.4) - 1.5, 0, 2)
    pits = np.clip(c.grain(22, 90, 0.6) - 1.7, 0, 1.5)
    high = 0.0007 * stroke + 0.00028 * sand + 0.0006 * crumbs - 0.0016 * pits
    mottle = c.grain(2, 14, 1.4)
    light, warm = tones("#F6E6C0", "#EBCD97")
    px = warm + (light - warm) * soft(0.5 * mottle + 0.3 * stroke, -1.8, 1.2)[..., None]
    return px * (1 + 0.035 * sand + 0.05 * crumbs - 0.22 * pits + 0.03 * mottle)[..., None], high, metres


def blocks(c, across, up, joint, metres):
    """Courses of [across] by [up] stones: (which stone, how far each dot is from its edge in metres)."""
    n = c.size
    y, x = (np.mgrid[0:n, 0:n] + 0.5) / n
    waver = c.grain(3, 40, 1.0) * 0.0007 / metres
    row = np.floor((y + waver) * up).astype(int) % up
    along = (x + waver + (row % 2) * 0.5 / across) * across
    col = np.floor(along).astype(int) % across
    u, v = along % 1, ((y + waver) * up) % 1
    edge = np.minimum(np.minimum(u, 1 - u) * metres / across, np.minimum(v, 1 - v) * metres / up)
    return row, row * across + col, edge - joint / 2


def ashlar(size=1024, metres=2.4):
    """The honey-grey sandstone of the New Town, dressed with a chisel, in fine joints."""
    c = Cloth(size, 23)
    row, which, edge = blocks(c, 4, 8, 0.007, metres)
    tone = tones("#D6C6A2", "#E2D5B6", "#CBBB99", "#EBDDBD", "#D9C39A", "#C9BDA3")[c.rng.integers(0, 6, 32)][which]
    tone = tone * (0.93 + 0.14 * c.rng.random(32))[which][..., None]
    # Each stone was tooled on its own bench: strokes that lean one way or the other.
    tool = np.where((c.rng.random(32) < 0.5)[which], c.bend(c.grain(60, 170, 0.3, 1.0, 0.12), c.grain(2, 5) * 3, 0), c.grain(60, 170, 0.3, 0.7, 0.3))
    bed = c.grain(3, 60, 1.1, 0.4, 1.5)
    sand = c.grain(120, 400, 0.2)
    face = soft(edge, 0, 0.002)
    lip = soft(edge, 0, 0.014)
    high = 0.007 * lip + face * (0.0006 * tool + 0.0008 * bed + 0.0002 * sand)
    px = tone * (1 + 0.045 * tool + 0.055 * bed + 0.03 * sand)[..., None] * (0.82 + 0.18 * lip)[..., None]
    mortar = tones("#B3A78D")[0] * (1 + 0.06 * sand)[..., None]
    return mortar + (px - mortar) * face[..., None], high, metres


def brick(size=1024, metres=1.2):
    """Red brick from the clay of Brunswick, with a course of cream ones to every fifteen."""
    c = Cloth(size, 37)
    count = 5 * 15
    row, which, edge = blocks(c, 5, 15, 0.010, metres)
    tone = tones("#A9492F", "#B85A3B", "#974029", "#C26A47", "#A34E36", "#8C3B2A")[c.rng.integers(0, 6, count)][which]
    cream = tones("#EBD9AE", "#E2CB99", "#F1E2BE")[c.rng.integers(0, 3, count)][which]
    tone = np.where((row == 14)[..., None], cream, tone) * (0.9 + 0.2 * c.rng.random(count))[which][..., None]
    cloud, sand = c.grain(6, 60, 1.0), c.grain(110, 400, 0.2)
    pits = np.clip(c.grain(40, 160, 0.5) - 1.6, 0, 1.5)
    face, lip = soft(edge, 0, 0.002), soft(edge, 0, 0.007)
    tip = 0.0012 * (c.rng.random(count) - 0.5)[which]
    high = 0.006 * lip + face * (0.0007 * cloud + 0.00025 * sand - 0.0013 * pits + tip)
    px = tone * (1 + 0.07 * cloud + 0.05 * sand - 0.2 * pits)[..., None]
    mortar = tones("#DCCFB4")[0] * (1 + 0.07 * sand + 0.04 * cloud)[..., None] * (0.86 + 0.14 * soft(-edge, 0, 0.004))[..., None]
    return mortar + (px - mortar) * face[..., None], high, metres


LANES = 8


def boards(size=1024, metres=1.23):
    """Eight cedar boards side by side, 15 cm wide. The grain runs up, and the picture is one wall high."""
    c = Cloth(size, 51)
    y, x = (np.mgrid[0:size, 0:size] + 0.5) / size
    lane = np.floor(x * LANES).astype(int)
    u = (x * LANES) % 1
    fine = c.bend(c.grain(14, 260, 0.75, 1.0, 26.0), c.grain(2, 5) * 1.6, 0)
    slow = c.bend(c.grain(5, 40, 1.0, 1.0, 9.0), c.grain(2, 5) * 3, 0)
    knots = np.zeros((size, size))
    for i in range(LANES * 2):
        kx, ky, r = (i % LANES + c.rng.uniform(0.25, 0.75)) / LANES, c.rng.random(), c.rng.uniform(0.004, 0.009)
        dy = (y - ky + 0.5) % 1 - 0.5
        knots = np.maximum(knots, 1 - soft(np.hypot(x - kx, dy * 1.4), r * 0.6, r * 1.5))
    dark, light, grey = tones("#7B5537", "#CDA076", "#B5A896")
    mix = soft(0.6 * fine + 0.55 * slow, -2.0, 1.7)[..., None]
    px = dark + (light - dark) * mix
    px = px * tones("#FFF4E6", "#CFB295", "#FFEBD6", "#BFA48A", "#EBD5BE", "#FFFFFF", "#C9AF98", "#E6CCAE")[lane]
    weathered = (0.45 * soft(slow + 0.4 * fine, 0.0, 2) + 0.2 * soft(y, 0.0, 1.0))[..., None]
    px = px + (grey * (0.75 + 0.35 * mix) - px) * weathered
    px = px + (tones("#5B3820")[0] - px) * (knots * 0.75)[..., None]
    side = np.minimum(u, 1 - u) * metres / LANES
    px = px * (0.35 + 0.65 * soft(side, 0.001, 0.007))[..., None]
    return px, 0.0009 * fine + 0.0006 * slow + 0.004 * soft(side, 0, 0.007) + 0.001 * knots, metres


SURFACES = {"render": render, "ashlar": ashlar, "brick": brick, "boards": boards}
# A strip of the same wall for its foot, where the light of the sky is half shut out.
FOOT = 0.3


def surface(name):
    """The pictures of one wall: (colour, colour of its foot, relief of its foot, relief, how many metres they span)."""
    px, high, metres = SURFACES[name]()
    size = px.shape[0]
    rows = round(size * FOOT / metres)
    up = np.linspace(0, 1, rows)[:, None, None]
    foot = px[:rows] * (0.62 + 0.38 * np.sqrt(up * (2 - up)))
    normal = relief(high, metres)
    ridges = normal[:rows]
    if name == "boards":
        normal = normal[::2, ::2]
    return (
        picture(name, srgb(px), (size, size), False),
        picture(name + "_foot", srgb(foot), (size, rows), False),
        picture(name + "_foot_normal", ridges, (size, rows), True),
        picture(name + "_normal", normal, (normal.shape[1], normal.shape[0]), True),
        metres,
    )
