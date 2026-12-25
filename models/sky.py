"""What lies around the full-size garden: clouds, a meadow, hedges and hills. Run: python3 sky.py [names].

Makes meadow.glb, clouds.png and skylight.png. One unit is one metre; the plot is the 10 m square in the middle.
"""
import math
import os
import random
import sys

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
NEAR = 21.0
# The land ends here, and three ridges stand behind it. The game's sky begins at 90 m.
FAR = 60.0
# (distance, height) of each ridge: no higher than the first minutes of the sun.
RIDGES = ((61.0, 3.3), (71.0, 4.7), (82.0, 6.1))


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


def ground(x, y):
    """Flat around the garden, then rolling."""
    r = math.hypot(x, y)
    rise = min(max((r - 15) / (FAR - 15), 0), 1)
    rise = rise * rise * (3 - 2 * rise)
    return -0.02 + rise * (-0.3 + 3.4 * float(HILLS.rough(x / 26 + 50, y / 26 + 50, 3)) ** 1.5) - 0.02 * rise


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


def country(size=1024):
    """The land from above, from the meadow to the first ridge: fields that pale and turn blue with distance."""
    n = Noise(33)
    c = (np.arange(size) + 0.5) / size * 2 - 1
    x, y = np.meshgrid(c, c)
    out = np.hypot(x, y)
    r = np.minimum(out, 1.05) ** (1 / 0.7) * FAR
    x, y = x / np.maximum(out, 1e-6) * r, y / np.maximum(out, 1e-6) * r
    wx, wy = x + 5 * n.rough(x / 18, y / 18, 3), y + 5 * n.rough(x / 18 + 40, y / 18, 3)
    grass = mean_grass()
    tones = np.array([grass, *[linear(h)[:3] for h in ("#6A8540", "#597A38", "#9C9058", "#64833E", "#7F8C4C")]])
    a, b = wx / 27 + 0.3, wy / 21 + 0.4
    which = (np.floor(a).astype(int) * 7 + np.floor(b).astype(int) * 11) % len(tones)
    px = tones[which]
    # Rows of the plough in some of the fields, and a ragged dark line where two of them meet.
    rows = 1 + 0.07 * np.sin(np.where(which % 2, wx, wy) * 5.2) * (which % 3 != 0) * np.clip(1.6 - r / 32, 0, 1)
    px = px * rows[..., None]
    line = np.minimum(np.minimum(a % 1, 1 - a % 1) * 27, np.minimum(b % 1, 1 - b % 1) * 21) + 0.5 * n.rough(x * 1.3, y * 1.3, 3) - 0.25
    px = px + (np.array(linear("#42592F")[:3]) - px) * (1 - soft(line, 0.1, 0.8))[..., None] * 0.75
    part = np.clip((r - NEAR - 1) / 7, 0, 1)[..., None]
    px = grass * (1 - part) + px * part
    px = px * (0.80 + 0.4 * n.rough(x * 0.9, y * 0.9, 5, 0.65))[..., None]
    far = np.clip((r - 20) / (FAR - 20), 0, 1)[..., None] ** 0.8 * 0.35
    return picture("country", srgb(px * (1 - far) + HAZE * far), (size, size), False)


def ridge_picture(width=1024, height=512):
    """Three hills in a row, each further into the haze: woods and fields that are hardly more than a colour."""
    c = Cloth(width, 71)
    broad, woods, fine = (c.grain(*q)[:height] for q in ((2, 9, 1.0, 1, 0.4), (5, 60, 0.8, 1, 0.5), (60, 300, 0.4)))
    v = (np.arange(height) + 0.5)[:, None] / height * 3
    band, up = np.minimum(v.astype(int), 2), v % 1
    px = np.zeros((height, width, 3))
    for k, veil in enumerate((0.45, 0.64, 0.80)):
        field, crop, wood = (np.array(linear(h)[:3]) for h in ("#66843F", "#948C56", "#304C2C"))
        base = field + (crop - field) * soft(broad, 0.3, 0.9)[..., None]
        base = base + (wood * (1 + 0.25 * fine)[..., None] - base) * soft(woods + 1.6 * up - 1.0, 0, 0.35)[..., None]
        # Mist lies in the valleys.
        haze = veil + 0.2 * (1 - up)
        px = np.where((band == k)[..., None], base * (1 - haze[..., None]) + HAZE * haze[..., None], px)
    return picture("ridges", srgb(px), (width, height), False)


BANDS = {"oak": (0.0, 0.2), "ash": (0.2, 0.4), "poplar": (0.4, 0.57), "bush": (0.57, 0.80), "far": (0.80, 0.95), "bark": (0.95, 1.0)}


def crowns_picture(size=1024):
    """Leaves by the thousand, painted from the dark inside to the light outside. Each band is a kind of foliage:
    around it left to right without a seam, and from its deep shade at the bottom to the sun at its top."""
    rng = np.random.default_rng(12)
    px = np.zeros((size, size, 3))
    for (dark, light, warm), (low, high), count, long in (
        (("#24391A", "#64853A", "#93A04B"), BANDS["oak"], 6500, 13), (("#33491F", "#86A049", "#B3B45E"), BANDS["ash"], 7500, 10),
        (("#22392A", "#58804A", "#7F9A5A"), BANDS["poplar"], 6500, 9), (("#21391C", "#5E833C", "#8C9F4E"), BANDS["bush"], 8000, 11),
        (("#46614A", "#74906A", "#8A9F74"), BANDS["far"], 3500, 7),
    ):
        dark, light, warm = (np.array(linear(h)[:3]) for h in (dark, light, warm))
        first, last = int(low * size), int(high * size)
        tall = last - first
        px[first:last] = dark * 0.7
        for i in range(count):
            depth = i / count
            x, y = rng.integers(0, size), rng.integers(0, tall)
            half = int(long)
            v, u = np.mgrid[-half : half + 1, -half : half + 1].astype(float)
            t = rng.uniform(0, math.pi)
            a, b = (u * math.cos(t) + v * math.sin(t)) / (long * rng.uniform(0.6, 1)), (-u * math.sin(t) + v * math.cos(t)) / (long * rng.uniform(0.3, 0.42))
            leaf = np.abs(b) < (1 - a * a) * 0.95
            tone = 0.15 + 0.75 * depth**1.5 * rng.uniform(0.55, 1.1) + 0.12 * (b > 0) - 0.1 * (np.abs(b) < 0.1)
            colour = dark + (light + (warm - light) * rng.random() ** 3 - dark) * np.clip(tone, 0, 1.1)[..., None]
            rows, columns = np.clip(y + v.astype(int), 0, tall - 1) + first, (x + u.astype(int)) % size
            old = px[rows, columns]
            px[rows, columns] = np.where(leaf[..., None], colour, old)
        up = np.linspace(0, 1, tall)[:, None, None]
        shade = 0.34 + 0.76 * up if low < 0.8 else 0.7 + 0.35 * up
        px[first:last] *= shade
    first = int(BANDS["bark"][0] * size)
    grain = Cloth(size, 6).grain(20, 300, 0.4, 1.0, 0.3)[: size - first]
    px[first:] = np.array(linear("#6B5B48")[:3]) * np.clip(0.75 + 0.3 * grain, 0.3, 1.4)[..., None]
    return picture("crowns", srgb(px), (size, size), False)


def rubble_picture(width=1024, height=256):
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
    tone = np.array([linear(h)[:3] for h in ("#B9AE97", "#A79C86", "#C9BFA6", "#988F7E", "#B5A78A")])[rng.integers(0, 5, len(points))][which]
    grain, sand = c.grain(8, 90, 0.9)[:height], c.grain(100, 400, 0.2)[:height]
    px = tone * (1 + 0.1 * grain + 0.05 * sand)[..., None] * (0.62 + 0.38 * soft(edge, 2, 12))[..., None]
    px = px + (np.array(linear("#A9AE72")[:3]) - px) * (0.55 * soft(c.grain(5, 40, 0.8)[:height], 0.9, 1.6))[..., None]
    px = np.where((edge < 2.2)[..., None], np.array(linear("#3B352B")[:3]), px)
    px = px * (0.7 + 0.3 * soft(np.linspace(0, 1, height), 0, 0.35))[:, None, None]
    return picture("rubble", srgb(px), (width, height), False)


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


def rings(radii, sides):
    v = [(math.cos(2 * math.pi * s / sides) * r, math.sin(2 * math.pi * s / sides) * r) for r in radii for s in range(sides)]
    f = []
    for k in range(len(radii) - 1):
        for s in range(sides):
            t = (s + 1) % sides
            f.append((k * sides + s, (k + 1) * sides + s, (k + 1) * sides + t, k * sides + t))
    return [(x, y, ground(x, y)) for x, y in v], f


def meadow(image):
    # The middle is left open under the plot, which has a lawn of its own.
    v, f = rings([4.6, 8, 12, 16, NEAR + 1], 60)
    near = patch("meadow", v, f, [(x / plants.SWARD, y / plants.SWARD) for x, y, _ in v], grass(), 0.95)
    v, f = rings([NEAR, 23, 25, 28, 31, 35, 39, 44, 49, 54, FAR, FAR + 4], 80)
    spread = [reach(min(math.hypot(x, y), FAR * 1.04)) / math.hypot(x, y) / 2 for x, y, _ in v]
    land = patch("country", [(x, y, z - (0.03 if math.hypot(x, y) < NEAR + 0.5 else 0)) for x, y, z in v], f, [(x * k + 0.5, y * k + 0.5) for (x, y, _), k in zip(v, spread)], country(), 1.0)
    land = join([land, ridges()], "country")
    crowns = crowns_picture()
    return [near, land, edging(), wall(), tufts(image), hedges(crowns)]


def ridges():
    """Hills cut out like scenery, one behind the other. Trees stand along the top of the nearer two."""
    v, f, uv, n = [], [], [], []
    sides, again = 256, 4
    for k, (away, high) in enumerate(RIDGES):
        start = len(v)
        for s in range(sides + 1):
            t = 2 * math.pi * s / sides
            x, y = math.cos(t), math.sin(t)
            hill = float(HILLS.rough(x * 2.2 + 20 * k + 40, y * 2.2 + 60, 2))
            top = high * (0.35 + 0.65 * min(max((hill - 0.25) * 2, 0), 1))
            # A wood on the skyline has a ragged edge.
            wood = max(float(HILLS.rough(x * 7 + 9 * k + 90, y * 7 + 30, 2)) - 0.5, 0) * (3.2 - k)
            top += wood * float(HILLS.at(s % sides * 0.9 + 0.3, 12.5 + 3 * k))
            out = away / math.cos(math.pi / sides)
            v += [(x * out, y * out, -1.5), (x * (out + 1), y * (out + 1), top)]
            uv += [(s / sides * again, (k + 0.02) / 3), (s / sides * again, (k + 0.9) / 3)]
            # Haze has the same light wherever the sun stands.
            n += [(-x * 0.2, -y * 0.2, 1.0)] * 2
        f += [(start + 2 * s, start + 2 * s + 1, start + 2 * s + 3, start + 2 * s + 2) for s in range(sides)]
    return patch("ridges", v, f, uv, ridge_picture(), 1.0, n)


def lines():
    """Where the field of the garden ends: a wall on two sides, a clipped hedge on the others. [(from, to, kind)]"""
    a, b = 14.5, 16.5
    return [((-a, b), (5.0, b + 1), "wall"), ((8.6, b + 0.6), (b, b - 1), "wall"), ((b, b - 1), (b + 1, -4), "wall"), ((-b, -a), (-a, b), "hedge"), ((b + 1, -4), (b - 1, -a - 1), "hedge"), ((b - 1, -a - 1), (-b, -a), "hedge")]


def wall():
    """Dry stones, waist high, with a row of them on edge along the top. It sags here and there."""
    v, f, uv, n = [], [], [], []

    def face(points, where, normal):
        start = len(v)
        v.extend(tuple(p) for p in points)
        uv.extend(where)
        n.extend([tuple(normal)] * len(points))
        f.append(tuple(range(start, start + len(points))))

    for (x1, y1), (x2, y2), kind in lines():
        if kind != "wall":
            continue
        a, b = Vector((x1, y1, 0)), Vector((x2, y2, 0))
        long = (b - a).length
        way = (b - a) / long
        out = Vector((way.y, -way.x, 0))
        steps = round(long / 0.9)
        rows = []
        for i in range(steps + 1):
            p = a.lerp(b, i / steps) + out * random.uniform(-0.03, 0.03)
            p.z = ground(p.x, p.y)
            rows.append((p, 0.82 + random.uniform(-0.05, 0.04), i / steps * long / 4))
        for (p, h, u), (q, g, w) in zip(rows, rows[1:]):
            for s in (1, -1):
                foot, head = out * 0.3 * s, out * 0.19 * s
                up = Vector((0, 0, 1))
                quad = [p + foot - up * 0.1, q + foot - up * 0.1, q + head + up * g, p + head + up * h]
                where = [(u, 0), (w, 0), (w, 0.95), (u, 0.95)]
                order = (0, 1, 2, 3) if s > 0 else (1, 0, 3, 2)
                face([quad[k] for k in order], [where[k] for k in order], (out * s + up * 0.25).normalized())
        at = 0.0
        while at < long - 0.1:
            thick = random.uniform(0.14, 0.3)
            p = a + way * (at + thick / 2)
            k = min(int(at / long * steps), steps - 1)
            z = ground(p.x, p.y) + rows[k][1] - 0.05
            high, deep, lean = random.uniform(0.18, 0.3), random.uniform(0.2, 0.25), random.uniform(-0.05, 0.05)
            t = thick / 2 - 0.008
            foot = [p + way * sx * t + out * sy * deep + Vector((0, 0, z - p.z)) for sx, sy in ((-1, 1), (1, 1), (1, -1), (-1, -1))]
            head = [q + Vector((0, 0, high)) + way * lean + (p - Vector((q.x, q.y, p.z))) * 0.22 for q in foot]
            u, w = random.random(), random.uniform(0.35, 0.6)
            patch_ = [(u, w), (u + thick / 4, w), (u + thick / 4, w + 0.25), (u, w + 0.25)]
            for i, j in ((0, 1), (1, 2), (2, 3), (3, 0)):
                side = (foot[i] + foot[j]) / 2 - p
                face([foot[i], foot[j], head[j], head[i]], patch_, (Vector((side.x, side.y, 0)).normalized() + Vector((0, 0, 0.4))).normalized())
            face(head, patch_, (0, 0, 1))
            at += thick
    return patch("wall", v, f, uv, rubble_picture(), 0.95, n)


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
    """Grass nobody mows, with poppies, daisies and dry stalks."""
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
            z = ground(x, y)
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
    for _ in range(34):
        cx, cy = outside(12.5)
        kind = random.choices(("fruit", "flower", "bloom", "lilac", "sun"), (4, 5, 1, 2, 2))[0]
        for _ in range(random.randint(9, 20)):
            x, y = cx + random.gauss(0, 0.5), cy + random.gauss(0, 0.5)
            if max(abs(x), abs(y)) < EDGE + PATH:
                continue
            z = ground(x, y)
            tall = random.uniform(0.3, 0.52)
            sway = Vector((random.gauss(0, 0.05), random.gauss(0, 0.05), 0))
            head = Vector((x, y, z + tall)) + sway
            p.stem([(x, y, z), tuple(head)], [0.003, 0.002], "stem", 0.6, 3)
            petals, long, wide = (5, 0.052, 0.066) if kind == "fruit" else (7, 0.042, 0.026)
            single = len(p.thin)
            for k in range(petals):
                a = k * 2 * math.pi / petals + sway.x * 9
                p.leaf(head, (math.cos(a), math.sin(a), 0.55 if kind == "fruit" else 0.2), (0, 0, 1), long, wide, kind, 0.92, 0, 0, 1, tip=0.8)
            # Nobody looks at them from below.
            for face in p.thin[single:]:
                a, b, c = (p.v[i] for i in face[:3])
                p.f.append(face if (b - a).cross(c - a).z > 0 else face[::-1])
            del p.thin[single:]
            p.ball(head + Vector((0, 0, 0.005)), 0.012, "seed" if kind == "fruit" else "sun", 0.9, 2, 5)
    return p.done("tufts", image, 0.8)


class Crowns:
    """Foliage in the far picture: round shapes with the light of a round shape, and single leaves along their outline."""

    def __init__(self):
        self.v, self.f, self.uv, self.n = [], [], [], []
        self.lumps = Noise(14)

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

    def trunk(self, foot, top, r):
        rings_ = []
        for t, q in ((-0.05, r * 1.6), (0.1, r), (0.55, r * 0.8), (1.0, r * 0.5)):
            ring = []
            at = foot.lerp(top, t) + Vector((r, -r, 0)) * 0.7 * math.sin(t * 5)
            for s in range(6):
                a = 2 * math.pi * s / 5
                out = Vector((math.cos(a), math.sin(a), 0))
                ring.append(self.corner(at + out * q, out, s * 0.05, 0.1 + 0.8 * t, "bark"))
            rings_.append(ring)
        for a, b in zip(rings_, rings_[1:]):
            self.f += [(a[s], a[s + 1], b[s + 1], b[s]) for s in range(5)]

    def tree(self, x, y, size, kind, near):
        """[size]: half the height of the tree. An oak is broad, an ash is tall and open, a poplar is a feather."""
        foot = Vector((x, y, ground(x, y)))
        wide, stem, count, deep = {"oak": (0.92, 0.42, 7, 0.40), "ash": (0.62, 0.60, 6, 0.36), "poplar": (0.26, 0.28, 5, 0.30)}[kind]
        wide *= random.uniform(0.9, 1.15)
        lean = Vector((random.uniform(-0.08, 0.08), random.uniform(-0.08, 0.08), 0)) * size
        low, high = foot.z + size * stem, foot.z + size * 2
        middle = Vector((x, y, (low + high) / 2)) + lean
        half = (high - low) / 2
        self.trunk(foot, middle + Vector((0, 0, half * 0.3)), size * (0.055 if kind == "poplar" else 0.075))
        if kind == "poplar":
            clumps = [(Vector((x, y, low + half * 2 * (k + 0.5) / count)) + lean * k / count, Vector((1, 1, 0)) * size * wide * math.sin(0.55 + 2.1 * k / count) + Vector((0, 0, half * 0.34))) for k in range(count)]
        else:
            clumps = [(middle, Vector((wide * 0.62, wide * 0.62, half / size * 0.72)) * size)]
            for k in range(count if near else 4):
                t = k * 2.4 + random.uniform(-0.5, 0.5)
                up = -0.55 + 1.35 * (k + random.uniform(0.1, 0.9)) / (count if near else 4)
                out = math.sqrt(max(1 - up * up, 0.08)) * random.uniform(0.55, 0.75)
                r = deep * random.uniform(0.75, 1.2)
                clumps.append((middle + Vector((math.cos(t) * out * wide * size, math.sin(t) * out * wide * size, up * half * 0.8)), Vector((r * wide * 1.25, r * wide * 1.25, r * 0.85)) * size))
        self.crown(middle, clumps, kind if near else "far", {"oak": 760, "ash": 640, "poplar": 430}[kind] if near else 110, size * (0.125 if near else 0.24), 5 if near else 4, 7 if near else 5)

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
            p.z = ground(p.x, p.y) - 0.05 + h * high * (1 + 0.4 * bump)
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


def hedges(image):
    """The hedge of the garden's own field, trees and bushes beyond it, and woods in the haze."""
    c = Crowns()
    for a, b, kind in lines():
        if kind == "hedge":
            c.row(a, b, 1.25, 0.42, "bush", round(math.dist(a, b) * 15))
    # Trees in groups of their own kinds, old ones and young ones, with open views between them. None stands high
    # enough to steal the evening. (Direction, distance, what grows there, half its height.)
    groups = (
        (0.35, 25, (("ash", 2.7), ("oak", 2.0))), (1.05, 31, (("oak", 3.4), ("ash", 2.2))), (1.95, 24, (("oak", 2.6),)),
        (2.45, 34, (("poplar", 3.6), ("poplar", 4.0), ("poplar", 3.3), ("poplar", 3.7))), (3.3, 27, (("ash", 3.0), ("ash", 2.2), ("oak", 1.5))),
        (4.1, 30, (("oak", 3.3), ("oak", 2.3))), (4.75, 25, (("ash", 1.7), ("ash", 2.5))), (5.4, 35, (("poplar", 3.9), ("poplar", 3.4), ("oak", 2.7))), (6.0, 28, (("oak", 2.9),)),
    )
    for t, r, kinds in groups:
        for i, (kind, size) in enumerate(kinds):
            close = 0.07 if kind == "poplar" else 0.16
            q, s = r + random.uniform(-1.5, 2.5) + (0 if kind == "poplar" else i * 2.0), t + i * close + random.uniform(-0.02, 0.02)
            c.tree(math.cos(s) * q, math.sin(s) * q, size, kind, True)
        for i in range(2):
            s, q = t + random.uniform(-0.3, 0.3), r - random.uniform(1, 4)
            x, y, size = math.cos(s) * q, math.sin(s) * q, random.uniform(0.6, 1.2)
            middle = Vector((x, y, ground(x, y) + size * 0.4))
            clumps = [(middle + Vector((random.uniform(-0.8, 0.8), random.uniform(-0.8, 0.8), random.uniform(-0.1, 0.2))) * size, Vector((1, 1, random.uniform(0.7, 1.1))) * size * random.uniform(0.45, 0.75)) for _ in range(3)]
            c.crown(middle, clumps, "bush" if i else "ash", 90, 0.24, 3, 6)
    for _ in range(9):
        t, q = random.uniform(0, 2 * math.pi), random.uniform(46, 55)
        for i in range(random.randint(2, 5)):
            s = t + i * random.uniform(0.045, 0.075)
            c.tree(math.cos(s) * (q + i % 2 * 2), math.sin(s) * (q + i % 2 * 2), random.uniform(1.9, 3.2), random.choice(("oak", "oak", "ash")), False)
    return c.done("hedges", image)


if __name__ == "__main__":
    wanted = sys.argv[1:] or ["clouds", "skylight", "meadow"]
    random.seed("meadow")
    if "clouds" in wanted:
        clouds()
    if "skylight" in wanted:
        skylight()
    if "meadow" in wanted:
        clear()
        export(meadow(plants.foliage_picture()), os.path.join(OUT, "meadow.glb"))
