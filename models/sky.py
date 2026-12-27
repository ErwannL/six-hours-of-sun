"""What lies around the full-size garden: clouds, a meadow, and beyond its wall another country for each place.

Run: python3 sky.py [names]. Makes meadow.glb, clouds.png, skylight.png, and a land_*.glb for each of the places in
lands.py. One unit is one metre; the plot is the 10 m square in the middle, and north is +y.
"""
import math
import os
import random
import sys
from dataclasses import dataclass

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy
import numpy as np
from mathutils import Vector
from PIL import Image

import plants
from build import OUT
from kit import clear, export, finish, join, linear, picture
from surfaces import Cloth, soft

EDGE = 5.0
# A mown path runs around the garden. The game stands a bench and a barrel on it, and a hedgehog walks there.
PATH = 1.1
# So far the ground is flat, in every place.
NEAR = 22.0
# The land ends here, and three ridges stand behind it. The game's sky begins at 90 m.
FAR = 60.0
RIDGES = (61.0, 69.0, 77.0)
# How far a ridge goes back from its foot to its crest.
DEEP = 5.0
# The sea ends where the eye of a standing player says that it does.
HORIZON = 1.55


def srgb(px):
    px = np.clip(px, 0, 1)
    return np.where(px <= 0.0031308, px * 12.92, 1.055 * px ** (1 / 2.4) - 0.055)


class Noise:
    """Soft random hills over an endless plane."""

    def __init__(self, seed):
        self.grid = np.random.default_rng(seed).random((256, 256)).astype(np.float32)

    def at(self, x, y):
        x, y = np.asarray(x, np.float64), np.asarray(y, np.float64)
        i, j = np.floor(x).astype(int), np.floor(y).astype(int)
        u, v = x - i, y - j
        u, v = u * u * u * (u * (u * 6 - 15) + 10), v * v * v * (v * (v * 6 - 15) + 10)
        g = self.grid
        a = g[j % 256, i % 256] * (1 - u) + g[j % 256, (i + 1) % 256] * u
        b = g[(j + 1) % 256, i % 256] * (1 - u) + g[(j + 1) % 256, (i + 1) % 256] * u
        return a * (1 - v) + b * v

    def rough(self, x, y, octaves=5, fall=0.5):
        total, size, sum_ = 0, 1.0, 0
        for k in range(octaves):
            total = total + size * self.at(np.asarray(x) * 2**k + 17.3 * k, np.asarray(y) * 2**k + 9.1 * k)
            sum_ += size
            size *= fall
        return total / sum_


HILLS = Noise(21)


def compass(x, y):
    """The direction of a place in degrees, clockwise from north."""
    return np.degrees(np.arctan2(x, y)) % 360


def apart(a, b):
    """How many degrees lie between two directions."""
    return np.abs((np.asarray(a) - b + 180) % 360 - 180)


# ---------------------------------------------------------------- pictures


def clouds(width=2048, height=512):
    """Seen from below: left to right all around, bottom to top from the horizon to straight up.

    White on black, because the game adds this picture to the sky: no edges to go grey.
    """
    n = Noise(5)
    a = (np.arange(width) + 0.5) / width * 2 * math.pi
    e = (np.arange(height) + 0.5) / height * math.pi / 2
    a, e = np.meshgrid(a, e)
    # A flat layer of cloud, which draws together towards the horizon like the real one.
    reach = np.cos(e) / (np.sin(e) + 0.13)
    x, y = np.sin(a) * reach * 1.25 + 80, np.cos(a) * reach * 1.25 + 80
    bend = n.rough(x * 1.1 + 31, y * 1.1, 3)
    x, y = x + bend * 0.7, y + bend * 0.5
    cover = n.rough(x * 0.55 + 3, y * 0.55 + 90, 3)
    puff = n.rough(x * 1.5, y * 1.5, 7, 0.55)
    thick = np.clip((puff * 0.62 + cover * 0.62 - 0.66) * 4.2, 0, 1)
    thick = thick * thick * (3 - 2 * thick)
    # The same cloud a little further along: where that is thinner, light comes through the edge.
    beside = np.clip((n.rough((x + 0.12) * 1.5, (y + 0.09) * 1.5, 5, 0.55) * 0.62 + cover * 0.62 - 0.66) * 4.2, 0, 1)
    light = 0.62 + 0.38 * np.clip(0.5 + (thick - beside) * 1.6, 0, 1)
    haze = np.clip(e / 0.13, 0, 1) ** 1.5
    veil = np.clip(n.rough(x * 0.35 + 7, y * 1.3 + 40, 5, 0.6) - 0.5, 0, 1) * 0.5
    px = np.clip(thick * light * 0.82 + veil * (1 - thick), 0, 1) * haze
    Image.fromarray((px[::-1] * 255).astype("uint8")).convert("RGB").save(os.path.join(OUT, "clouds.png"), optimize=True)


def skylight(width=256):
    """The light that comes from everywhere but the sun. The real grass throws green light on a wall, but the eye
    makes up for it and a headset does not: here the ground is a warm grey with only a breath of green."""
    height = width // 2
    e = (0.5 - (np.arange(height) + 0.5) / height) * math.pi
    up = np.clip(np.sin(e), -1, 1)[:, None]
    top, low, earth = (np.array(linear(c)[:3]) for c in ("#93B4DE", "#EFEDE8", "#8D8873"))
    above = low + (top - low) * np.clip(up, 0, 1) ** 0.6
    below = earth * (0.8 + 0.2 * (1 + up))
    # No hard edge where they meet: it would show as a line in every window pane.
    part = soft(np.sin(e), -0.12, 0.08)[:, None]
    px = np.repeat((below + (above - below) * part)[:, None, :], width, 1)
    Image.fromarray((srgb(px) * 255).astype("uint8")).save(os.path.join(OUT, "skylight.png"))


def mean_grass():
    return plants.grass_picture(256).mean((0, 1))


HAZE = np.array(linear("#86A3B8")[:3])


def reach(r):
    """Where the land at [r] metres lies in its picture, from the middle to the rim: near fields get more of it."""
    return (r / FAR) ** 0.7


def country(land, size=1024):
    """The land from above, from the wall of the meadow to the first ridge: fields, and water, that pale with distance."""
    n = Noise(33)
    c = (np.arange(size) + 0.5) / size * 2 - 1
    x, y = np.meshgrid(c, c)
    out = np.hypot(x, y)
    r = np.minimum(out, 1.05) ** (1 / 0.7) * FAR
    x, y = x / np.maximum(out, 1e-6) * r, y / np.maximum(out, 1e-6) * r
    wx, wy = x + 5 * n.rough(x / 18, y / 18, 3), y + 5 * n.rough(x / 18 + 40, y / 18, 3)
    tones = np.array([linear(h)[:3] for h in land.fields])
    a, b = wx / 27 + 0.3, wy / 21 + 0.4
    which = (np.floor(a).astype(int) * 7 + np.floor(b).astype(int) * 11) % len(tones)
    px = tones[which]
    # Rows of the plough in some of the fields, and a ragged dark line where two of them meet.
    rows = 1 + land.rows * np.sin(np.where(which % 2, wx, wy) * 5.2) * (which % 3 != 0) * np.clip(1.6 - r / 32, 0, 1)
    px = px * rows[..., None]
    if land.borders:
        line = np.minimum(np.minimum(a % 1, 1 - a % 1) * 27, np.minimum(b % 1, 1 - b % 1) * 21) + 0.5 * n.rough(x * 1.3, y * 1.3, 3) - 0.25
        px = px + (np.array(linear(land.borders)[:3]) - px) * (1 - soft(line, 0.1, 0.8))[..., None] * 0.75
    scrub = soft(n.rough(x * 0.55 + 9, y * 0.55, 4, 0.6), 0.52, 0.62) * land.scrub[1]
    px = px + (np.array(linear(land.scrub[0])[:3]) - px) * scrub[..., None]
    px = px * (0.80 + 0.4 * n.rough(x * 0.9, y * 0.9, 5, 0.65))[..., None]
    if land.water:
        wet = land.wet(x, y)
        px = px + (np.array(linear(land.shore)[:3]) * (0.85 + 0.3 * n.rough(x * 2, y * 2, 3))[..., None] - px) * soft(wet, -2.6, -1.4)[..., None]
        # Wind draws long pale lanes on the water, across the view.
        t, k = np.arctan2(y, x), np.log(np.maximum(r, 1))
        lanes = soft(n.rough(t * 5 + 20, k * 26, 4, 0.55), 0.45, 0.7)
        deep, pale = (np.array(linear(h)[:3]) for h in land.sea)
        px = px + (deep + (pale - deep) * (0.6 * lanes + 0.3 * np.clip((r - 30) / 30, 0, 1))[..., None] - px) * soft(wet, -0.7, -0.1)[..., None]
    far = np.clip((r - 20) / (FAR - 20), 0, 1)[..., None] ** 0.8 * land.mist
    return picture("country", srgb(px * (1 - far) + HAZE * far), (size, size), False)


def ridge_picture(land, width=1024, height=512):
    """The slopes of three ridges in a row, each further into the haze. From the foot of a slope to the highest top
    there is, each shows what grows or lies at that height, with ragged borders."""
    c = Cloth(width, 71)
    broad, woods, fine = (c.grain(*q)[:height] for q in ((3, 14, 0.9, 1, 0.5), (12, 90, 0.8, 0.6, 1), (60, 300, 0.4)))
    crags = c.grain(5, 70, 0.9, 1, 0.35)[:height]
    v = (np.arange(height) + 0.5)[:, None] / height * 3
    band, up = np.minimum(v.astype(int), 2), v % 1
    px = np.zeros((height, width, 3))
    for k, (veil, slope) in enumerate(zip(land.veils, land.slopes)):
        at = up + (0.05 * broad + 0.045 * woods) * np.clip(up * 8, 0, 1)
        base = np.broadcast_to(np.array(linear(slope[0][1])[:3]), px.shape)
        for start, colour in slope[1:]:
            base = base + (np.array(linear(colour)[:3]) - base) * soft(at, start - 0.03, start + 0.03)[..., None]
        if land.cliffs:
            base = base + (np.array(linear(land.cliffs)[:3]) - base) * (soft(crags, 0.35, 0.7) * soft(at, 0.25, 0.35))[..., None]
        base = base * (1 + 0.16 * woods + 0.10 * fine + 0.08 * broad)[..., None]
        # Mist lies in the valleys.
        haze = np.clip(veil + 0.16 * (1 - up) ** 3, 0, 1)
        px = np.where((band == k)[..., None], base * (1 - haze[..., None]) + HAZE * haze[..., None], px)
    return picture("ridges", srgb(np.clip(px, 0, 1)), (width, height), False)


# Each kind of foliage has a band of the picture. What is painted in one colour finds it in the ink.
BANDS = {"first": (0.0, 0.2), "second": (0.2, 0.4), "third": (0.4, 0.57), "bush": (0.57, 0.77), "far": (0.77, 0.90), "bark": (0.90, 0.95), "ink": (0.95, 1.0)}


def inks(land):
    """How many fields the ink has: a power of two, so that each ends with a dot."""
    return 16 if len(land.inks) <= 16 else 32


def crowns_picture(land, size=1024):
    """Leaves by the thousand, painted from the dark inside to the light outside. Each band is a kind of foliage:
    around it left to right without a seam, and from its deep shade at the bottom to the sun at its top."""
    rng = np.random.default_rng(12)
    px = np.zeros((size, size, 3))
    for name, (dark, light, warm, count, long, slim) in land.leaves.items():
        dark, light, warm = (np.array(linear(h)[:3]) for h in (dark, light, warm))
        low, high = BANDS[name]
        first, last = int(low * size), int(high * size)
        tall = last - first
        px[first:last] = dark * 0.7
        for i in range(count):
            depth = i / count
            x, y = rng.integers(0, size), rng.integers(0, tall)
            half = int(long)
            v, u = np.mgrid[-half : half + 1, -half : half + 1].astype(float)
            t = rng.uniform(0, math.pi)
            a, b = (u * math.cos(t) + v * math.sin(t)) / (long * rng.uniform(0.6, 1)), (-u * math.sin(t) + v * math.cos(t)) / (long * rng.uniform(0.85, 1.15) * slim)
            leaf = np.abs(b) < (1 - a * a) * 0.95
            tone = 0.15 + 0.75 * depth**1.5 * rng.uniform(0.55, 1.1) + 0.12 * (b > 0) - 0.1 * (np.abs(b) < 0.1)
            colour = dark + (light + (warm - light) * rng.random() ** 3 - dark) * np.clip(tone, 0, 1.1)[..., None]
            rows, columns = np.clip(y + v.astype(int), 0, tall - 1) + first, (x + u.astype(int)) % size
            old = px[rows, columns]
            px[rows, columns] = np.where(leaf[..., None], colour, old)
        up = np.linspace(0, 1, tall)[:, None, None]
        px[first:last] *= 0.7 + 0.35 * up if name == "far" else 0.34 + 0.76 * up
    # Two kinds of bark, side by side.
    first, last = (int(q * size) for q in BANDS["bark"])
    grain = Cloth(size, 6).grain(20, 300, 0.4, 1.0, 0.3)[: last - first]
    for i, tone in enumerate(land.barks):
        side = slice(i * size // 2, (i + 1) * size // 2)
        px[first:last, side] = np.array(linear(tone)[:3]) * np.clip(0.75 + 0.3 * grain[:, side], 0.3, 1.4)[..., None]
    n = inks(land)
    for i, tone in enumerate(land.inks.values()):
        px[last:, i * size // n : (i + 1) * size // n] = linear(tone)[:3]
    return picture("crowns", srgb(px), (size, size), False)


def rubble_picture(tones, lichen, width=1024, height=256):
    """A dry stone wall, four metres of it: flat stones laid by eye, with lichen."""
    c = Cloth(width, 29)
    rng = np.random.default_rng(29)
    y, x = np.mgrid[0:height, 0:width].astype(float)
    x, y = x + c.grain(4, 30)[:height] * 3, y + c.grain(4, 30)[:height] * 3
    points = np.array([((i + rng.uniform(-0.3, 0.3) + (j % 2) * 0.5) * 51.2, (j + rng.uniform(-0.25, 0.25)) * 28) for j in range(-1, 11) for i in range(20)])
    first, second, which = np.full((height, width), 1e9), np.full((height, width), 1e9), np.zeros((height, width), int)
    for k, (px_, py_) in enumerate(points):
        dx = (x - px_ + width / 2) % width - width / 2
        far = np.hypot(dx * 0.55, y - py_)
        closer = far < first
        second = np.where(closer, first, np.minimum(second, far))
        which, first = np.where(closer, k, which), np.where(closer, far, first)
    edge = second - first
    tone = np.array([linear(h)[:3] for h in tones])[rng.integers(0, 5, len(points))][which]
    grain, sand = c.grain(8, 90, 0.9)[:height], c.grain(100, 400, 0.2)[:height]
    px = tone * (1 + 0.1 * grain + 0.05 * sand)[..., None] * (0.62 + 0.38 * soft(edge, 2, 12))[..., None]
    px = px + (np.array(linear(lichen)[:3]) - px) * (0.55 * soft(c.grain(5, 40, 0.8)[:height], 0.9, 1.6))[..., None]
    px = np.where((edge < 2.2)[..., None], np.array(linear("#3B352B")[:3]), px)
    px = px * (0.7 + 0.3 * soft(np.linspace(0, 1, height), 0, 0.35))[:, None, None]
    return picture("rubble", srgb(px), (width, height), False)


def timber_picture(tones, width=1024, height=256):
    """Split wood that has stood in the rain for years. The grain runs from left to right."""
    c = Cloth(width, 31)
    grain, long, worn = c.grain(200, 400, 0.3, 0.03, 1)[:height], c.grain(30, 120, 0.6, 0.06, 1)[:height], c.grain(3, 16, 0.8)[:height]
    dark, light, moss = (np.array(linear(h)[:3]) for h in tones)
    px = dark + (light - dark) * np.clip(0.5 + 0.22 * grain + 0.25 * long, 0, 1)[..., None]
    px = px + (moss - px) * (0.5 * soft(worn, 0.6, 1.8))[..., None]
    return picture("timber", srgb(px), (width, height), False)


def earthen_picture(tones, width=1024, height=256):
    """A wall of rammed earth, four metres of it, layer on layer. Its top fifth is the clay of the tiles that cover it."""
    c = Cloth(width, 37)
    broad, grain, sand = (c.grain(*q)[:height] for q in ((3, 20, 0.9, 1, 0.5), (20, 90, 0.8), (100, 400, 0.2)))
    dark, light, clay = (np.array(linear(h)[:3]) for h in tones)
    up = (np.arange(height) + 0.5)[:, None] / height
    px = dark + (light - dark) * np.clip(0.55 + 0.22 * broad + 0.10 * grain + 0.07 * sand, 0, 1)[..., None]
    layer = np.abs((up / 0.8 * 5 + 0.03 * broad) % 1 - 0.5) > 0.46
    px = px * np.where(layer, 0.72, 1.0)[..., None] * (0.6 + 0.4 * soft(up, 0, 0.2))[..., None]
    row = np.abs(np.sin(np.arange(width) / width * 24 * math.pi))[None, :]
    px = np.where((up > 0.8)[..., None], clay * ((0.45 + 0.6 * row) * (1 + 0.12 * grain))[..., None], px)
    return picture("earthen", srgb(px), (width, height), False)


def grass():
    return picture("grass", srgb(plants.grass_picture()), (1024, 1024), False)


# ---------------------------------------------------------------- shapes


def patch(name, verts, faces, uv, image, rough, normals=None):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], faces)
    layer = mesh.uv_layers.new(name="UVMap")
    for loop in mesh.loops:
        layer.data[loop.index].uv = uv[loop.vertex_index]
    mesh.shade_smooth()
    if normals:
        mesh.normals_split_custom_set_from_vertices(normals)
    ob = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(ob)
    return finish(ob, {"colour": image, "roughness": rough})


# Where the field of the garden ends, clockwise from the north-west: (from, to). Between the first two is an opening.
SIDES = [((-14.5, 16.5), (5.0, 17.5)), ((8.6, 17.1), (16.5, 15.5)), ((16.5, 15.5), (17.5, -4)), ((17.5, -4), (15.5, -15.5)), ((15.5, -15.5), (-16.5, -14.5)), ((-16.5, -14.5), (-14.5, 16.5))]
CORNERS = [(-14.5, 16.5), (16.5, 15.5), (17.5, -4), (15.5, -15.5), (-16.5, -14.5)]


def border(t):
    """How far it is to that line in the direction [t]."""
    x, y = math.cos(t), math.sin(t)
    for (ax, ay), (bx, by) in zip(CORNERS, CORNERS[1:] + CORNERS[:1]):
        dx, dy = bx - ax, by - ay
        cross = x * dy - y * dx
        r, along = (ax * dy - ay * dx) / cross, (ax * y - ay * x) / cross
        if r > 0 and -1e-9 <= along <= 1 + 1e-9:
            return r


def bearings(sides):
    """[sides] directions, of which one runs through each corner of the field."""
    corners = sorted(math.atan2(y, x) % (2 * math.pi) for x, y in CORNERS)
    out = []
    for a, b in zip(corners, corners[1:] + [corners[0] + 2 * math.pi]):
        n = round((b - a) / (2 * math.pi) * sides)
        out += [a + (b - a) * i / n for i in range(n)]
    return out


def ringed(ways, radii, height):
    """Rings around the garden. [radii]: how far each of them is out in a given direction."""
    n = len(ways)
    v = [(math.cos(t) * r(t), math.sin(t) * r(t)) for r in radii for t in ways]
    f = [(k * n + s, (k + 1) * n + s, (k + 1) * n + (s + 1) % n, k * n + (s + 1) % n) for k in range(len(radii) - 1) for s in range(n)]
    return [(x, y, height(x, y)) for x, y in v], f


FLOOR = -0.02


def meadow(image):
    """All that is the same in every place: the field of the garden, up to its wall."""
    # The middle is left open under the plot, which has a lawn of its own.
    v, f = ringed(bearings(60), [lambda t: 4.6, lambda t: 8.0, lambda t: 11.0, border], lambda x, y: FLOOR)
    green = grass()
    near = patch("meadow", v, f, [(x / plants.SWARD, y / plants.SWARD) for x, y, _ in v], green, 0.95)
    return [near, edging(), tufts(image)] + [spread(k, r, green) for k, r in enumerate(SPREADS)]


# Half the width of the pieces of meadow that come up around the small garden while it grows: core/Mist.kt has the same.
SPREADS = (3.2, 5.3, 8.7, 14.4, 23.8)


def spread(k, r, image):
    """A piece of this meadow with a ragged rim and long grass along it, +x being away from the garden. It wears the
    picture of the meadow and nothing else, so that nobody sees where the one becomes the other, and costs one draw call."""
    lumps = Noise(40 + k)
    v, f, uv, n = [], [], [], []

    def rim(t):
        return 1 + 0.34 * (float(lumps.rough(math.cos(t) * 1.7 + 30, math.sin(t) * 1.7 + 30, 3, 0.7)) - 0.5) * 2

    def rise(q):
        """A little higher in the middle: what comes up from below shows along the rim first."""
        return 0.02 * r * (1 - q * q)

    def point(x, y, z, at, normal):
        v.append((x, y, z))
        uv.append((at[0] / plants.SWARD, at[1] / plants.SWARD))
        n.append(tuple(normal))
        return len(v) - 1

    sides = 26
    up = Vector((0, 0, 1))
    middle = point(0, 0, rise(0), (0, 0), up)
    rings = []
    for q in (0.55, 1.0):
        ways = [2 * math.pi * s / sides for s in range(sides)]
        out = [q * r * (1 + (rim(t) - 1) * q) * (1 + (random.uniform(-0.05, 0.05) if q == 1 else 0)) for t in ways]
        rings.append([point(math.cos(t) * o, math.sin(t) * o, rise(q), (math.cos(t) * o, math.sin(t) * o), up) for t, o in zip(ways, out)])
    for s in range(sides):
        t = (s + 1) % sides
        f += [(middle, rings[0][s], rings[0][t]), (rings[0][s], rings[1][s], rings[1][t]), (rings[0][s], rings[1][t], rings[0][t])]
    # Only on the side away from the garden: the other one lies under the lawn.
    for _ in range(44):
        t = random.gauss(0, 0.75)
        if abs(t) > 1.5:
            continue
        o = r * rim(t) * (1 - abs(random.gauss(0, 0.09)))
        cx, cy = math.cos(t) * o, math.sin(t) * o
        size = 0.24 + 0.045 * r
        for _ in range(5):
            x, y = cx + random.gauss(0, 0.05 * r ** 0.6), cy + random.gauss(0, 0.05 * r ** 0.6)
            tall, a, b = size * random.uniform(0.6, 1.5), random.uniform(0, math.pi), random.uniform(0, 2 * math.pi)
            w, lean = tall * 0.05, tall * random.uniform(0.1, 0.5)
            at = (random.uniform(0, 5), random.uniform(0, 5))
            light = Vector((math.cos(b) * 0.3, math.sin(b) * 0.3, 1)).normalized()
            z = rise(min(math.hypot(x, y) / r, 1)) - 0.02
            # Once for either side. Blender throws away a face that has the corners of another one.
            for side in (1, -1):
                i = point(x - math.cos(a) * w * side, y - math.sin(a) * w * side, z, at, light)
                point(x + math.cos(a) * w * side, y + math.sin(a) * w * side, z, at, light)
                point(x + math.cos(b) * lean, y + math.sin(b) * lean, z + tall, (at[0] + 0.03, at[1] + 0.03), light)
                f.append((i, i + 1, i + 2))
    return patch(f"spread_{k}", v, f, uv, image, 0.95, n)


def edging():
    """A line of bricks set in the ground between the mown lawn and the meadow."""
    rng = np.random.default_rng(3)
    tones = [linear(c)[:3] for c in ("#8C5A44", "#A06A4E", "#7A4C3C", "#B08468", "#94664F", "#6F5A4E", "#A97A5E", "#86604C")]
    px = np.zeros((64, 512, 3))
    for i, tone in enumerate(tones):
        speck = rng.normal(1, 0.10, (64, 64, 1)) * (0.9 + 0.2 * rng.random((8, 8)).repeat(8, 0).repeat(8, 1)[..., None])
        px[:, i * 64 : (i + 1) * 64] = np.array(tone) * speck
    image = picture("bricks", srgb(px), (512, 64), False)
    v, f, uv, n = [], [], [], []
    count = 46
    for side in range(4):
        turn = side * math.pi / 2
        for i in range(count):
            along = -EDGE + (i + 0.5) * (2 * EDGE + 0.12) / count
            long, wide = (2 * EDGE + 0.12) / count / 2 - 0.006, 0.055
            high, lean = random.uniform(0.022, 0.05), random.uniform(-0.05, 0.05)
            tone = random.randrange(len(tones))
            foot = [(-long, -wide), (long, -wide), (long, wide), (-long, wide)]
            slim = [(x * 0.94, y * 0.88) for x, y in foot]
            corners = [(x, y, -0.06) for x, y in foot] + [(x, y, high - 0.008) for x, y in foot] + [(x, y, high) for x, y in slim]
            quads = [(a + k, b + k, b + k + 4, a + k + 4) for k in (0, 4) for a, b in ((0, 1), (2, 3))] + [(1, 2, 6, 5), (3, 0, 4, 7), (8, 9, 10, 11)]
            for quad in quads:
                start = len(v)
                p = [Vector(corners[q]) for q in quad]
                p = [Vector((q.x * math.cos(lean) - q.y * math.sin(lean) + along, q.x * math.sin(lean) + q.y * math.cos(lean) - EDGE - wide, q.z)) for q in p]
                p = [Vector((q.x * math.cos(turn) - q.y * math.sin(turn), q.x * math.sin(turn) + q.y * math.cos(turn), q.z)) for q in p]
                up = (p[1] - p[0]).cross(p[2] - p[0]).normalized()
                v += [tuple(q) for q in p]
                n += [tuple(up)] * 4
                uv += [((tone + 0.08 + 0.84 * a) / len(tones), 0.05 + 0.9 * b) for a, b in ((0, 0), (1, 0), (1, 1), (0, 1))]
                f.append((start, start + 1, start + 2, start + 3))
    return patch("edging", v, f, uv, image, 0.9, n)


def outside(reach):
    """A random place in the meadow, nearer places more often."""
    while True:
        r = EDGE + PATH + (reach - EDGE - PATH) * random.random() ** 2.1
        x, y = random.uniform(-r, r), random.choice((-r, r))
        if random.random() < 0.5:
            x, y = y, x
        if math.hypot(x, y) < reach:
            return x, y


def tufts(image):
    """Grass nobody mows. The flowers in it belong to the land."""
    p = plants.Plant()
    patches = Noise(8)
    for _ in range(230):
        cx, cy = outside(15.5)
        lush = float(patches.rough(cx / 3 + 20, cy / 3 + 20, 3))
        kind = random.choices(("stem", "lettuce", "sad", "tomato"), (5, 1.2, 1.6 * lush, 2))[0]
        # Further away fewer blades will do, but wider ones, each a single triangle.
        near = math.hypot(cx, cy) < 9.5
        for _ in range(8 if near else 6):
            x, y = cx + random.gauss(0, 0.09), cy + random.gauss(0, 0.09)
            if max(abs(x), abs(y)) < EDGE + PATH - 0.1:
                continue
            tall = random.uniform(0.12, 0.26) + 0.24 * lush
            a, b, w = random.uniform(0, 2 * math.pi), random.uniform(0, 2 * math.pi), random.uniform(0.006, 0.012) * (1 if near else 1.6)
            lean = tall * random.uniform(0.1, 0.5)
            s = len(p.v)
            z = FLOOR
            foot, top = Vector((math.cos(a) * w, math.sin(a) * w, 0)), Vector((math.cos(b) * lean, math.sin(b) * lean, tall))
            at = Vector((x, y, z))
            mid = at + top * 0.55 + Vector((-top.x * 0.2, -top.y * 0.2, tall * 0.06))
            dim = random.uniform(-0.1, 0.1)
            if not near:
                p.v += [at - foot, at + foot, at + top]
                p.uv += [p.cell(kind, 0.4, 0.3, 0.1), p.cell(kind, 0.4, 0.7, 0.1), p.cell(kind, 0.8 + dim, 0.5, 0.9)]
                p.n += [Vector((top.x, top.y, tall * 2)).normalized()] * 3
                p.thin += [(s, s + 1, s + 2)]
                continue
            p.v += [at - foot, at + foot, mid - foot * 0.75, mid + foot * 0.75, at + top]
            p.uv += [p.cell(kind, 0.3, 0.3, 0.1), p.cell(kind, 0.3, 0.7, 0.1), p.cell(kind, 0.62 + dim, 0.3, 0.6), p.cell(kind, 0.62 + dim, 0.7, 0.6), p.cell(kind, 0.85, 0.5, 0.9)]
            p.n += [Vector((top.x, top.y, tall * 2)).normalized()] * 5
            p.thin += [(s, s + 1, s + 3, s + 2), (s + 2, s + 3, s + 4)]
    return p.done("tufts", image, 0.8)


class Crowns:
    """Foliage in the far picture: round shapes with the light of a round shape, and single leaves along their outline."""

    def __init__(self, land):
        self.land = land
        self.v, self.f, self.uv, self.n = [], [], [], []
        self.lumps = Noise(14)

    def ink(self, points, colour, normal=None):
        """A flat piece in one colour of the land. Its corners run left around, seen from its front."""
        normal = normal or (points[1] - points[0]).cross(points[2] - points[0]).normalized()
        self.f.append(tuple(self.corner(p, normal, (self.land.ink(colour) + 0.5) / inks(self.land), 0.5, "ink") for p in points))

    def corner(self, at, n, u, light, kind):
        low, high = BANDS[kind]
        self.v.append(at)
        self.n.append(n)
        self.uv.append((u, low + (high - low) * min(max(light, 0.03), 0.97)))
        return len(self.v) - 1

    def spray(self, at, out, normal, long, light, kind):
        """A twig full of leaves: one ragged triangle. It turns to the garden, for nobody ever sees it from behind."""
        look = (Vector((-at.x, -at.y, 0)).normalized() + out * 0.5 + plants.rand_dir() * 0.75).normalized()
        flat = look.cross(plants.rand_dir()).normalized()
        side = look.cross(flat) * long * random.uniform(0.26, 0.45)
        u = random.random()
        a = self.corner(at - flat * long * 0.45 - side, normal, u, light - 0.05, kind)
        b = self.corner(at - flat * long * 0.35 + side, normal, u + 0.05, light, kind)
        c = self.corner(at + flat * long * 0.6 + side * random.uniform(-0.8, 0.8), normal, u + 0.02, light + 0.06, kind)
        self.f.append((a, c, b))

    def crown(self, middle, clumps, kind, sprays, long, rows, sides):
        """[clumps]: balls of twigs grown into each other, as (place, half their size each way). Each is a dark heart
        with [sprays] about it, so that the sky shows between them along the outline."""
        low = min(c.z - r.z for c, r in clumps)
        high = max(c.z + r.z for c, r in clumps)

        def within(at, but, part):
            return any(Vector(((at.x - c.x) / r.x, (at.y - c.y) / r.y, (at.z - c.z) / r.z)).length < part for c, r in clumps if c is not but)

        def tone(at, n):
            return 0.10 + 0.50 * (at.z - low) / (high - low) + 0.22 * n.z

        def round_(at, n):
            return ((at - middle).normalized() * 0.5 + n * 0.7 + Vector((0, 0, 0.15))).normalized()

        whole = sum(r.x * r.z for _, r in clumps)
        for c, r in clumps:

            def skin(n, proud):
                bump = float(self.lumps.rough(n.x * 2.1 + c.x * 3 + 60, n.y * 2.1 + n.z * 2.7 + c.y * 3 + 60, 2)) - 0.5
                q = proud * (1 + 0.7 * bump)
                return c + Vector((n.x * r.x, n.y * r.y, n.z * r.z)) * q

            grid, shift = [], random.random()
            for i in range(rows + 1):
                e = math.pi * i / rows
                line = []
                for s in range(sides + 1):
                    a = 2 * math.pi * (s % sides + 0.5 * (i % 2)) / sides
                    n = Vector((math.sin(e) * math.cos(a), math.sin(e) * math.sin(a), math.cos(e)))
                    at = skin(n, 0.86)
                    line.append((self.corner(at, round_(at, n), shift + (s + 0.5 * (i % 2)) / sides, tone(at, n) - 0.10, kind), within(at, c, 0.8)))
                grid.append(line)
            for i in range(rows):
                for s in range(sides):
                    q = (grid[i][s], grid[i + 1][s], grid[i + 1][s + 1], grid[i][s + 1])
                    for t in ((q[0], q[1], q[2]), (q[0], q[2], q[3])):
                        if (i == 0 and t[1] is not q[1]) or (i == rows - 1 and t[2] is q[3]):
                            continue
                        if not all(hidden for _, hidden in t):
                            self.f.append(tuple(k for k, _ in t))
            home = Vector((-c.x, -c.y, 0)).normalized()
            for _ in range(round(sprays * r.x * r.z / whole)):
                d = plants.rand_dir()
                # Three of four stand on the side of the garden, or along the outline.
                if d.dot(home) < -0.25:
                    d = d - home * 2 * d.dot(home)
                at = skin(d, random.uniform(0.84, 1.06))
                if within(at, c, 0.85):
                    continue
                self.spray(at, d, round_(at, d), long * random.uniform(0.7, 1.3), tone(at, d) + random.uniform(-0.12, 0.26), kind)

    def trunk(self, foot, top, r, bark=0):
        """[bark]: which of the two kinds."""
        rings_ = []
        for t, q in ((-0.05, r * 1.6), (0.1, r), (0.55, r * 0.8), (1.0, r * 0.5)):
            ring = []
            at = foot.lerp(top, t) + Vector((r, -r, 0)) * 0.7 * math.sin(t * 5)
            for s in range(6):
                a = 2 * math.pi * s / 5
                out = Vector((math.cos(a), math.sin(a), 0))
                ring.append(self.corner(at + out * q, out, bark / 2 + 0.05 + s * 0.05, 0.1 + 0.8 * t, "bark"))
            rings_.append(ring)
        for a, b in zip(rings_, rings_[1:]):
            self.f += [(a[s], a[s + 1], b[s + 1], b[s]) for s in range(5)]

    def tree(self, x, y, size, kind, near=True):
        """[size]: half the height of the tree."""
        k = TREES[kind]
        foot = Vector((x, y, self.land.ground(x, y)))
        wide = k.wide * random.uniform(0.9, 1.15)
        lean = Vector((random.uniform(-0.08, 0.08), random.uniform(-0.08, 0.08), 0)) * size
        low, high = foot.z + size * k.stem, foot.z + size * 2
        middle = Vector((x, y, (low + high) / 2)) + lean
        half = (high - low) / 2
        fork = middle + Vector((0, 0, half * (-0.7 if k.open else 0.3)))
        self.trunk(foot, fork, size * k.trunk, k.bark)
        count = k.count if near else 4
        if k.feather:
            clumps = [(Vector((x, y, low + half * 2 * (i + 0.5) / count)) + lean * i / count, Vector((1, 1, 0)) * size * wide * math.sin(0.55 + 2.1 * i / count) + Vector((0, 0, half * 0.34))) for i in range(count)]
        else:
            clumps = [] if k.open else [(middle, Vector((wide * 0.62, wide * 0.62, half / size * 0.72)) * size)]
            for i in range(count):
                t = i * 2.4 + random.uniform(-0.5, 0.5)
                up = -0.55 + 1.35 * (i + random.uniform(0.1, 0.9)) / count
                out = math.sqrt(max(1 - up * up, 0.08)) * random.uniform(0.55, 0.75)
                r = k.deep * random.uniform(0.75, 1.2)
                at = middle + Vector((math.cos(t) * out * wide * size, math.sin(t) * out * wide * size, up * half * 0.8))
                clumps.append((at, Vector((r * wide * 1.25, r * wide * 1.25, r * k.flat)) * size))
                if k.open and i % k.limbs == 0:
                    self.trunk(fork, at, size * k.trunk * 0.42, k.bark)
        self.crown(middle, clumps, k.leaf if near else "far", k.sprays if near else 90, size * (k.twig if near else 0.24), 4, 6 if near else 5)

    def row(self, a, b, high, deep, kind, leaves):
        """A hedge from [a] to [b]: one long body, broader at its foot, clipped by somebody without a ruler."""
        a, b = Vector((*a, 0)), Vector((*b, 0))
        long = (b - a).length
        way = (b - a) / long
        out = Vector((way.y, -way.x, 0))
        profile = [(-1.0, 0.0), (-1.05, 0.35), (-0.92, 0.78), (-0.5, 1.0), (0.5, 1.0), (0.92, 0.78), (1.05, 0.35), (1.0, 0.0)]
        steps = round(long / 0.55)

        def spot(t, x, h):
            p = a + way * t * long
            bump = float(self.lumps.rough(p.x * 0.9 + 80, p.y * 0.9 + h * 1.6 + x + 80, 3)) - 0.5
            grown = 1 + 0.55 * bump
            p = p + out * x * deep * grown
            p.z = self.land.ground(p.x, p.y) - 0.05 + h * high * (1 + 0.4 * bump)
            return p, bump

        def light(h, bump):
            return 0.12 + 0.62 * h + 0.5 * bump

        lines_ = []
        for i in range(steps + 1):
            line = []
            for x, h in profile:
                p, bump = spot(i / steps, x, h)
                n = (out * x + Vector((0, 0, 0.25 + 0.9 * h * h)) + way * (float(self.lumps.rough(p.x * 2 + 9, p.y * 2 + h * 2 + 9, 1)) - 0.5) * 1.2).normalized()
                line.append(self.corner(p, n, i / steps * round(long / 5) + x * 0.1, light(h, bump), kind))
            lines_.append(line)
        for p, q in zip(lines_, lines_[1:]):
            self.f += [(p[k], p[k + 1], q[k + 1], q[k]) for k in range(len(profile) - 1)]
        for _ in range(leaves):
            t, g = random.random(), random.random() * (len(profile) - 1)
            k = int(g)
            x, h = (profile[k][i] + (profile[k + 1][i] - profile[k][i]) * (g - k) for i in (0, 1))
            p, bump = spot(t, x, h)
            n = (out * x + Vector((0, 0, 0.25 + 0.9 * h * h))).normalized()
            self.spray(p, n, n, random.uniform(0.13, 0.24), light(h, bump) + random.uniform(-0.08, 0.16), kind)

    def done(self, name, image):
        def shown(face, stroll=9.0, tall=4.0):
            """Whether anybody within [stroll] metres of the garden's middle can see this side of it."""
            a, b, c = (self.v[i] for i in face[:3])
            n = (b - a).cross(c - a)
            return stroll * math.hypot(n.x, n.y) + max(n.z, 0) * tall > n.dot(a)

        self.f = [f for f in self.f if shown(f)]
        return patch(name, [tuple(p) for p in self.v], self.f, self.uv, image, 0.9, [tuple(q) for q in self.n])


@dataclass
class Tree:
    """How a kind of tree is built. All lengths are parts of half its height."""

    wide: float  # the crown, from its middle to its side
    stem: float  # how high the crown begins
    count: int  # how many balls of twigs it has
    deep: float  # how large each of them is
    leaf: str  # the band of its foliage
    trunk: float = 0.075
    bark: int = 0
    sprays: int = 600
    twig: float = 0.125
    flat: float = 0.85
    open: bool = False  # one sees its branches, and the sky between them
    feather: bool = False  # one ball above the other
    limbs: int = 1  # every so many balls have a branch of their own


TREES = {
    "oak": Tree(0.92, 0.42, 7, 0.40, "first", sprays=700),
    "ash": Tree(0.62, 0.60, 6, 0.36, "second"),
    "stone pine": Tree(1.0, 1.32, 8, 0.36, "second", 0.06, flat=0.6, sprays=560, twig=0.10, open=True),
    "olive": Tree(0.95, 0.55, 6, 0.42, "third", 0.10, 1, 480, 0.12),
    "cypress": Tree(0.17, 0.14, 6, 0.30, "first", 0.04, sprays=420, twig=0.10, feather=True),
    "rowan": Tree(0.66, 0.62, 6, 0.36, "second", 0.05, 1, 520, 0.11),
    "scots pine": Tree(0.62, 1.05, 6, 0.34, "third", 0.055, 0, 480, 0.12, 0.6, open=True),
    "birch": Tree(0.46, 0.36, 9, 0.28, "first", 0.035, 1, 370, 0.10, 1.25, open=True, limbs=4),
    "willow": Tree(1.0, 0.30, 6, 0.45, "second", 0.06, 0, 380, 0.15),
    "gum": Tree(0.80, 0.85, 8, 0.31, "first", 0.055, 1, 620, 0.13, 0.72, open=True),
    "wattle": Tree(0.90, 0.45, 6, 0.42, "third", 0.05, 0, 420, 0.11),
    "blue gum": Tree(0.36, 0.55, 7, 0.40, "first", 0.045, 1, 480, 0.13, 1.1),
    "jungle": Tree(1.05, 1.05, 8, 0.38, "second", 0.06, 1, 560, 0.12, 0.6, open=True),
    "mango": Tree(0.95, 0.38, 7, 0.42, "first", 0.08, 0, 640),
}


def land_of(land):
    """Everything beyond the field of the garden, with the wall around it and the flowers in it."""
    v, f = ringed(bearings(96), [border] + [lambda t, r=r: r for r in (23, 25, 28, 31, 35, 39, 44, 49, 54, FAR, FAR + 4)], land.ground)

    def drawn(v):
        spread = [reach(min(math.hypot(x, y), FAR * 1.04)) / math.hypot(x, y) / 2 for x, y, _ in v]
        return [(x * k + 0.5, y * k + 0.5) for (x, y, _), k in zip(v, spread)]

    picture_ = country(land)
    parts = [patch("country", v, f, drawn(v), picture_, 1.0), ridges(land)]
    if land.water:
        # A sheet that the land dips under: the shore is where they meet.
        v, f = ringed([2 * math.pi * s / 96 for s in range(96)], [lambda t, r=r: r for r in (25, 29, 33, 38, 44, 51, 58, FAR + 4)], lambda x, y: land.level(math.hypot(x, y)))
        f = [q for q in f if any(land.wet(v[i][0], v[i][1]) > -2 for i in q)]
        parts.append(patch("water", v, f, drawn(v), picture_, 0.22, [(0, 0, 1)] * len(v)))
    out = [join(parts, "country"), wall(land)]
    crowns = Crowns(land)
    for (a, b), (kind, high) in zip(SIDES, land.sides):
        if kind == "hedge":
            crowns.row(a, b, high, 0.42, "bush", round(math.dist(a, b) * 13))
    land.grow(crowns)
    return out + [crowns.done("hedges", crowns_picture(land))]


def ridges(land):
    """Hills one behind the other, with slopes that take the light of the low sun."""
    v, f, uv, n = [], [], [], []
    again, rows = 5, 4
    for k, away in enumerate(RIDGES):
        sides = 288
        start = len(v)
        ways = np.arange(sides + 1) / sides * 360
        x, y = np.sin(np.radians(ways)), np.cos(np.radians(ways))
        crest = land.crest(k, ways)
        crest[-1] = crest[0]
        grid = []
        for j in range(rows + 1):
            t = j / rows
            # Ribs and gullies run down from the top.
            rib = HILLS.rough(x * 9 + 7 * k + 90, y * 9 + 30 + t * 0.6, 3) - 0.5
            high = crest * (t ** land.steep) * (1 + land.ribs * rib * math.sin(math.pi * t) * 2) - 1.5 * (1 - t)
            out = away + DEEP * t + land.ribs * 5 * rib * math.sin(math.pi * t)
            grid.append(np.stack([x * out, y * out, high], 1))
        grid = np.array(grid)
        grid[:, -1] = grid[:, 0]
        along = np.roll(grid[:, :-1], -1, 1) - np.roll(grid[:, :-1], 1, 1)
        up = np.gradient(grid[:, :-1], axis=0)
        normal = np.cross(up, along)
        normal /= np.linalg.norm(normal, axis=2, keepdims=True) + 1e-9
        normal *= np.where(normal[..., 2:] < 0, -1, 1)
        # Haze has the same light wherever the sun stands: the further away, the less of a slope is left.
        normal = normal * (0.75, 0.5, 0.35)[k] + np.array((0, 0, 0.45))
        normal = np.concatenate([normal, normal[:, :1]], 1)
        normal /= np.linalg.norm(normal, axis=2, keepdims=True)
        for j in range(rows + 1):
            for s in range(sides + 1):
                v.append(tuple(grid[j, s]))
                n.append(tuple(normal[j, s]))
                up_ = min(max(grid[j, s, 2] / land.top, 0), 1)
                uv.append((s / sides * again, (k + 0.03 + 0.93 * up_) / 3))
        w = sides + 1
        for j in range(rows):
            for s in range(sides):
                # What the land or the sea hides is not built.
                if max(grid[j + 1, s, 2], grid[j + 1, s + 1, 2]) > -0.3:
                    f.append((start + j * w + s, start + j * w + s + 1, start + (j + 1) * w + s + 1, start + (j + 1) * w + s))
    return patch("ridges", v, f, uv, ridge_picture(land), 1.0, n)


def wall(land):
    """What the field ends with where there is no hedge: dry stones, rammed earth, or timber."""
    v, f, uv, n = [], [], [], []

    def face(points, where, normal):
        if (points[1] - points[0]).cross(points[2] - points[0]).dot(normal) < 0:
            points, where = points[::-1], where[::-1]
        start = len(v)
        v.extend(tuple(p) for p in points)
        uv.extend(where)
        n.extend([tuple(normal)] * len(points))
        f.append(tuple(range(start, start + len(points))))

    up = Vector((0, 0, 1))

    def beam(a, b, r, s):
        """A split pole from [a] to [b]."""
        way = (b - a).normalized()
        side = (way.cross(up) if abs(way.z) < 0.9 else way.cross(Vector((1, 0, 0)))).normalized()
        over = side.cross(way)
        q, long = random.random(), (b - a).length / 4
        turn = random.uniform(0.5, 1.1)
        ring = [side * math.cos(turn + i * math.pi / 2) * r + over * math.sin(turn + i * math.pi / 2) * r * s for i in range(4)]
        for i in range(4):
            g, h = ring[i], ring[(i + 1) % 4]
            low = q + i * 0.25
            face([a + g, a + h, b + h, b + g], [(q, low), (q, low + 0.12), (q + long, low + 0.12), (q + long, low)], (g + h).normalized())
        face([b + g for g in ring], [(q, q), (q + 0.02, q), (q + 0.02, q + 0.08), (q, q + 0.08)], way)

    def fence(a, b, long, way, high):
        count = round(long / 2.3)
        posts = [a.lerp(b, i / count) + Vector((0, 0, FLOOR)) for i in range(count + 1)]
        for p in posts:
            lean = Vector((random.uniform(-0.04, 0.04), random.uniform(-0.04, 0.04), 0))
            beam(p - up * 0.1, p + up * (high + random.uniform(0.02, 0.12)) + lean, 0.075, 1)
        for p, q in zip(posts, posts[1:]):
            for level in land.rails:
                sag = [up * (high * level + random.uniform(-0.03, 0.03)) for _ in range(2)]
                over = way * random.uniform(0.05, 0.2)
                beam(p + sag[0] - over, q + sag[1] + over, 0.05, 1)

    def slabs(a, b, long, way, high):
        """The body of a wall. Gives back how high it is at each step."""
        out = Vector((way.y, -way.x, 0))
        steps = round(long / 0.9)
        rows = []
        for i in range(steps + 1):
            p = a.lerp(b, i / steps) + out * random.uniform(-0.03, 0.03)
            p.z = FLOOR
            rows.append((p, high + random.uniform(-0.05, 0.04), i / steps * long / 4))
        top = 0.79 if land.wall == "earthen" else 0.95
        for (p, h, u), (q, g, w) in zip(rows, rows[1:]):
            for s in (1, -1):
                foot, head = out * 0.3 * s, out * 0.19 * s
                quad = [p + foot - up * 0.1, q + foot - up * 0.1, q + head + up * g, p + head + up * h]
                where = [(u, 0.01), (w, 0.01), (w, top), (u, top)]
                order = (0, 1, 2, 3) if s > 0 else (1, 0, 3, 2)
                face([quad[k] for k in order], [where[k] for k in order], (out * s + up * 0.25).normalized())
                if land.wall == "earthen":
                    # Tiles on both sides of a ridge keep the rain off.
                    eave, ridge = out * 0.36 * s - up * 0.02, up * 0.17
                    quad = [p + eave + up * h, q + eave + up * g, q + ridge + up * g, p + ridge + up * h]
                    where = [(u, 0.82), (w, 0.82), (w, 0.99), (u, 0.99)]
                    face([quad[k] for k in order], [where[k] for k in order], (out * s * 0.45 + up).normalized())
        return rows

    def coping(a, long, way, rows):
        """Stones on edge along the top."""
        out = Vector((way.y, -way.x, 0))
        at = 0.0
        while at < long - 0.1:
            thick = random.uniform(0.2, 0.42)
            p = a + way * (at + thick / 2)
            k = min(int(at / long * (len(rows) - 1)), len(rows) - 2)
            z = FLOOR + rows[k][1] - 0.05
            high, deep, lean = random.uniform(0.16, 0.26), random.uniform(0.2, 0.25), random.uniform(-0.05, 0.05)
            t = thick / 2 - 0.008
            foot = [p + way * sx * t + out * sy * deep + Vector((0, 0, z - p.z)) for sx, sy in ((-1, 1), (1, 1), (1, -1), (-1, -1))]
            head = [q + Vector((0, 0, high)) + way * lean + (p - Vector((q.x, q.y, p.z))) * 0.22 for q in foot]
            u, w = random.random(), random.uniform(0.35, 0.6)
            patch_ = [(u, w), (u + thick / 4, w), (u + thick / 4, w + 0.25), (u, w + 0.25)]
            for i, j in ((0, 1), (1, 2), (2, 3), (3, 0)):
                side = (foot[i] + foot[j]) / 2 - p
                face([foot[i], foot[j], head[j], head[i]], patch_, (Vector((side.x, side.y, 0)).normalized() + Vector((0, 0, 0.4))).normalized())
            face(head, patch_, up)
            at += thick

    for (a, b), (kind, high) in zip(SIDES, land.sides):
        a, b = Vector((*a, 0)), Vector((*b, 0))
        long, way = (b - a).length, (b - a).normalized()
        if kind == "fence":
            fence(a, b, long, way, high)
        elif kind == "wall":
            rows = slabs(a, b, long, way, high)
            if land.wall == "stone":
                coping(a, long, way, rows)
    image = {"stone": lambda: rubble_picture(*land.stones), "earthen": lambda: earthen_picture(land.stones), "timber": lambda: timber_picture(land.stones)}[land.wall]()
    return patch("wall", v, f, uv, image, 0.95, n)


if __name__ == "__main__":
    from lands import LANDS

    wanted = sys.argv[1:] or ["clouds", "skylight", "meadow", *LANDS]
    if "clouds" in wanted:
        clouds()
    if "skylight" in wanted:
        skylight()
    if "meadow" in wanted:
        random.seed("meadow")
        clear()
        export(meadow(plants.foliage_picture()), os.path.join(OUT, "meadow.glb"))
    for name in LANDS:
        if name in wanted:
            random.seed(name)
            clear()
            export(land_of(LANDS[name]), os.path.join(OUT, f"land_{name}.glb"), coarse=True)
