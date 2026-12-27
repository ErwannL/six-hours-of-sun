"""What somebody has planted around the plot in each of the six places: python3 borders.py [names]. Makes border_*.glb.

A deep border runs beyond the mown path, low in front and tall behind, and small plants lean over the row of bricks. On
the lawn itself lie clover, daisies, fallen leaves and a few stones, all lower than the grass is tall.

None of it is known to the rules. So it throws no shadow in the game, and the ground under it is painted dark instead.
Nobody walks into it with a bump either: there is nothing here that a person could not wade through.

The plants stand in twelve groups, which the wind moves one after the other. A node `sway_3` sits on the ground in the
middle of its group, and carries the node `plants_3`. The game leans the first and leaves the second alone."""
import math
import os
import random
import sys
from dataclasses import dataclass

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy
import numpy as np
from mathutils import Vector

from build import OUT
from kit import clear, export, linear, picture
from sky import EDGE, FLOOR, Noise, patch, srgb
from surfaces import Cloth, soft

UP = Vector((0, 0, 1))
WIDE, TALL = 512, 1024
# The picture from its bottom up: five kinds of foliage, then the plain colours, then the earth.
LEAVES = 5
BAND = 0.15
INKS, INK_LOW, INK_HIGH = 16, 0.75, 0.90
# How much of a plant's foliage the picture shows from left to right, in metres.
REACH = 0.5
GROUPS = 12
LUMPS = Noise(77)


@dataclass
class Planting:
    leaves: list  # up to five kinds of foliage: dark, light, warm, how long a leaf is in dots, how slim
    inks: dict  # name: (at the foot, at the tip)
    front: list  # (how often, how far apart, what draws one at a place)
    middle: list
    back: list
    edge: list
    fallen: str = "fallen"
    lawn: str = "stem"
    wild: tuple = ("white", "yellow")  # what flowers in the lawn
    soil: tuple = ("#3A2C1E", "#6B5538", "#8A7550")
    gap: float = 1.5  # how wide the way out to the meadow is on each side
    sparse: float = 1.0  # how much farther apart things grow, where the ground is dry


def paint(kind):
    """Leaves laid over each other from the dark inside of a plant to its light outside, one band for each kind."""
    rng = np.random.default_rng(8)
    px = np.zeros((TALL, WIDE, 3))
    for band, (dark, light, warm, long, slim) in enumerate(kind.leaves):
        dark, light, warm = (np.array(linear(h)[:3]) for h in (dark, light, warm))
        first, tall = round(band * BAND * TALL), round(BAND * TALL)
        layer = np.broadcast_to(dark * 0.5, (tall, WIDE, 3)).copy()
        count = round(WIDE * tall * 5 / (long * long * slim))
        for i in range(count):
            depth = i / count
            x, y = rng.integers(0, WIDE), rng.integers(0, tall)
            half = int(long)
            v, u = np.mgrid[-half : half + 1, -half : half + 1].astype(float)
            t = rng.normal(math.pi / 2, 1.3)
            a, b = (u * math.cos(t) + v * math.sin(t)) / (long * rng.uniform(0.6, 1)), (-u * math.sin(t) + v * math.cos(t)) / (long * rng.uniform(0.8, 1.15) * slim)
            leaf = np.abs(b) < (1 - a * a) * 0.95
            tone = 0.12 + 0.80 * depth**1.4 * rng.uniform(0.55, 1.1) + 0.14 * (b > 0) + 0.10 * a - 0.12 * (np.abs(b) < 0.12)
            colour = dark + (light + (warm - light) * rng.random() ** 3 - dark) * np.clip(tone, 0, 1.15)[..., None]
            rows, columns = y + v.astype(int), (x + u.astype(int)) % WIDE
            on = leaf & (rows >= 0) & (rows < tall)
            layer[rows[on], columns[on]] = colour[on]
        up = np.linspace(0, 1, tall)[:, None, None]
        px[first : first + tall] = layer * (0.30 + 0.85 * up**0.8)
    first, last = round(INK_LOW * TALL), round(INK_HIGH * TALL)
    up = np.linspace(0, 1, last - first)[:, None, None]
    for i, (low, high) in enumerate(kind.inks.values()):
        low, high = (np.array(linear(h)[:3]) for h in (low, high))
        # A fine streak or two, for petals and blades that are looked at closely.
        wide = WIDE // INKS
        streak = 1 + 0.07 * np.sin(np.arange(wide) / wide * 6 * math.pi)[None, :, None]
        px[first:last, i * wide : (i + 1) * wide] = (low + (high - low) * up) * streak
    c = Cloth(WIDE, 19)
    tall = TALL - last
    crumb, stone = c.grain(30, 200, 0.5)[:tall], c.grain(12, 60, 0.7)[:tall]
    # Earth in the shade of its plants is dark.
    dark, light, chip = (np.array(linear(h)[:3]) * 0.55 for h in kind.soil)
    px[last:] = dark + (light - dark) * np.clip(0.42 + 0.24 * crumb + 0.2 * stone, 0, 1)[..., None]
    px[last:] += (chip - px[last:]) * soft(crumb, 1.3, 1.9)[..., None]
    return picture("border", srgb(np.clip(px, 0, 1)), (WIDE, TALL), False)


class Beds:
    """Collects triangles for each group that sways, and for what lies still."""

    def __init__(self, kind):
        self.inks = list(kind.inks)
        self.kind = kind
        self.groups = {}
        self.group = "still"
        # A border is looked at from the garden, and what grows around a tree from all sides.
        self.outwards = False

    def tri(self, points, places, normals, both=False):
        """One triangle. It turns its front to the garden, or now and then away from it: few people look from behind."""
        v, f, uv, n = self.groups.setdefault(self.group, ([], [], [], []))
        a, b, c = points
        front = (b - a).cross(c - a)
        home = Vector((-a.x, -a.y, 0.0)) * (-1 if self.outwards else 1)
        home = home.normalized() + UP * 0.8 if home.length > 0.01 else UP
        turned = front.dot(home) < 0
        if not both and random.random() < 0.2:
            turned = not turned
        order = (0, 2, 1) if turned else (0, 1, 2)
        start = len(v)
        v += [tuple(points[k]) for k in order]
        uv += [places[k] for k in order]
        n += [tuple(normals[k].normalized()) for k in order]
        f.append((start, start + 1, start + 2))

    def ink(self, name, light, across=0.5):
        return (self.inks.index(name) + 0.1 + 0.8 * across) / INKS, INK_LOW + 0.006 + (INK_HIGH - INK_LOW - 0.012) * min(max(light, 0), 1)

    def leaf_at(self, band, u, light):
        return u, BAND * (band + 0.02 + 0.96 * min(max(light, 0), 1))

    # ------------------------------------------------------------ parts of plants

    def blade(self, foot, tip, wide, ink, low=0.0, high=1.0, bend=0.0, steps=1, normal=None):
        """A blade of grass, a stem, or a sword of a leaf: from [low] to [high] in the light of its colour."""
        way = tip - foot
        side = way.cross(Vector((-foot.x, -foot.y, 0.6)) + rand() * 0.6 * way.length).normalized() * wide / 2
        n = normal or (UP + rand() * 0.35 + Vector((way.x, way.y, 0)).normalized() * 0.3)

        def at(t):
            return foot + way * t + UP * bend * way.length * (t - t * t) * 1.6

        last = (foot - side, foot + side)
        for i in range(steps):
            t = (i + 1) / steps
            a, b = (self.ink(ink, low + (high - low) * s) for s in (i / steps, t))
            if i == steps - 1:
                self.tri((last[0], last[1], at(1)), (a, a, b), (n, n, n))
                return
            keep = 1.05 - 0.45 * t
            now = (at(t) - side * keep, at(t) + side * keep)
            self.tri((last[0], last[1], now[1]), (a, a, b), (n, n, n))
            self.tri((last[0], now[1], now[0]), (a, b, b), (n, n, n))
            last = now

    def heart(self, foot, r, tall, band, sides=6, rows=2, light=1.0, lumps=None):
        """The dark inside of a bush: a few balls of leaves grown into each other, which the twigs around it hide."""
        lumps = lumps or (3 if tall > 0.3 else 1)
        for k in range(lumps):
            a = k * 2.1 + random.random()
            part = 1.0 if lumps == 1 else 0.68
            at = foot + (flat(a) * r * 0.42 if lumps > 1 else Vector((0, 0, 0)))
            self.dome(at, r * part, tall * (part if k else 1) * random.uniform(0.85, 1), band, sides, rows, light)

    def dome(self, foot, r, tall, band, sides, rows, light):
        shift, steps = random.random(), rows + 1
        rings = []
        for i in range(steps + 1):
            e = math.pi / 2 * i / steps
            wide, high = math.cos(e) ** 0.7 * (0.82 + 0.3 * math.sin(2 * e)), math.sin(e)
            ring = []
            for q in range(sides + 1):
                a = 2 * math.pi * (q % sides + 0.5 * (i % 2)) / sides
                out = flat(a)
                p = foot + out * r * wide + UP * high * tall
                ring.append((p, self.leaf_at(band, shift + (q + 0.5 * (i % 2)) / sides * 2 * math.pi * r / REACH, light * (0.04 + 0.62 * high)), out * 0.8 * wide + UP * (0.3 + 0.7 * high)))
            rings.append(ring)
        for lower, upper in zip(rings, rings[1:]):
            last = upper is rings[-1]
            for q in range(sides):
                quad = (lower[q], lower[q + 1], upper[q + 1], upper[q])
                for t in ((0, 1, 2),) if last else ((0, 1, 2), (0, 2, 3)):
                    c = [quad[k] for k in t]
                    centre = foot + UP * tall * 0.3
                    if (c[1][0] - c[0][0]).cross(c[2][0] - c[0][0]).dot(sum((k[0] for k in c), Vector()) / 3 - centre) < 0:
                        c[1], c[2] = c[2], c[1]
                    self.fixed([k[0] for k in c], [k[1] for k in c], [k[2] for k in c])

    def fixed(self, points, places, normals):
        """A triangle whose front is where its corners run left around."""
        v, f, uv, n = self.groups.setdefault(self.group, ([], [], [], []))
        start = len(v)
        v += [tuple(p) for p in points]
        uv += places
        n += [tuple(q.normalized()) for q in normals]
        f.append((start, start + 1, start + 2))

    def sprigs(self, foot, r, tall, band, count, long, light=1.0):
        """The leaves of a bush, a twig full of them to each triangle. They lie over each other like tiles, and stand off."""
        for _ in range(count):
            a, high = random.uniform(0, 2 * math.pi), random.uniform(0.0, 1) ** 0.8
            e = math.asin(high)
            wide = math.cos(e) ** 0.7
            out = (flat(a) * wide + UP * (0.25 + high)).normalized()
            at = foot + flat(a) * r * wide * random.uniform(0.88, 1.1) + UP * tall * high * random.uniform(0.9, 1.08)
            up = (UP + out * random.uniform(0.2, 1.2) + rand() * 0.7).normalized()
            side = up.cross(out).normalized()
            size = long * random.uniform(0.75, 1.3)
            u, l = random.random(), light * (0.30 + 0.45 * high) + random.uniform(-0.08, 0.16)
            n = out + UP * 0.35
            low = at - up * size * 0.4
            self.tri((low - side * size * random.uniform(0.2, 0.42), low + side * size * random.uniform(0.2, 0.42), at + up * size * 0.6 + side * size * random.uniform(-0.2, 0.2)),
                     (self.leaf_at(band, u, l - 0.10), self.leaf_at(band, u + size / REACH * 0.7, l - 0.04), self.leaf_at(band, u + size / REACH * 0.35, l + 0.18)), (n, n, n))

    def disc(self, at, face, r, ink, middle=None, petals=5, light=0.95, slim=0.42):
        """An open flower."""
        face = face.normalized()
        a = face.orthogonal().normalized()
        b, turn = face.cross(a), random.uniform(0, 6)
        for k in range(petals):
            t = turn + k * 2 * math.pi / petals
            way, side = a * math.cos(t) + b * math.sin(t), b * math.cos(t) - a * math.sin(t)
            end = at + way * r + face * r * 0.15
            self.fixed((at, end - side * r * slim, end + side * r * slim), (self.ink(ink, 0.45), self.ink(ink, light, 0.1), self.ink(ink, light, 0.9)), (face + UP * 0.3,) * 3)
        if middle:
            q = at + face * r * 0.12
            self.fixed([q + (a * math.cos(t) + b * math.sin(t)) * r * 0.36 for t in (0, 2.1, 4.2)], [self.ink(middle, 0.8)] * 3, (face + UP * 0.3,) * 3)

    def flame(self, low, high, r, ink, light=(0.2, 1.0)):
        """A slim flower that is only seen from a few steps away: flat, but with the light of a round one."""
        belt = low.lerp(high, 0.38)
        side = (high - low).cross(Vector((-low.x, -low.y, 0.5)) + rand() * 3).normalized() * r * 1.25
        i, j, k = self.ink(ink, light[0]), self.ink(ink, sum(light) / 2), self.ink(ink, light[1])
        for q in (-1, 1):
            self.tri((low, belt + side * q, high), (i, j, k), (UP, UP + side.normalized() * q, UP))

    def spindle(self, low, high, r, ink, light=(0.2, 1.0)):
        """A long flower or a seed head: three-sided, thickest below its middle."""
        belt, turn = low.lerp(high, 0.38), random.uniform(0, 6)
        way = (high - low).normalized()
        a = way.orthogonal().normalized()
        b = way.cross(a)
        ring = [belt + (a * math.cos(turn + t) + b * math.sin(turn + t)) * r for t in (0, 2.09, 4.19)]
        i, j, k = self.ink(ink, light[0]), self.ink(ink, sum(light) / 2), self.ink(ink, light[1])
        for s in range(3):
            g, h = ring[s], ring[(s + 1) % 3]
            n = ((g + h) / 2 - belt).normalized() + UP * 0.4
            self.fixed((low, h, g), (i, j, j), (n, n, n))
            self.fixed((g, h, high), (j, j, k), (n, n, n))

    def broad(self, foot, way, long, wide, ink, bend=0.35, low=0.15, high=0.95, steps=3, fold=0.16, belly=0.45):
        """A broad leaf, folded along its rib, with an underside."""
        way = way.normalized()
        side = way.cross(UP).normalized()
        rows = []
        for i in range(steps + 1):
            t = i / steps
            half = wide / 2 * max(math.sin(math.pi * min(t ** (0.7 / (1.1 - belly)) * 0.96 + 0.03, 1)), 0.02) ** 0.8
            mid = foot + way * long * t - UP * bend * long * t * t
            rows.append([mid + side * half * s + UP * abs(s) * half * fold * 2 for s in (-1, 0, 1)])
        ahead = (UP + way * 0.35).normalized()
        for i in range(steps):
            for s in (0, 1):
                q = [rows[i][s], rows[i][s + 1], rows[i + 1][s + 1], rows[i + 1][s]]
                shade = [low + (high - low) * (i + d) / steps + (0.05 if s else -0.05) for d in (0, 0, 1, 1)]
                where = [self.ink(ink, l, e) for l, e in zip(shade, (0.5 * s, 0.5 * s + 0.5, 0.5 * s + 0.5, 0.5 * s))]
                n = ahead + side * (0.4 if s else -0.4)
                for t in (((0, 1, 2),) if i == steps - 1 and s == 0 else ((0, 1, 3),) if i == steps - 1 else ((0, 1, 2), (0, 2, 3))):
                    self.tri([q[k] for k in t], [where[k] for k in t], [n] * 3)

    def stone(self, foot, r, tall, light=1.0, ink="stone"):
        sides, turn = 6, random.uniform(0, 6)
        low, high = [], []
        for s in range(sides):
            a = turn + 2 * math.pi * s / sides
            out = Vector((math.cos(a), math.sin(a) * 0.78, 0)) * random.uniform(0.82, 1.12)
            low.append((foot + out * r - UP * 0.02, out + UP * 0.3))
            high.append((foot + out * r * 0.66 + UP * tall * random.uniform(0.75, 1), out * 0.5 + UP))
        top = foot + UP * tall * 1.08
        for s in range(sides):
            (a, n), (b, m), (c, o), (d, q) = low[s], low[(s + 1) % sides], high[(s + 1) % sides], high[s]
            shade = light * random.uniform(0.72, 0.95)
            i, j, k = self.ink(ink, 0.05), self.ink(ink, shade * 0.85), self.ink(ink, shade)
            self.fixed((a, b, c), (i, i, j), (n, m, o))
            self.fixed((a, c, d), (i, j, j), (n, o, q))
            self.fixed((d, c, top), (j, j, k), (q, o, UP))

    # ------------------------------------------------------------ plants

    def grass(self, foot, r, tall, ink, count=26, wide=0.009, fall=0.55, plumes=0, plume="plume", steps=2):
        """A fountain of blades."""
        for i in range(count):
            a, out = random.uniform(0, 2 * math.pi), math.sqrt(random.random())
            way = Vector((math.cos(a), math.sin(a), 0))
            long = tall * random.uniform(0.65, 1.05)
            self.blade(foot + way * r * 0.25 * out, foot + way * (r * 0.2 + long * fall * out) + UP * long * (1 - 0.45 * fall * out * out), wide, ink, random.uniform(0, 0.12), random.uniform(0.7, 1), 0.22 * out, steps if out > 0.75 else 1)
        for i in range(plumes):
            a = random.uniform(0, 2 * math.pi)
            way = Vector((math.cos(a), math.sin(a), 0)) * random.uniform(0.05, 0.3)
            top = foot + way * tall + UP * tall * random.uniform(1.1, 1.4)
            self.blade(foot, top, 0.005, ink, 0.3, 0.9, 0, 1)
            self.flame(foot.lerp(top, 0.70), top + way * 0.15, tall * 0.022, plume)

    def bush(self, foot, r, tall, band, sprigs=26, long=0.10, flowers=0, ink=None, size=0.02, middle=None, petals=5, light=1.0):
        """A round bush, with open [flowers] on it if it blooms."""
        self.heart(foot, r, tall, band, light=light)
        self.sprigs(foot, r, tall, band, sprigs, long, light)
        for _ in range(flowers):
            a, e = random.uniform(0, 2 * math.pi), math.asin(random.uniform(0.15, 1))
            out = Vector((math.cos(a) * math.cos(e), math.sin(a) * math.cos(e), math.sin(e)))
            at = foot + Vector((out.x * r, out.y * r, out.z * tall)) * random.uniform(0.98, 1.12)
            self.disc(at, out + UP * 0.6 + rand() * 0.4, size * random.uniform(0.8, 1.2), ink, middle, petals)

    def spikes(self, foot, r, tall, count, ink, bloom=0.45, thick=0.012, stem="stem", spread=0.35, pieces=1):
        """Long flowers on bare stems: lavender, lupins and their like."""
        for _ in range(count):
            a, out = random.uniform(0, 2 * math.pi), math.sqrt(random.random())
            way = Vector((math.cos(a), math.sin(a), 0)) * out
            base = foot + way * r
            top = base + way * spread * tall + UP * tall * random.uniform(0.78, 1.08) * (1 - 0.12 * out)
            self.blade(base, base.lerp(top, 0.95), 0.006 if tall < 0.7 else 0.012, stem, 0.15, 0.8)
            for k in range(pieces):
                low, high = 1 - bloom + bloom * k / pieces, 1 - bloom + bloom * (k + 1.15) / pieces
                (self.spindle if thick > 0.02 else self.flame)(base.lerp(top, low), base.lerp(top, min(high, 1.03)), thick * (1 - 0.55 * k / pieces) * random.uniform(0.85, 1.15), ink, (0.15 + 0.2 * k / pieces, 0.75 + 0.25 * k / pieces))

    def stand(self, foot, r, tall, count, head, stem="stem", spread=0.25, leaves=0, leaf="stem"):
        """Stems that each carry one [head], drawn by a function of its place and the way it looks."""
        for _ in range(count):
            a, out = random.uniform(0, 2 * math.pi), math.sqrt(random.random())
            way = Vector((math.cos(a), math.sin(a), 0)) * out
            base = foot + way * r
            top = base + way * spread * tall + rand() * 0.02 + UP * tall * random.uniform(0.7, 1.08)
            self.blade(base, top, 0.006 if tall < 0.7 else 0.013, stem, 0.1, 0.8)
            for k in range(leaves):
                at = base.lerp(top, (k + 0.5) / (leaves + 1))
                t = k * 2.4 + a
                self.blade(at, at + Vector((math.cos(t), math.sin(t), 0.35)) * tall * 0.16, tall * 0.05, leaf, 0.3, 0.9)
            head(top, (UP + way * 0.7 + rand() * 0.35 - Vector((foot.x, foot.y, 0)).normalized() * 0.45).normalized())


def rand():
    z, a = random.uniform(-1, 1), random.uniform(0, 2 * math.pi)
    r = math.sqrt(1 - z * z)
    return Vector((r * math.cos(a), r * math.sin(a), z))


def flat(a, rise=0.0):
    return Vector((math.cos(a), math.sin(a), rise))


# ---------------------------------------------------------------- what grows where


def lavender(b, p, s=1.0):
    b.heart(p, 0.17 * s, 0.18 * s, 0, 6, 1)
    b.sprigs(p, 0.18 * s, 0.2 * s, 0, 13, 0.13)
    b.spikes(p + UP * 0.08, 0.13 * s, 0.42 * s, 14, "violet", 0.32, 0.013, spread=0.42)


def rosemary(b, p):
    s = random.uniform(0.9, 1.2)
    b.heart(p, 0.26 * s, 0.38 * s, 1, 6, 2)
    for _ in range(26):
        a, out = random.uniform(0, 6.28), random.uniform(0.3, 1)
        foot = p + flat(a) * 0.2 * s * out + UP * 0.2 * s
        tip = foot + flat(a, 1.7 - out * 0.7).normalized() * random.uniform(0.24, 0.40) * s
        b.tri((foot - flat(a + 1.57) * 0.022, foot + flat(a + 1.57) * 0.022, tip), (b.leaf_at(1, a, 0.35), b.leaf_at(1, a + 0.06, 0.35), b.leaf_at(1, a + 0.03, 0.98)), (flat(a, 1),) * 3)
        if out > 0.8:
            b.disc(foot.lerp(tip, random.uniform(0.5, 0.9)), flat(a, 0.8), 0.014, "blue", None, 3)


def santolina(b, p):
    b.bush(p, 0.2, 0.2, 2, 13, 0.10)
    b.stand(p + UP * 0.08, 0.15, 0.24, 8, lambda at, way: b.disc(at, way, 0.019, "yellow", None, 3, 0.9, 0.85), spread=0.5)


def poppies(b, p):
    b.grass(p, 0.14, 0.2, "stem", 12, 0.012, 0.8, steps=1)
    b.stand(p, 0.16, 0.42, 5, lambda at, way: b.disc(at, way, 0.040, "red", "dark", 4, 0.95, 0.72), spread=0.2)


def cistus(b, p):
    s = random.uniform(0.9, 1.15)
    b.bush(p, 0.34 * s, 0.5 * s, 1, 32, 0.19, 8, "pink", 0.040, "yellow", 5)


def agave(b, p, s=1.0):
    for i in range(12):
        a, rise = i * 2.4, 0.25 + 1.6 * (i / 12) ** 1.3
        b.broad(p + UP * 0.03, flat(a, rise), 0.42 * s * (1.05 - 0.3 * i / 15), 0.10 * s, "agave", 0.05, 0.1, 0.95, 2, 0.35, 0.35)


def heather(b, p, ink="heather"):
    r = random.uniform(0.16, 0.24)
    b.heart(p, r, r * 0.8, 1, 6, 1)
    for _ in range(30):
        a, e = random.uniform(0, 6.28), math.asin(random.uniform(0.1, 1))
        out = flat(a) * math.cos(e) + UP * math.sin(e)
        at = p + Vector((out.x * r, out.y * r, out.z * r * 0.8)) * 0.85
        b.blade(at, at + (out + UP * 0.8).normalized() * random.uniform(0.06, 0.12), 0.024, ink, 0.1, 1, normal=out + UP)


def foxglove(b, p):
    for i in range(5):
        b.broad(p, flat(i * 2.4, random.uniform(0.35, 0.8)), 0.28, 0.12, "leaf", 0.5, 0.05, 0.75, 2)
    for k in range(random.choice((1, 2, 2, 3))):
        base = p + flat(k * 2.1) * 0.07
        tall = random.uniform(0.8, 1.2)
        lean = rand() * 0.05
        ink = random.choice(("foxglove", "foxglove", "pale"))
        top = base + Vector((lean.x, lean.y, 1)) * tall
        b.blade(base, top, 0.018, "stem", 0.05, 0.9)
        look = math.atan2(-p.y, -p.x)
        for i in range(13):
            t = 0.36 + 0.60 * i / 13
            a = look + random.uniform(-1.5, 1.5)
            at, size = base.lerp(top, t), 0.068 * (1.15 - 0.80 * (i / 13))
            out = flat(a, -0.55).normalized()
            side = out.cross(UP).normalized() * size * 0.36
            end = at + out * size
            under = Vector((0, 0, -size * 0.30))
            n = flat(a, 0.7)
            dark, light = b.ink(ink, 0.55), b.ink(ink, 1.0)
            b.fixed((at, end - side, end + side), (dark, light, light), (n, n, n))
            b.fixed((end - side, end + under, end + side), (light, b.ink(ink, 0.05), light), (n, n, n))


def fern(b, p, s=1.0):
    for i in range(8):
        a, rise = i * 2.4, 0.6 + 1.1 * i / 8
        long = random.uniform(0.38, 0.5) * s
        way, side = flat(a, rise).normalized(), flat(a + 1.57)
        n, last = (UP + flat(a) * 0.3), None
        pts = [p + way * long * t - UP * 0.42 * long * t * t for t in (0, 0.28, 0.52, 0.76, 1)]
        for k in range(4):
            half = long * 0.19 * math.sin(math.pi * (0.24 + 0.66 * k / 4))
            back = (pts[k + 1] - pts[k]) * 0.55
            for q in (-1, 1):
                l = 0.12 + 0.75 * k / 4
                b.tri((pts[k], pts[k + 1], pts[k] + back + side * q * half), (b.ink("fern", l), b.ink("fern", l + 0.15), b.ink("fern", l + 0.25)), (n + side * q * 0.3,) * 3)


def thistle(b, p):
    for i in range(8):
        b.blade(p, p + flat(i * 2.4, 0.45) * random.uniform(0.2, 0.3), 0.07, "silver", 0.05, 0.8)

    def head(at, way):
        b.spindle(at - UP * 0.02, at + UP * 0.05, 0.026, "silver", (0.2, 0.7))
        for k in range(4):
            b.blade(at + UP * 0.02, at + UP * 0.06 + flat(k * 1.6) * 0.035, 0.03, "heather", 0.2, 1)

    b.stand(p, 0.08, random.uniform(0.6, 0.9), 3, head, "silver", 0.25, 3, "silver")


def harebells(b, p):
    b.grass(p, 0.1, 0.14, "stem", 6, 0.008, 0.8, steps=1)
    b.stand(p, 0.12, 0.3, 7, lambda at, way: b.disc(at, way, 0.024, "bluebell", None, 5, 1, 0.6), spread=0.35)


def cotton(b, p):
    """Cotton grass, which is no cotton, on every bog of the north."""
    b.grass(p, 0.16, 0.30, "stem", 16, 0.008, 0.6, steps=1)

    def tuft(at, way):
        b.spindle(at - UP * 0.012, at + UP * 0.034 + rand() * 0.012, 0.018, "cotton", (0.25, 1))

    b.stand(p, 0.16, 0.44, 9, tuft, spread=0.18)


def fireweed(b, p):
    for k in range(3):
        base = p + flat(k * 2.4) * random.uniform(0.03, 0.14)
        tall = random.uniform(0.7, 1.05)
        top = base + Vector((random.gauss(0, 0.05), random.gauss(0, 0.05), tall))
        b.blade(base, top, 0.012, "wine", 0.1, 0.9)
        for i in range(9):
            at = base.lerp(top, 0.12 + 0.06 * i)
            b.blade(at, at + flat(i * 2.4 + k, 0.35) * 0.13, 0.032, "leaf", 0.2, 0.95)
        for i in range(8):
            at = base.lerp(top, 0.62 + 0.043 * i)
            b.disc(at + flat(i * 2.4) * 0.03, flat(i * 2.4, 0.45), 0.022 * (1.1 - 0.06 * i), "fireweed", None, 4, 0.9, 0.55)
        b.spindle(base.lerp(top, 0.95), top + UP * 0.05, 0.012, "fireweed", (0.1, 0.5))


def hogweed(b, p):
    """The palm of Tromsø: a hogweed from the Caucasus that grows at every corner there."""
    for i in range(6):
        b.broad(p, flat(i * 2.4, 0.9), random.uniform(0.40, 0.55), 0.34, "leaf", 0.55, 0.05, 0.85, 3, 0.1, 0.6)

    def umbel(at, way):
        for k in range(9):
            r = 0.13 * math.sqrt(k / 9)
            q = at + flat(k * 2.4) * r + UP * (0.05 - r * 0.25)
            b.blade(at - UP * 0.05, q, 0.005, "stem", 0.4, 0.9)
            b.disc(q, UP + flat(k * 2.4) * 0.3, 0.034, "white", None, 4, 0.95, 0.8)

    b.stand(p, 0.08, 1.15, 2, umbel, "stem", 0.12, 1, "leaf")


def globes(b, p, ink="yellow", tall=0.36, count=8):
    """Globeflowers and buttercups."""
    b.grass(p, 0.14, tall * 0.55, "leaf", 11, 0.022, 0.9, steps=1)
    b.stand(p, 0.14, tall, count, lambda at, way: b.disc(at, way, 0.026, ink, None, 5, 1, 0.68), spread=0.3)


def paw(b, p):
    """Kangaroo paw."""
    ink = random.choice(("paw", "paw", "ember"))
    for i in range(11):
        b.blade(p + flat(i * 2.4) * 0.04, p + flat(i * 2.4, random.uniform(1.0, 2.6)).normalized() * random.uniform(0.32, 0.5), 0.030, "leaf", 0.05, 0.9)

    def claws(at, way):
        for k in range(7):
            q = at - UP * 0.05 * (k // 2) + flat(k * 2.4) * 0.012
            b.flame(q, q + (flat(k * 2.4) * 0.8 + UP * 0.7).normalized() * 0.07, 0.013, ink, (0.05, 1))

    b.stand(p, 0.06, random.uniform(0.75, 1.0), 4, claws, ink, 0.32)


def grass_tree(b, p):
    """A black stump, and the grass that takes a hundred years to lift itself so high."""
    b.stone(p, 0.13, 0.28, 0.5, "bark")
    top = p + UP * 0.27
    for i in range(64):
        a, rise = random.uniform(0, 6.28), random.uniform(-0.25, 2.4)
        b.blade(top, top + flat(a, rise).normalized() * random.uniform(0.42, 0.58), 0.012, "blade", 0.05, 1, 0.12, 2 if rise < 0.7 else 1)
    b.blade(top, top + UP * 0.8, 0.022, "bark", 0.4, 0.9)
    b.spindle(top + UP * 0.45, top + UP * 1.0, 0.026, "straw", (0.1, 0.7))


def banksia(b, p):
    s = random.uniform(0.9, 1.2)
    b.heart(p, 0.36 * s, 0.62 * s, 1)
    b.sprigs(p, 0.36 * s, 0.62 * s, 1, 52, 0.20)
    for k in range(6):
        at = p + flat(k * 2.4) * 0.26 * s + UP * random.uniform(0.38, 0.58) * s
        b.spindle(at, at + UP * 0.17 + flat(k * 2.4) * 0.03, 0.040, "ember" if k % 3 else "yellow", (0.1, 0.95))


def daisies(b, p, inks=("white", "yellow"), tall=0.24, count=11, size=0.026):
    leaves(b, p, 0.2, 0.13, 2, 28)
    b.stand(p + UP * 0.03, 0.16, tall, count, lambda at, way: b.disc(at, way, size, inks[0], inks[1], 6, 1, 0.46), spread=0.35)


def flax(b, p):
    """Blue flax lily: dark swords, and small blue stars above them."""
    b.grass(p, 0.16, 0.42, "blade", 18, 0.020, 0.5, steps=2)
    b.stand(p, 0.08, 0.6, 5, lambda at, way: [b.disc(at - UP * 0.05 * k + flat(k * 2.4) * 0.04, way, 0.018, "blue", None, 5, 1, 0.55) for k in range(3)], spread=0.3)


def lupins(b, p):
    """The lupin of the Andes, blue and white."""
    b.heart(p, 0.2, 0.3, 0, 6, 1, lumps=1)
    b.sprigs(p, 0.22, 0.34, 0, 26, 0.15)
    b.spikes(p + UP * 0.16, 0.16, 0.66, 5, "lupin", 0.5, 0.036, "stem", 0.22, 3)


def slippers(b, p):
    """Calceolaria, yellow as an egg."""
    b.bush(p, 0.22, 0.3, 1, 20, 0.12, 15, "yellow", 0.026, None, 3)


def fuchsia(b, p):
    s = random.uniform(0.95, 1.2)
    b.heart(p, 0.32 * s, 0.7 * s, 1)
    b.sprigs(p, 0.32 * s, 0.7 * s, 1, 46, 0.18)
    for _ in range(12):
        a, e = random.uniform(0, 6.28), math.asin(random.uniform(0.3, 0.95))
        at = p + flat(a) * 0.36 * s * math.cos(e) + UP * 0.74 * s * math.sin(e)
        b.flame(at, at - UP * 0.085, 0.018, "red", (0.6, 1))
        b.flame(at - UP * 0.06, at - UP * 0.105, 0.014, "violet", (0.6, 0.9))


def ichu(b, p):
    b.grass(p, 0.2, 0.5, "straw", 22, 0.012, 0.5, 6, "plume")


def heliconia(b, p):
    for k in range(5):
        a = k * 2.4 + random.uniform(-0.3, 0.3)
        foot = p + flat(a) * 0.09
        stalk = foot + flat(a, 3.2).normalized() * random.uniform(0.32, 0.55)
        b.blade(foot, stalk, 0.03, "leaf", 0.05, 0.5)
        b.broad(stalk - UP * 0.03, flat(a, 1.7), random.uniform(0.5, 0.68), 0.19, "leaf", 0.35, 0.15, 1, 3, 0.18)
    for k in range(2):
        a = k * 3 + random.uniform(0, 6)
        top = p + flat(a, 5).normalized() * random.uniform(0.75, 0.95)
        b.blade(p, top, 0.022, "leaf", 0.05, 0.6)
        for i in range(5):
            q, side = top - UP * 0.075 * i, 1 if i % 2 else -1
            b.spindle(q, q + (flat(a + 1.57 * side) + UP * 0.45) * (0.095 + 0.012 * i), 0.022, "red", (0.45, 1))
            b.flame(q + (flat(a + 1.57 * side) + UP * 0.45) * 0.08, q + (flat(a + 1.57 * side) + UP * 0.8) * (0.115 + 0.012 * i), 0.012, "yellow", (0.6, 1))


def philodendron(b, p, s=1.0):
    for k in range(7):
        a = k * 2.4 + random.uniform(-0.2, 0.2)
        rise = 0.7 + 1.3 * k / 7
        at = p + flat(a, rise).normalized() * random.uniform(0.28, 0.42) * s
        b.blade(p, at, 0.014, "leaf", 0.05, 0.6)
        b.broad(at, flat(a, 0.15), random.uniform(0.30, 0.38) * s, 0.27 * s, "dark leaf" if k % 3 else "leaf", 0.55, 0.2, 0.95, 3, 0.12, 0.35)


def bromeliad(b, p):
    red = random.choice(("red", "pink"))
    for i in range(15):
        a, rise = i * 2.4, 0.4 + 1.9 * (i / 15) ** 1.2
        b.blade(p + UP * 0.02, p + UP * 0.02 + flat(a, rise).normalized() * 0.29 * (1.05 - 0.4 * i / 15), 0.048, red if i > 9 else "leaf", 0.05 if i < 10 else 0.3, 0.95)


def impatiens(b, p):
    b.bush(p, 0.2, 0.17, 1, 18, 0.10, 12, random.choice(("pink", "pink", "white", "red")), 0.026, None, 5)


def canna(b, p):
    for k in range(3):
        foot = p + flat(k * 2.1) * 0.10
        top = foot + UP * random.uniform(0.75, 1.0) + rand() * 0.04
        b.blade(foot, top, 0.022, "wine", 0.1, 0.8)
        for i in range(4):
            b.broad(foot.lerp(top, 0.12 + 0.17 * i), flat(i * 2.4 + k, 0.9), 0.36, 0.13, "wine", 0.4, 0.1, 0.9, 2, 0.2)
        for i in range(4):
            b.disc(top - UP * 0.03 * i + flat(i * 2.4) * 0.03, flat(i * 2.4, 0.8), 0.052, "ember", None, 4, 1, 0.55)


def shrub(tall, wide, band=1, flowers=0, ink=None, size=0.022, long=0.15, petals=4):
    """The dark body at the back of a border, before which everything else shows."""

    def draw(b, p):
        s = random.uniform(0.85, 1.2)
        b.bush(p, wide * s, tall * s, band, 36, long * 1.5, flowers, ink, size, None, petals)

    return draw


def thyme(b, p, ink="heather"):
    r = random.uniform(0.09, 0.15)
    leaves(b, p, r, 0.08, 1, 18)
    for _ in range(8):
        a, out = random.uniform(0, 6.28), random.random() ** 0.5
        b.disc(p + flat(a) * r * out + UP * (0.075 - 0.03 * out), UP + flat(a) * 0.4, 0.011, ink, None, 3, 1, 0.7)


def leaves(b, p, r, tall, band, count):
    """A low cushion of leaves that lie over each other like the scales of a cone."""
    for i in range(count):
        t = (i + 0.5) / count
        a, out = i * 2.4 + random.uniform(-0.3, 0.3), r * (1 - t) ** 0.6
        at = p + flat(a) * out * 0.7 + UP * tall * (0.15 + 0.75 * t)
        way = (flat(a, 0.25 + 1.4 * t)).normalized() * r * random.uniform(0.6, 0.9)
        side = flat(a + 1.57) * r * random.uniform(0.17, 0.27)
        u, n = random.random(), flat(a) * 0.6 * (1 - t) + UP
        low, high = b.leaf_at(band, u, 0.05 + 0.3 * t), b.leaf_at(band, u + 0.05, 0.32 + 0.42 * t)
        b.tri((at - side, at + side, at + way), (low, b.leaf_at(band, u + 0.1, 0.05 + 0.3 * t), high), (n, n, n))


def small(ink, middle="yellow", petals=5, tall=0.11, size=0.018, band=2, count=6):
    """A low cushion in flower, for the edge."""

    def draw(b, p):
        r = random.uniform(0.09, 0.14)
        leaves(b, p, r, 0.09, band, 20)
        b.stand(p, r, tall, count, lambda at, way: b.disc(at, way, size, ink, middle, min(petals, 5), 1, 0.66), spread=0.4)

    return draw


def tuft(ink="stem", tall=0.17, count=13):
    return lambda b, p: b.grass(p, 0.07, tall * random.uniform(0.8, 1.3), ink, count, 0.007, 0.75, steps=1)


def rock(b, p):
    b.stone(p - UP * 0.01, random.uniform(0.10, 0.19), random.uniform(0.08, 0.14))


STEM, STONE = ("#33471F", "#8FA95A"), ("#4A453D", "#B4AD9E")
WHITE, YELLOW = ("#C9C6B8", "#FFFFFF"), ("#B97E12", "#FFD23A")
CLOVER, FALLEN = ("#274A22", "#6FA04C"), ("#7A4E20", "#C8933E")

PLACES = {
    "toulon": Planting(
        leaves=[("#3D4A3E", "#8C9E82", "#A8B598", 13, 0.12), ("#26361F", "#6F8A55", "#93A468", 11, 0.16), ("#56604F", "#B9C3B2", "#D3D8C6", 8, 0.25)],
        inks={"stem": ("#4A5A3A", "#A9B98A"), "stone": ("#6B6252", "#D9D0BB"), "white": WHITE, "yellow": YELLOW, "violet": ("#3E2C74", "#9C86DC"), "blue": ("#4A62B8", "#A9BDF2"), "red": ("#7E0F0A", "#F0402A"), "pink": ("#A8447E", "#EFA3CB"),
              "dark": ("#17120E", "#2A211B"), "agave": ("#4C6A5C", "#B5CDBB"), "straw": ("#8A7440", "#E6D49A"), "plume": ("#C2AC78", "#F4E9C8"), "clover": CLOVER, "fallen": ("#7E7A4A", "#B7B277")},
        front=[(5, 0.36, lavender), (2, 0.36, santolina), (1.6, 0.4, poppies), (0.7, 0.5, rock)],
        middle=[(4, 0.42, lambda b, p: lavender(b, p, 1.2)), (2, 0.5, rosemary), (1.3, 0.8, agave), (1.2, 0.45, lambda b, p: b.grass(p, 0.2, 0.55, "straw", 22, 0.009, 0.5, 5))],
        back=[(3, 0.6, shrub(0.75, 0.36)), (2, 0.55, rosemary), (3, 0.62, cistus), (1.6, 0.5, lambda b, p: b.grass(p, 0.22, 0.75, "straw", 24, 0.010, 0.45, 7))],
        edge=[(4, 0.2, lambda b, p: thyme(b, p, "violet")), (2, 0.24, small("white", "yellow", 7)), (2, 0.24, lambda b, p: lavender(b, p, 0.62)), (1.5, 0.2, tuft("straw", 0.16))],
        soil=("#5A4630", "#93795A", "#CDBE9F"), wild=("white", "yellow", "red"), gap=2.1, sparse=1.55),
    "edinburgh": Planting(
        leaves=[("#1E3A1C", "#5F8A44", "#7C9E50", 14, 0.35), ("#2A3A24", "#5E6E42", "#8A7A58", 7, 0.22), ("#24451F", "#6A9A48", "#86AC58", 9, 0.4)],
        inks={"stem": STEM, "stone": ("#3F4144", "#A5A8A8"), "white": WHITE, "yellow": YELLOW, "heather": ("#6A2C66", "#D78AC8"), "foxglove": ("#7A1E5C", "#E87FBE"), "pale": ("#B99AA8", "#FBEFF2"), "bluebell": ("#4452A8", "#A7B4F2"),
              "pink": ("#A85A7A", "#F2B8CC"), "leaf": ("#26451F", "#7BA353"), "fern": ("#23451C", "#8DB650"), "silver": ("#5C6E62", "#B9C6B6"), "plume": ("#A08A60", "#E2D2A6"), "clover": CLOVER, "fallen": FALLEN},
        front=[(4, 0.32, heather), (2, 0.3, harebells), (1.6, 0.42, fern), (0.8, 0.5, rock)],
        middle=[(2.6, 0.4, heather), (3, 0.42, foxglove), (2, 0.5, fern), (1.3, 0.5, thistle)],
        back=[(3, 0.6, shrub(0.75, 0.36, 0, 8, "pink")), (4, 0.38, foxglove), (1.5, 0.55, thistle), (2, 0.6, lambda b, p: fern(b, p, 1.6)), (1.2, 0.5, lambda b, p: b.grass(p, 0.2, 0.7, "stem", 20, 0.011, 0.4, 6))],
        edge=[(3, 0.22, small("bluebell", None, 5, 0.13)), (3, 0.22, thyme), (2, 0.24, small("white", "yellow", 8)), (2, 0.2, tuft())], wild=("white", "bluebell", "yellow"), sparse=1.25),
    "tromso": Planting(
        leaves=[("#26431F", "#6F9A48", "#8FB35A", 12, 0.35), ("#2F4224", "#6E8048", "#A08A50", 8, 0.4), ("#2A4A22", "#7AA64E", "#97BA60", 9, 0.4)],
        inks={"stem": ("#3F5A28", "#A3C066"), "stone": ("#45494C", "#AEB4B6"), "white": WHITE, "yellow": YELLOW, "cotton": ("#D8D6CC", "#FFFFFF"), "fireweed": ("#8E1E66", "#F07CC4"), "wine": ("#5A2430", "#9C5048"), "leaf": ("#294A20", "#86B053"),
              "cranesbill": ("#5A4AA0", "#B4A2EE"), "straw": ("#8A7A48", "#DCCB94"), "plume": ("#8C6A58", "#D9B8A0"), "clover": CLOVER, "fallen": ("#8A7A2E", "#D9C04E")},
        front=[(3, 0.3, globes), (3, 0.32, cotton), (1.6, 0.3, lambda b, p: globes(b, p, "cranesbill", 0.34)), (1, 0.42, rock)],
        middle=[(4, 0.32, cotton), (2.4, 0.42, fireweed), (2, 0.36, lambda b, p: b.grass(p, 0.2, 0.55, "straw", 22, 0.010, 0.5, 6)), (1.4, 0.36, lambda b, p: globes(b, p, "yellow", 0.5, 10))],
        back=[(2.6, 0.6, shrub(0.7, 0.34, 0)), (4, 0.36, fireweed), (1.7, 0.95, hogweed), (2.4, 0.42, lambda b, p: b.grass(p, 0.24, 0.8, "stem", 24, 0.011, 0.45, 8))],
        edge=[(3, 0.22, small("yellow", None, 5, 0.13)), (2, 0.24, small("white", "yellow", 8)), (3, 0.2, tuft("stem", 0.2)), (1, 0.22, small("fireweed", None, 5, 0.07))], wild=("yellow", "white", "cranesbill")),
    "quito": Planting(
        leaves=[("#2E4A2A", "#7E9C5E", "#9CB06E", 12, 0.25), ("#20401E", "#5C8A3E", "#80A24C", 11, 0.4), ("#44543A", "#9AA880", "#BCC49A", 8, 0.3)],
        inks={"stem": STEM, "stone": ("#4E463C", "#B5A892"), "white": WHITE, "yellow": YELLOW, "lupin": ("#2C2E8E", "#B9C2FA"), "red": ("#8E0E1E", "#F23A44"), "violet": ("#3E1C6A", "#8A5CC8"), "agave": ("#3F6454", "#A8CBB0"), "straw": ("#8E7434", "#E8CF86"),
              "plume": ("#BFA25C", "#F2E2B0"), "ember": ("#A63A10", "#FF9A34"), "leaf": ("#26481F", "#7FAE52"), "clover": CLOVER, "fallen": ("#6E5A2C", "#B49A55")},
        front=[(3, 0.38, slippers), (2, 0.3, ichu), (2, 0.3, lambda b, p: daisies(b, p, ("ember", "yellow"), 0.22)), (0.8, 0.5, rock)],
        middle=[(4, 0.42, lupins), (1.6, 0.85, lambda b, p: agave(b, p, 1.25)), (2, 0.42, ichu)],
        back=[(2, 0.6, shrub(0.8, 0.36, 1, 7, "white")), (3, 0.62, fuchsia), (3.4, 0.45, lupins), (1.6, 0.5, lambda b, p: b.grass(p, 0.24, 0.8, "straw", 26, 0.011, 0.45, 8))],
        edge=[(3, 0.24, small("ember", "yellow", 7)), (2, 0.24, small("lupin", "yellow", 5)), (2.4, 0.2, tuft("straw", 0.18)), (1, 0.3, lambda b, p: agave(b, p, 0.45))],
        soil=("#3E2E22", "#77603F", "#A08C68"), wild=("ember", "white", "lupin"), sparse=1.15),
    "rio": Planting(
        leaves=[("#17401C", "#4F9438", "#7CB84C", 16, 0.45), ("#14381A", "#3F8232", "#6CA844", 11, 0.45), ("#1C4A20", "#62A644", "#8CC25A", 9, 0.4)],
        inks={"stem": ("#245A22", "#86BE58"), "stone": ("#4B4640", "#A9A398"), "white": WHITE, "yellow": YELLOW, "red": ("#8A0A14", "#FF3A34"), "pink": ("#A81E6A", "#FF7EBC"), "leaf": ("#174A1C", "#74BC48"), "dark leaf": ("#0F3A1C", "#3F9048"),
              "wine": ("#3A1420", "#94484A"), "ember": ("#B4340A", "#FF9426"), "plume": ("#B98A9A", "#F0D2DA"), "clover": ("#1F4E20", "#5EA244"), "fallen": ("#8A4A1A", "#D88A34")},
        front=[(3.4, 0.36, impatiens), (3, 0.42, bromeliad), (1.4, 0.55, lambda b, p: philodendron(b, p, 0.7)), (0.6, 0.5, rock)],
        middle=[(3, 0.6, philodendron), (2, 0.42, bromeliad), (2, 0.5, canna)],
        back=[(2, 0.6, shrub(0.85, 0.38, 0, 8, "red", 0.045, 0.2, 5)), (4, 0.6, heliconia), (2, 0.55, canna), (2, 0.7, lambda b, p: philodendron(b, p, 1.45))],
        edge=[(4, 0.26, small("pink", None, 5, 0.09, 0.022, 1)), (2, 0.24, small("white", "yellow", 5, 0.09, 0.02, 1)), (2, 0.2, tuft("stem", 0.18)), (1, 0.34, bromeliad)],
        soil=("#33251A", "#6A4A32", "#8E6A48"), wild=("pink", "white", "yellow")),
    "melbourne": Planting(
        leaves=[("#38462E", "#8C9C6E", "#B0AE7A", 12, 0.2), ("#2C3D28", "#6E8658", "#949A62", 14, 0.13), ("#4E5A44", "#A9B598", "#C6CBAA", 8, 0.28)],
        inks={"stem": ("#46542E", "#A6AE6E"), "stone": ("#5E4636", "#C49E7C"), "white": WHITE, "yellow": YELLOW, "paw": ("#7E140E", "#E8442C"), "ember": ("#A65A0E", "#FFB02E"), "leaf": ("#33502A", "#8FAE5C"), "blade": ("#36502C", "#9DB26A"),
              "bark": ("#17130F", "#4A3C30"), "straw": ("#8E7638", "#E6CE8A"), "plume": ("#B48E6A", "#EED2A8"), "blue": ("#3A3E9E", "#98A6F2"), "pink": ("#B2467E", "#F6A6CC"), "clover": ("#3A4C24", "#86984E"), "fallen": ("#8A5A34", "#C99A6A")},
        front=[(3, 0.34, lambda b, p: daisies(b, p, ("yellow", "ember"))), (2.4, 0.34, lambda b, p: daisies(b, p, ("pink", "yellow"))), (1.6, 0.36, flax), (0.9, 0.5, rock)],
        middle=[(4, 0.42, paw), (2, 0.4, lambda b, p: b.grass(p, 0.2, 0.5, "straw", 24, 0.010, 0.5, 6)), (1.4, 1.0, grass_tree), (1.4, 0.4, flax)],
        back=[(2, 0.6, shrub(0.8, 0.36, 1, 12, "yellow", 0.02)), (2.6, 0.72, banksia), (2.4, 0.42, paw), (2, 0.5, lambda b, p: b.grass(p, 0.24, 0.8, "blade", 26, 0.012, 0.45, 7, "plume")), (1, 1.1, grass_tree)],
        edge=[(3, 0.24, small("white", "yellow", 8)), (2, 0.24, small("pink", "yellow", 8)), (3, 0.2, tuft("straw", 0.18)), (1.4, 0.24, small("yellow", "ember", 8))],
        soil=("#5E3F2A", "#94694A", "#B98E68"), wild=("yellow", "pink", "white"), sparse=1.5),
}

# ---------------------------------------------------------------- where it grows

# The border begins beyond the mown path, and is so deep. Between the plants of a row the next kind takes over in drifts.
NEAR, DEEP = 1.22, 1.15
CORNER = EDGE + NEAR + DEEP / 2


def around(s, out):
    """A place on the way around the plot: [s] from 0 to 4, one for each side, and [out] metres beyond the bricks."""
    side, t = int(s) % 4, s % 1 * 2 - 1
    r = EDGE + out
    # The corners are round.
    x, y = t * r, -r
    cut = 1.1
    if abs(x) > r - cut:
        a = (abs(x) - (r - cut)) / cut * math.pi / 4
        x, y = math.copysign(r - cut + cut * math.sin(a), x), -(r - cut + cut * math.cos(a))
    a = side * math.pi / 2
    return Vector((x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a), FLOOR))


def gaps():
    """Every side has a way out to the meadow."""
    return [k + random.uniform(0.30, 0.70) for k in range(4)]


def row(b, choices, out, wander, free, cover=1.0, group=True):
    """Drifts of one kind after the other, all the way around, except where it must stay [free]."""
    s, metre = 0.0, 1 / (2 * (EDGE + out))
    while s < 4:
        _, apart, draw = random.choices(choices, [w for w, _, _ in choices])[0]
        end = min(s + random.uniform(0.7, 1.7) * metre, 4)
        here = random.random() < cover
        while s < end:
            if here and not free(s):
                at = around(s, out + random.uniform(-wander, wander))
                b.group = f"{int(s * GROUPS / 4) % GROUPS}" if group else "still"
                draw(b, at)
            s += apart * b.kind.sparse * random.uniform(0.82, 1.18) * metre


def border(b):
    ways = gaps()

    def free(s, more=0.0):
        return any(abs((s - g + 2) % 4 - 2) * 2 * CORNER < b.kind.gap + more for g in ways)

    row(b, b.kind.back, NEAR + 0.92, 0.10, lambda s: free(s, 0.25))
    row(b, b.kind.middle, NEAR + 0.55, 0.09, lambda s: free(s, 0.12))
    row(b, b.kind.front, NEAR + 0.20, 0.07, free)
    row(b, b.kind.edge, 0.19, 0.035, lambda s: False, 0.52)
    # Leaves of this and that cover the earth between them.
    s = 0.0
    while s < 4:
        s += random.uniform(0.3, 1.0) / 88 * b.kind.sparse
        out = NEAR + random.uniform(0.02, 0.95)
        if free(s, 0.1) or s >= 4:
            continue
        at = around(s, out)
        b.group = f"{int(s * GROUPS / 4) % GROUPS}"
        a, tall = random.uniform(0, 6.28), random.uniform(0.09, 0.2) * (0.8 + 0.5 * (out - NEAR))
        if random.random() < 0.5:
            leaves(b, at, tall * 0.9, tall, random.choice((0, 1, 2)), 9)
        else:
            for k in range(5):
                b.blade(at, at + flat(a + k * 2.4, random.uniform(1, 2.2)).normalized() * tall * 1.5, 0.018, "stem", 0.0, random.uniform(0.6, 0.95))
    soil(b, free)


def feet(b):
    """What grows at the foot of a house, a tree, a shed and a fence, where no mower comes. It moves with them."""
    b.outwards = True
    low = b.kind.edge + [(4, 0.17, tuft("stem", 0.2, 11))]
    for name, wide, deep in (("house", 6.0, 2.5), ("shed", 2.0, 1.5), ("fence", 4.0, 0.25)):
        b.group = f"foot_{name}"
        for side, long, off in (("s", wide, deep), ("n", wide, deep), ("e", deep, wide), ("w", deep, wide)):
            t = -long / 2 + 0.1
            while t < long / 2:
                _, apart, draw = random.choices(low, [w for w, _, _ in low])[0]
                # Nothing grows before a door.
                door = side in "sn" and (name == "house" and abs(t) < 0.95 or name == "shed" and side == "s" and t < 0.45)
                if not door and random.random() < 0.86:
                    out = off / 2 + random.uniform(0.07, 0.15)
                    x, y = {"s": (t, -out), "n": (t, out), "e": (out, t), "w": (-out, t)}[side]
                    draw(b, Vector((x, y, 0)))
                t += apart * random.uniform(0.6, 0.95)
    b.group = "foot_tree"
    for i in range(12):
        a = i * 2 * math.pi / 12 + random.uniform(-0.2, 0.2)
        draw = random.choices(low, [w for w, _, _ in low])[0][2]
        draw(b, flat(a) * random.uniform(0.34, 0.52))
    b.outwards = False


def meadows(b):
    """Here and there the mower went around something in flower. No taller than the frame of a bed, which may come to stand there."""
    b.outwards = True
    b.group = "lawn"
    for _ in range(24):
        cx, cy = (random.uniform(0.5 - EDGE, EDGE - 0.5) for _ in range(2))
        ink = random.choice(b.kind.wild)
        for _ in range(random.randint(2, 5)):
            at = Vector((cx + random.gauss(0, 0.16), cy + random.gauss(0, 0.16), 0))
            tuft(b.kind.lawn, 0.12, 12)(b, at)
            for _ in range(random.randint(1, 4)):
                foot = at + Vector((random.gauss(0, 0.08), random.gauss(0, 0.08), 0))
                top = foot + rand() * 0.02 + UP * random.uniform(0.07, 0.14)
                b.blade(foot, top, 0.004, "stem", 0.1, 0.8)
                b.disc(top, UP + rand() * 0.6, random.uniform(0.014, 0.020), ink, None, 5, 1, 0.7)
    b.outwards = False


def soil(b, free):
    """The earth of the border, which is dark under the plants, with an edge cut by a spade."""
    b.group = "still"
    steps = 176
    low, tall = INK_HIGH + 0.004, 1 - INK_HIGH - 0.008

    def line(k):
        s = k / steps * 4
        wave = 0.13 * (float(LUMPS.at(s * 9 + 7, 3.3)) - 0.5) * 2
        out = (NEAR - 0.05 + wave, NEAR + 0.12 + wave, NEAR + 0.8, NEAR + DEEP + 0.1 + wave * 0.6)
        return [around(min(s, 3.9999), q) + UP * z for q, z in zip(out, (0.002, 0.02, 0.045, 0.002))]

    for k in range(steps):
        if free((k + 0.5) / steps * 4, 0.15):
            continue
        a, c = line(k), line(k + 1)
        u = k * 0.055
        for j in range(3):
            v = [low + tall * q for q in ((0.03, 0.12, 0.62, 0.97)[j], (0.03, 0.12, 0.62, 0.97)[j + 1])]
            q, w = (a[j], c[j], c[j + 1], a[j + 1]), ((u, v[0]), (u + 0.055, v[0]), (u + 0.055, v[1]), (u, v[1]))
            for t in ((0, 1, 2), (0, 2, 3)):
                p = [q[i] for i in t]
                where = [w[i] for i in t]
                if (p[1] - p[0]).cross(p[2] - p[0]).z < 0:
                    p, where = [p[0], p[2], p[1]], [where[0], where[2], where[1]]
                b.fixed(p, where, [UP] * 3)


def litter(b):
    """On the lawn: clover where nobody mows so carefully, daisies, a few leaves and stones. All flat enough for a robin."""
    b.group = "still"

    def spot(edge=0.15):
        return random.uniform(edge - EDGE, EDGE - edge), random.uniform(edge - EDGE, EDGE - edge)

    for _ in range(16):
        cx, cy = spot(0.4)
        wide = random.uniform(0.14, 0.38)
        for _ in range(round(40 * wide)):
            a, r = random.uniform(0, 6.28), wide * math.sqrt(random.random())
            at = Vector((cx + math.cos(a) * r * 1.3, cy + math.sin(a) * r, random.uniform(0.020, 0.042)))
            if max(abs(at.x), abs(at.y)) > EDGE - 0.05:
                continue
            b.disc(at, UP + rand() * 0.35, random.uniform(0.012, 0.018), "clover", None, 3, random.uniform(0.6, 1), 0.55)
        for _ in range(round(16 * wide)):
            a, r = random.uniform(0, 6.28), wide * math.sqrt(random.random())
            at = Vector((cx + math.cos(a) * r, cy + math.sin(a) * r, 0.05))
            b.spindle(at - UP * 0.012, at + UP * 0.012, 0.011, "white", (0.1, 0.9))
    for _ in range(26):
        cx, cy = spot(0.3)
        for _ in range(random.randint(2, 6)):
            at = Vector((cx + random.gauss(0, 0.16), cy + random.gauss(0, 0.16), random.uniform(0.045, 0.06)))
            if max(abs(at.x), abs(at.y)) < EDGE - 0.05:
                b.disc(at, UP + rand() * 0.4, 0.013, "white", "yellow", 5, 1, 0.62)
    for _ in range(90):
        x, y = spot()
        a, long = random.uniform(0, 6.28), random.uniform(0.035, 0.065)
        way, side = flat(a, random.uniform(-0.1, 0.25)), flat(a + 1.57, random.uniform(-0.3, 0.3))
        foot = Vector((x, y, random.uniform(0.022, 0.036)))
        light = random.uniform(0.25, 1)
        mid, tip = foot + way * long * 0.45, foot + way * long
        for q in (-1, 1):
            p = [foot, mid + side * q * long * 0.27 + UP * 0.006, tip]
            if (p[1] - p[0]).cross(p[2] - p[0]).z < 0:
                p = [p[0], p[2], p[1]]
            b.fixed(p, [b.ink(b.kind.fallen, light * 0.6), b.ink(b.kind.fallen, light), b.ink(b.kind.fallen, light * 0.8)], [UP + side * q * 0.4] * 3)
    for _ in range(12):
        x, y = spot(0.25)
        b.stone(Vector((x, y, -0.004)), random.uniform(0.018, 0.045), random.uniform(0.014, 0.030), random.uniform(0.6, 1))


def build(name):
    kind = PLACES[name]
    b = Beds(kind)
    border(b)
    litter(b)
    meadows(b)
    feet(b)
    image = paint(kind)
    made = []
    for group, (v, f, uv, n) in sorted(b.groups.items()):
        # A garden bed is dark at the foot of the plants, which throw no shadow of their own.
        if group == "still" or group.startswith("foot"):
            made.append(patch(group, v, f, uv, image, 0.95, n))
            continue
        middle = Vector((sum(p[0] for p in v) / len(v), sum(p[1] for p in v) / len(v), 0))
        holder = bpy.data.objects.new(f"sway_{group}", None)
        bpy.context.collection.objects.link(holder)
        holder.location = middle
        ob = patch(f"plants_{group}", [(x - middle.x, y - middle.y, z) for x, y, z in v], f, uv, image, 0.85, n)
        ob.parent = holder
        made += [holder, ob]
    # They all wear one material.
    first = next(ob for ob in made if ob.type == "MESH").data.materials[0]
    for ob in made:
        if ob.type == "MESH":
            ob.data.materials[0] = first
    return made


if __name__ == "__main__":
    for name in sys.argv[1:] or PLACES:
        random.seed("border " + name)
        clear()
        made = build(name)
        bpy.context.view_layer.update()
        export(made, os.path.join(os.environ.get("TO", OUT), f"border_{name}.glb"))
