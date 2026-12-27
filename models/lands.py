"""The country around the garden in each of the six places: what grows there, what stands there, and what the hills are
made of. sky.py builds it. Directions are degrees clockwise from north, distances metres from the middle of the plot.

The game counts light until the sun touches a flat horizon. So nothing high may stand where the sun of a garden is low:
that is in the east and the west for most places, and in the north for Tromsø, where it shines at midnight. The high
hills stand in the other directions. LandTest measures it in the finished files."""
import math
import random
from dataclasses import dataclass, field

import numpy as np
from mathutils import Vector

import plants
from sky import FAR, FLOOR, HILLS, HORIZON, NEAR, apart, compass, inks, outside
from surfaces import soft


@dataclass
class Land:
    fields: list  # the colours of the fields
    scrub: tuple  # what grows wild in them, and how much of it
    leaves: dict  # each band of foliage: dark, light, warm, how many leaves, how long, how slim
    barks: tuple
    inks: dict
    sides: list  # what stands on each side of the garden's field, and how high
    stones: tuple  # the colours of the wall
    top: float  # as high as the picture of the slopes reaches
    slopes: tuple  # for each ridge: from which part of that height on it has which colour
    grow: object
    wall: str = "stone"
    rails: tuple = (0.5, 0.9)
    borders: str | None = None
    rows: float = 0.0
    mist: float = 0.30
    veils: tuple = (0.12, 0.28, 0.46)
    base: tuple = (2.4, 3.4, 4.4)  # how high each ridge is as a rule
    sharp: float = 0.0  # 0 is rolling, 1 is jagged
    waves: float = 2.2
    ribs: float = 0.16
    steep: float = 0.8
    cliffs: str | None = None  # bare rock where the snow does not hold
    marks: tuple = ()  # what one knows the place by: (ridge, direction, half its width, how high, shape)
    water: tuple = ()  # (direction, half its width)
    sea: tuple = ("#2F6E86", "#6FA3B0")
    shore: str = "#B9A98A"
    far_shore: float = 0.0  # how much of the hills is left beyond the water
    roll: float = 2.6

    def ink(self, name):
        return list(self.inks).index(name)

    def wet(self, x, y):
        """How many metres a place lies beyond the shore. Less than nothing on dry land."""
        if not self.water:
            return np.full(np.shape(x), -99.0)
        where, half = self.water
        shore = 26.5 + 48 * soft(apart(compass(x, y), where) / half, 0.72, 1.12) + 5 * (HILLS.rough(np.asarray(x) / 9 + 70, np.asarray(y) / 9 + 70, 2) - 0.5)
        return np.hypot(x, y) - shore

    def level(self, r):
        """The water: flat at first, and then it rises to where the eye expects the horizon."""
        t = min(max((r - 27) / (FAR + 4 - 27), 0), 1)
        return -0.28 + (HORIZON + 0.28) * t

    def ground(self, x, y):
        """Flat around the garden, then rolling."""
        r = math.hypot(x, y)
        rise = min(max((r - NEAR) / (FAR - NEAR), 0), 1)
        rise = rise * rise * (3 - 2 * rise)
        z = FLOOR + rise * (-0.3 + self.roll * float(HILLS.rough(x / 26 + 50, y / 26 + 50, 3)) ** 1.5)
        if self.water and r > NEAR:
            out = float(self.wet(x, y))
            sea = self.level(r)
            near = float(soft(out, -9, 0))
            z = z + (sea + 0.05 - z) * near - 1.2 * float(soft(out, -0.5, 6))
        return z

    def crest(self, k, ways):
        """The height of ridge [k] in the directions [ways]."""
        x, y = np.sin(np.radians(ways)), np.cos(np.radians(ways))
        n = HILLS.rough(x * self.waves + 20 * k + 40, y * self.waves + 60, 4, 0.42)
        jag = 1 - np.abs(2 * HILLS.rough(x * self.waves * 1.9 + 20 * k + 10, y * self.waves * 1.9 + 90, 4, 0.5) - 1) ** 0.8
        shape = np.clip((n - 0.25) * 2, 0, 1) * (1 - self.sharp) + np.clip((jag - 0.35) * 1.6, 0, 1.1) * self.sharp
        high = self.base[k] * (0.35 + 0.65 * shape)
        if self.water:
            open_ = 1 - soft(apart(ways, self.water[0]) / self.water[1], 0.85, 1.25)
            high = high * (1 - open_ * (1 - (0 if k == 0 else self.far_shore))) - open_ * (3 if k == 0 or not self.far_shore else 0)
        for ridge, where, half, tall, kind in self.marks:
            if ridge != k:
                continue
            side = ((ways - where + 180) % 360 - 180) / half
            d = np.clip(np.abs(side), 0, 1)
            rough = 1 + 0.10 * (HILLS.rough(x * 14 + 5, y * 14 + 77, 3) - 0.5) * 2
            peak = {
                "dome": lambda: np.sqrt(np.clip(1 - d**2.6, 0, 1)),
                "loaf": lambda: np.clip(1 - d**2.2, 0, 1) ** 0.62,
                "volcano": lambda: np.minimum((1 - d) ** 1.45, 0.90),
                "table": lambda: soft(1 - d, 0.0, 0.55),
                "crag": lambda: np.where(side < 0, soft(1 + side * 2.3, 0, 1), np.clip(1 - side, 0, 1) ** 0.9),
                "peak": lambda: (1 - d) ** 0.9 * (0.62 + 0.75 * jag * (1 - (1 - d) ** 8)) / 0.8,
            }[kind]()
            high = np.maximum(high, tall * peak * rough - 0.4)
        return high


def spot(where, r):
    t = math.radians(where)
    return math.sin(t) * r, math.cos(t) * r


# ---------------------------------------------------------------- what stands about


def facing(c, points, light, band, normal=None):
    """A piece of leaf with the side to the garden that one sees from there."""
    a, b, d = points[0], points[1], points[2]
    n = (b - a).cross(d - a)
    if n.dot(Vector((0, 0, 1.6)) - a) < 0:
        points = points[::-1]
        n = -n
    n = normal or (n.normalized() + Vector((0, 0, 0.8))).normalized()
    u = random.random()
    c.f.append(tuple(c.corner(p, n, u + 0.03 * i, light + 0.1 * (i % 2), band) for i, p in enumerate(points)))


def trees(c, *groups):
    """(direction, distance, kind and size of each tree). Those of a group stand a few steps apart."""
    for where, r, kinds in groups:
        for i, (kind, size) in enumerate(kinds):
            step = 0.6 if kind in ("cypress", "blue gum") else 1.5
            x, y = spot(where + math.degrees(i * step * 1.5 / r) + random.uniform(-1, 1), r + random.uniform(-1, 1.6) + (0 if kind in ("cypress", "blue gum") else i % 2 * 2.5))
            c.tree(x, y, size, kind)


def copses(c, count, kinds, free=(), size=(1.8, 3.0)):
    """Woods in the haze, but not in the directions [free]: (direction, half its width)."""
    while count:
        where, r = random.uniform(0, 360), random.uniform(46, 55)
        if any(apart(where, w) < half + 6 for w, half in free):
            continue
        count -= 1
        for i in range(random.randint(2, 5)):
            x, y = spot(where + i * random.uniform(2.4, 4.2), r + i % 2 * 2)
            c.tree(x, y, random.uniform(*size), random.choice(kinds), False)


def shrubs(c, places, band="bush", size=(0.5, 1.0), tall=1.0, sprays=80):
    for where, r in places:
        x, y = spot(where, r)
        s = random.uniform(*size)
        middle = Vector((x, y, c.land.ground(x, y) + s * 0.4 * tall))
        clumps = [(middle + Vector((random.uniform(-0.8, 0.8), random.uniform(-0.8, 0.8), random.uniform(-0.1, 0.2) * tall)) * s, Vector((1, 1, random.uniform(0.7, 1.1) * tall)) * s * random.uniform(0.45, 0.75)) for _ in range(3)]
        c.crown(middle, clumps, band, sprays, 0.24, 3, 6)


def about(count, near, far, *free):
    """[count] random places, none of them in a direction that must stay [free]."""
    out = []
    while len(out) < count:
        where = random.uniform(0, 360)
        if not any(apart(where, w) < half for w, half in free):
            out.append((where, random.uniform(near, far)))
    return out


def stalk(c, foot, head, r, colour):
    """A stem that ends in a point."""
    ring = [foot + Vector((math.cos(a) * r, math.sin(a) * r, 0)) for a in (0, 2.1, 4.2)]
    for i in range(3):
        c.ink([ring[i], ring[(i + 1) % 3], head], colour)


def flower(c, x, y, tall, colour, middle, petals=6, long=0.03, wide=0.022):
    foot = Vector((x, y, FLOOR))
    head = foot + Vector((random.gauss(0, 0.05), random.gauss(0, 0.05), tall))
    stalk(c, foot, head, 0.004, "stem")
    tilt = Vector((random.uniform(-0.35, 0.35), random.uniform(-0.35, 0.35), 1)).normalized()
    a = tilt.orthogonal()
    b = tilt.cross(a)
    turn = random.uniform(0, 6)
    for k in range(petals):
        t = turn + k * 2 * math.pi / petals
        way, side = a * math.cos(t) + b * math.sin(t), b * math.cos(t) - a * math.sin(t)
        c.ink([head, head + way * long * 0.6 - side * wide / 2 + tilt * 0.004, head + way * long + tilt * 0.01, head + way * long * 0.6 + side * wide / 2 + tilt * 0.004], colour, tilt)
    r = long * 0.32
    c.ink([head + tilt * 0.008 + (a * math.cos(t) + b * math.sin(t)) * r for t in (0, 1.26, 2.51, 3.77, 5.03)], middle, tilt)


def spike(c, x, y, tall, colour, bloom=0.5, thick=0.022):
    """Lavender, lupins and their like: the upper part of the stem, [bloom] of it, is one long flower."""
    foot = Vector((x, y, FLOOR))
    top = foot + Vector((random.gauss(0, 0.12) * tall, random.gauss(0, 0.12) * tall, tall))
    stalk(c, foot, foot.lerp(top, 1 - bloom * 0.6), 0.005, "stem")
    turn = random.uniform(0, 6)
    pieces = 2
    for i in range(pieces):
        low, high = foot.lerp(top, 1 - bloom + bloom * i / pieces * 0.9), foot.lerp(top, 1 - bloom + bloom * (i + 1) / pieces)
        r = thick * (1 - 0.35 * i)
        belt = low.lerp(high, 0.35)
        ring = [belt + Vector((math.cos(turn + i + a) * r, math.sin(turn + i + a) * r, 0)) for a in (0, 2.09, 4.19)]
        for k in range(3):
            g, h = ring[k], ring[(k + 1) % 3]
            c.ink([low, h, g], colour)
            c.ink([g, h, high], colour)


def bloom(c, clusters, *kinds):
    """Flowers in the grass, in patches of one kind: (how often, what draws one at a place)."""
    for _ in range(clusters):
        cx, cy = outside(12.5)
        kind = random.choices([k for _, k in kinds], [w for w, _ in kinds])[0]
        for _ in range(random.randint(9, 18)):
            x, y = cx + random.gauss(0, 0.45), cy + random.gauss(0, 0.45)
            if max(abs(x), abs(y)) > 6.1:
                kind(x, y)


def house(c, where, r, wide, deep, high, wall, roof, turn=0.0, pitch=0.5, trim="dark", chimney=False, lift=0.0):
    """A small house far away, its long side to the garden, turned by [turn] degrees."""
    x, y = spot(where, r)
    foot = Vector((x, y, c.land.ground(x, y) + lift))
    t = math.radians(-where + turn)
    right, back, up = Vector((math.cos(t), math.sin(t), 0)), Vector((-math.sin(t), math.cos(t), 0)), Vector((0, 0, 1))

    def at(u, v, w):
        return foot + right * u + back * v + up * w

    w, d, over = wide / 2, deep / 2, 0.12
    ridge = high + deep * pitch
    for a, b in (((-w, -d), (w, -d)), ((w, -d), (w, d)), ((w, d), (-w, d)), ((-w, d), (-w, -d))):
        c.ink([at(*a, -0.8), at(*b, -0.8), at(*b, high), at(*a, high)], wall)
    for s in (-1, 1):
        end = [at(s * w, -d * s, high), at(s * w, d * s, high), at(s * w, 0, ridge)]
        c.ink(end, wall)
        low = high - over * pitch * 2
        slope = [at(-w - over, s * (d + over), low), at(w + over, s * (d + over), low), at(w + over, 0, ridge + 0.05), at(-w - over, 0, ridge + 0.05)]
        c.ink(slope if s < 0 else slope[::-1], roof)
    n = max(round(wide / 1.3), 2)
    for i in range(n):
        u = -w + wide * (i + 0.5) / n
        low, size = (0.0, 0.32) if i == n // 2 else (high * 0.42, 0.26)
        c.ink([at(u - size, -d - 0.03, low), at(u + size, -d - 0.03, low), at(u + size, -d - 0.03, high * 0.8), at(u - size, -d - 0.03, high * 0.8)], trim)
    if chimney:
        for s in (-1, 1):
            u = s * (w - 0.25)
            for a, b in (((-0.2, -0.2), (0.2, -0.2)), ((0.2, -0.2), (0.2, 0.2)), ((-0.2, 0.2), (-0.2, -0.2))):
                c.ink([at(u + a[0], a[1], high), at(u + b[0], b[1], high), at(u + b[0], b[1], ridge + 0.45), at(u + a[0], a[1], ridge + 0.45)], wall)


def boat(c, where, r, size, sail="sail", hull="hull"):
    x, y = spot(where, r)
    foot = Vector((x, y, c.land.level(r) - 0.03))
    right = Vector((math.cos(math.radians(where)), -math.sin(math.radians(where)), 0))
    up, near = Vector((0, 0, 1)), Vector((-x, -y, 0)).normalized() * 0.05

    def at(u, w):
        return foot + right * u * size + up * w * size + near

    c.ink([at(-0.55, 0), at(0.6, 0), at(0.8, 0.2), at(-0.65, 0.18)], hull)
    c.ink([at(0.08, 0.26), at(0.68, 0.26), at(0.08, 1.75)], sail)
    c.ink([at(-0.6, 0.3), at(0.02, 0.26), at(0.02, 1.95)], sail)


def palm(c, x, y, tall, long=2.3, fronds=18, lean=0.12, bark=1):
    """A bare stem, and feathers around its top."""
    foot = Vector((x, y, c.land.ground(x, y)))
    t = random.uniform(0, 6)
    top = foot + Vector((math.cos(t) * lean * tall, math.sin(t) * lean * tall, tall))
    c.trunk(foot, top, tall * 0.022, bark)
    up = Vector((0, 0, 1))
    for i in range(fronds):
        t = i * 2.4 + random.uniform(-0.3, 0.3)
        # The young ones stand up, the old ones hang.
        rise = 1.35 - 1.45 * i / fronds + random.uniform(-0.1, 0.1)
        out, side = Vector((math.cos(t), math.sin(t), 0)), Vector((-math.sin(t), math.cos(t), 0))
        size = long * random.uniform(0.85, 1.1)

        def at(s):
            return top + out * size * s * (1 - 0.25 * s * max(rise, 0)) + up * size * (rise * s - (0.42 + 0.35 * max(rise, 0)) * s * s)

        steps = 8
        light = 0.25 + 0.45 * max(rise, 0)
        for j in range(steps):
            a, b = at(0.08 + 0.92 * j / steps), at(0.08 + 0.92 * (j + 1) / steps)
            half = 0.24 * size * math.sin(math.pi * (0.2 + 0.72 * j / steps)) ** 0.8
            for s in (-1, 1):
                end = b + (b - a) * 0.8 + side * s * half - up * half * 0.3
                facing(c, [a, b, end], light + random.uniform(0, 0.25), "third", (up + out * 0.4 + side * s * 0.3).normalized())


def rosette(c, x, y, long, blades, wide, rise, band, bend=0.35, foot=0.0):
    """Leaves out of one point: an agave, or with long hanging ones a banana."""
    base = Vector((x, y, c.land.ground(x, y) + foot))
    up = Vector((0, 0, 1))
    for i in range(blades):
        t = i * 2.4 + random.uniform(-0.2, 0.2)
        out, side = Vector((math.cos(t), math.sin(t), 0)), Vector((-math.sin(t), math.cos(t), 0))
        r = rise[0] + (rise[1] - rise[0]) * i / blades
        size = long * random.uniform(0.8, 1.1)

        def at(s):
            return base + (out * math.cos(r) + up * math.sin(r)) * size * s - up * bend * size * s * s

        a, m, e = at(0.05), at(0.5), at(1)
        w = side * wide * size
        light = 0.3 + 0.35 * i / blades + random.uniform(-0.05, 0.1)
        n = (up * 0.7 + out * 0.4).normalized()
        facing(c, [a - w * 0.5, a + w * 0.5, m + w, m], light, band, n)
        facing(c, [a - w * 0.5, m, m - w], light, band, n)
        facing(c, [m, m + w, e], light + 0.15, band, n)
        facing(c, [m - w, m, e], light + 0.05, band, n)


def sheep(c, where, r):
    x, y = spot(where, r)
    middle = Vector((x, y, c.land.ground(x, y) + 0.42))
    t = random.uniform(0, 6)
    way, side, up = Vector((math.cos(t), math.sin(t), 0)), Vector((-math.sin(t), math.cos(t), 0)), Vector((0, 0, 1))

    def ball(at, long, wide, high, colour, rows=4, sides=7):
        def p(i, s):
            e, a = math.pi * i / rows, 2 * math.pi * s / sides
            return at + way * math.cos(e) * long + side * math.sin(e) * math.cos(a) * wide + up * math.sin(e) * math.sin(a) * high

        for i in range(rows):
            for s in range(sides):
                q = [p(i, s), p(i + 1, s), p(i + 1, s + 1), p(i, s + 1)]
                q = q[1:] if i == 0 else q[:3] if i == rows - 1 else q
                n = (q[1] - q[0]).cross(q[2] - q[0]).normalized()
                c.ink(q if n.dot(q[0] - at) > 0 else q[::-1], colour)

    ball(middle, 0.48, 0.27, 0.27, "wool")
    down = Vector((0, 0, -0.12)) if random.random() < 0.6 else up * 0.1
    ball(middle + way * 0.55 + down, 0.15, 0.09, 0.11, "dark", 3, 5)
    for a, b in ((-0.25, -0.1), (-0.25, 0.1), (0.25, -0.1), (0.25, 0.1)):
        foot = middle + way * a + side * b
        stalk(c, foot - up * 0.42, foot, 0.05, "dark")


def windpump(c, where, r, tall):
    """It lifts the water for the sheep, on every farm in the south of Australia."""
    x, y = spot(where, r)
    foot = Vector((x, y, c.land.ground(x, y)))
    near = Vector((-x, -y, 0)).normalized()
    right, up = Vector((-near.y, near.x, 0)), Vector((0, 0, 1))

    def bar(a, b, w=0.045):
        side = (b - a).cross(near).normalized() * w
        c.ink([a - side, a + side, b + side, b - side][:: 1 if (side).cross(b - a).dot(near) > 0 else -1], "steel", (near + up * 0.5).normalized())

    top = foot + up * tall
    legs = [(sx, sy) for sx in (-1, 1) for sy in (-1, 1)]
    def leg(q, t):
        return foot + (right * q[0] + near * q[1]) * tall * 0.13 * (1 - 0.88 * t) + up * tall * t
    for q in legs:
        bar(leg(q, 0), leg(q, 1), 0.05)
    for i in range(4):
        for sy in (-1, 1):
            t = i / 4
            bar(leg((-1, sy), t), leg((1, sy), t + 0.25), 0.025)
            bar(leg((1, sy), t), leg((-1, sy), t + 0.25), 0.025)
    wheel = tall * 0.17
    hub = top + near * 0.35
    a, b = (right * 0.94 + near * 0.34).normalized(), up
    n = b.cross(a) if b.cross(a).dot(near) > 0 else a.cross(b)
    for i in range(14):
        t = i * 2 * math.pi / 14
        d, e = a * math.cos(t) + b * math.sin(t), a * math.cos(t + 0.30) + b * math.sin(t + 0.30)
        q = [hub + d * wheel * 0.3, hub + d * wheel, hub + e * wheel, hub + (d + e) * 0.5 * wheel * 0.3]
        c.ink(q if (q[1] - q[0]).cross(q[2] - q[0]).dot(near) > 0 else q[::-1], "steel" if i % 2 else "pale", n)
    tail = top - near * 0.3
    q = [tail, tail - a * wheel * 0.7 - up * 0.1, tail - a * wheel * 1.7 - up * 0.3, tail - a * wheel * 1.7 + up * 0.35, tail - a * wheel * 0.7 + up * 0.1]
    c.ink(q if (q[1] - q[0]).cross(q[2] - q[0]).dot(near) > 0 else q[::-1], "red", n)


# ---------------------------------------------------------------- between the plot and the trees


def shade(c, x, y, r, colour="shade"):
    """The dark ground under something that throws no shadow: it would float without."""
    turn = random.uniform(0, 6)
    ring = [Vector((x + math.cos(turn + i * math.pi / 4) * r * random.uniform(0.75, 1.1), y + math.sin(turn + i * math.pi / 4) * r * random.uniform(0.75, 1.1), c.land.ground(x, y) + 0.012)) for i in range(8)]
    c.ink(ring, colour, Vector((0, 0, 1)))


def boulder(c, x, y, r, tones, moss=None, flat=0.62):
    """A stone that has lain there since the ice, sunk into the grass. [moss] grows on its top."""
    shade(c, x, y, r * 1.25)
    middle = Vector((x, y, c.land.ground(x, y) + r * flat * 0.35))
    rows, sides, seed = 5, 10, random.uniform(0, 90)
    turn, long = random.uniform(0, 3), random.uniform(1.0, 1.4)

    def p(i, s):
        e, a = math.pi * 0.72 * i / rows, 2 * math.pi * (s % sides) / sides
        n = Vector((math.sin(e) * math.cos(a), math.sin(e) * math.sin(a), math.cos(e)))
        bump = 1 + 0.6 * (float(c.lumps.rough(n.x * 1.6 + seed, n.y * 1.6 + n.z * 1.3 + seed, 2)) - 0.5)
        u, v = n.x * long * bump * r, n.y * bump * r
        return middle + Vector((u * math.cos(turn) - v * math.sin(turn), u * math.sin(turn) + v * math.cos(turn), n.z * bump * r * flat))

    for i in range(rows):
        for s in range(sides):
            q = [p(i, s), p(i + 1, s), p(i + 1, s + 1), p(i, s + 1)][: 3 if i == 0 else 4]
            n = (q[1] - q[0]).cross(q[2] - q[0]).normalized()
            top = moss and i < 2 and float(c.lumps.rough(q[1].x * 2.3 + 7, q[1].y * 2.3 + 7, 2)) > 0.42
            tone = moss if top else tones[1] if i == rows - 1 else tones[0]
            # Each corner has its own light, so that it looks round.
            c.f.append(tuple(c.corner(k, ((k - middle).normalized() + n * 0.35).normalized(), (c.land.ink(tone) + 0.5) / inks(c.land), 0.5, "ink") for k in q))


def clump(c, x, y, tall, blades, band, wide=0.05, spread=0.16, light=0.42):
    """Long grass in a bunch, each blade bent once."""
    base = Vector((x, y, c.land.ground(x, y) - 0.02))
    for i in range(blades):
        t = i * 2.4 + random.uniform(-0.3, 0.3)
        out, side = Vector((math.cos(t), math.sin(t), 0)), Vector((-math.sin(t), math.cos(t), 0))
        size, lean = tall * random.uniform(0.6, 1.1), random.uniform(0.15, 0.7)
        foot = base + out * spread * random.random() * 0.6
        mid = foot + out * lean * size * 0.35 + Vector((0, 0, size * 0.62))
        end = foot + out * lean * size + Vector((0, 0, size * (1.0 - 0.35 * lean)))
        w = side * wide * tall * 0.5
        n = (Vector((0, 0, 1)) + out * 0.35).normalized()
        tone = light + random.uniform(-0.05, 0.2)
        facing(c, [foot - w, foot + w, mid + w * 0.8, mid - w * 0.8], tone, band, n)
        facing(c, [mid - w * 0.8, mid + w * 0.8, end], tone + 0.5, band, n)


def path(c, line, wide, tone, stones=(), every=0.62):
    """A trodden way through the field along [line], with ragged edges, and flat [stones] in it."""
    pts = [Vector((*p, 0)) for p in line]
    steps = []
    for i in range(len(pts) - 1):
        a, b, d, e = pts[max(i - 1, 0)], pts[i], pts[i + 1], pts[min(i + 2, len(pts) - 1)]
        for k in range(7):
            t = k / 7
            steps.append(0.5 * (2 * b + (d - a) * t + (2 * a - 5 * b + 4 * d - e) * t * t + (3 * b - a - 3 * d + e) * t**3))
    steps.append(pts[-1])
    rims = []
    for i, p in enumerate(steps):
        way = (steps[min(i + 1, len(steps) - 1)] - steps[max(i - 1, 0)]).normalized()
        side = Vector((way.y, -way.x, 0))
        # It fades out at both ends.
        w = wide / 2 * min(1, 0.25 + i / 4, 0.25 + (len(steps) - 1 - i) / 4)
        rims.append([p + side * s * w * random.uniform(0.75, 1.25) + Vector((0, 0, c.land.ground(p.x, p.y) + 0.010)) for s in (-1, 1)])
    for (a, b), (d, e) in zip(rims, rims[1:]):
        c.ink([a, d, e, b] if (d - a).cross(e - a).z > 0 else [b, e, d, a], tone, Vector((0, 0, 1)))
    if not stones:
        return
    gone = 0.0
    for p, q in zip(steps, steps[1:]):
        gone += (q - p).length
        if gone < every:
            continue
        gone = 0.0
        r, turn = wide * random.uniform(0.25, 0.34), random.uniform(0, 6)
        x, y = p.x + random.uniform(-0.08, 0.08), p.y + random.uniform(-0.08, 0.08)
        z = c.land.ground(x, y) + 0.035
        ring = [Vector((x + math.cos(turn + k * math.pi / 3) * r * random.uniform(0.8, 1.1), y + math.sin(turn + k * math.pi / 3) * r * random.uniform(0.8, 1.1), z)) for k in range(6)]
        c.ink(ring, random.choice(stones), Vector((0, 0, 1)))


def heliconia(c, x, y, tall):
    """Leaves as long as an arm, and between them red beaks one above the other."""
    shade(c, x, y, tall * 0.5)
    rosette(c, x, y, tall, 8, 0.13, (0.75, 1.45), "third", 0.28)
    for i in range(3):
        t = random.uniform(0, 6)
        foot = Vector((x + math.cos(t) * 0.12, y + math.sin(t) * 0.12, c.land.ground(x, y)))
        top = foot + Vector((math.cos(t) * 0.18, math.sin(t) * 0.18, tall * random.uniform(0.62, 0.85)))
        stalk(c, foot, top, 0.014, "stem")
        side = Vector((-y, x, 0)).normalized()
        for k in range(4):
            at = foot.lerp(top, 0.62 + 0.12 * k)
            s = side * (1 if k % 2 else -1)
            c.ink([at, at + s * 0.17 + Vector((0, 0, 0.09)), at + Vector((0, 0, 0.07))][:: 1 if k % 2 else -1], "hibiscus" if k % 3 else "orange", (Vector((-x, -y, 0)).normalized() + Vector((0, 0, 0.7))).normalized())


def along_sides(c, sides, count, tall, band, wide=0.12):
    """Long grass that no scythe reaches, at the foot of what the field ends with."""
    for k in sides:
        a, b = SIDES_[k]
        n = round(count * math.dist(a, b) / 30)
        for i in range(n):
            t = (i + random.random()) / n
            x, y = a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t
            inward = 1 - (0.75 + abs(random.gauss(0, 0.45))) / math.hypot(x, y)
            clump(c, x * inward, y * inward, random.uniform(0.6, 1.1) * tall, 8, band, wide, 0.22)


def rowboat(c, x, y, turn, colour, inside):
    """An old boat, pulled up on the grass and full of flowers."""
    way, z = Vector((math.cos(turn), math.sin(turn), 0)), c.land.ground(x, y)
    side = Vector((-way.y, way.x, 0))
    foot = Vector((x, y, z))
    shade(c, x, y, 1.0)
    ribs = []
    for i in range(9):
        t = i / 8 * 2 - 1
        half = 0.52 * max(1 - abs(t) ** 2.6, 0.04)
        high = 0.42 + 0.20 * t * t
        ribs.append([foot + way * t * 1.45 + side * half * s * w + Vector((0, 0, high * h)) for s, w, h in ((-1, 1, 1), (-1, 0.55, 0.12), (1, 0.55, 0.12), (1, 1, 1))])
    for a, b in zip(ribs, ribs[1:]):
        for k in range(3):
            q = [a[k], b[k], b[k + 1], a[k + 1]]
            n = (q[1] - q[0]).cross(q[2] - q[0]).normalized()
            out = (sum(q, Vector()) / 4 - foot - Vector((0, 0, 0.4)))
            out.z = min(out.z, 0)
            q, n = (q, n) if n.dot(out) > 0 else (q[::-1], -n)
            c.ink(q, colour, (n + Vector((0, 0, 0.3))).normalized())
            c.ink([p + Vector((0, 0, 0.005)) for p in q[::-1]], inside, (-n + Vector((0, 0, 0.4))).normalized())
        for k in (0, 3):
            u = Vector((0, 0, 0.05))
            q = [a[k], b[k], b[k] + u, a[k] + u]
            for r in (q, q[::-1]):
                c.ink(r, "white", Vector((0, 0, 1)))


# ---------------------------------------------------------------- the six places


def toulon(c):
    """Limestone and the sea. Nothing here loses its leaves: the same garden is played in April and in December."""
    trees(c, (12, 27, (("stone pine", 3.6), ("stone pine", 3.0))), (48, 24, (("olive", 1.6), ("olive", 1.4), ("olive", 1.7))), (75, 30, (("olive", 1.7), ("olive", 1.5))),
          (112, 25, (("stone pine", 3.3),)), (222, 26, (("stone pine", 3.7), ("stone pine", 2.9))), (247, 21, tuple(("cypress", s) for s in (2.7, 3.1, 2.8, 3.2))),
          (290, 25, (("olive", 1.6), ("olive", 1.8), ("olive", 1.5))), (318, 24, (("cypress", 3.0), ("cypress", 3.4))), (338, 32, (("olive", 1.7), ("olive", 1.6))))
    shrubs(c, about(16, 19, 30, (178, 60)), size=(0.4, 0.9))
    copses(c, 6, ("olive", "stone pine"), ((178, 62),))
    house(c, 330, 38, 5.2, 3.2, 2.6, "render", "clay", 14, 0.32, "blue")
    house(c, 63, 42, 4.2, 3.0, 2.3, "ochre", "clay", -20, 0.32, "blue")
    boat(c, 163, 43, 1.3)
    boat(c, 196, 52, 1.2)
    bloom(c, 34, (4, lambda x, y: spike(c, x, y, random.uniform(0.32, 0.5), "lavender")), (3, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.38), "white", "yellow", 7, 0.034, 0.018)),
          (3, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.36), "yellow", "ochre", 6, 0.03, 0.022)))


def edinburgh(c):
    """Stone dykes, sheep, a crag over the town, and the Firth of Forth."""
    trees(c, (52, 26, (("rowan", 2.2), ("rowan", 1.8))), (105, 27, (("oak", 3.0), ("rowan", 1.9))), (140, 31, (("scots pine", 3.4), ("scots pine", 3.8), ("scots pine", 3.1))), (205, 27, (("rowan", 2.3),)),
          (228, 32, (("scots pine", 3.6), ("scots pine", 3.2))), (255, 25, (("oak", 2.9), ("oak", 2.2))), (300, 25, (("rowan", 2.0), ("rowan", 2.4))))
    # Gorse, in flower at any time of the year.
    shrubs(c, about(18, 20, 33, (355, 55)), size=(0.5, 1.0))
    copses(c, 7, ("oak", "scots pine"), ((355, 58),))
    for where, r in ((166, 23), (170, 25), (174, 22.5), (181, 26), (187, 24), (120, 25), (124, 23), (270, 28), (276, 30)):
        sheep(c, where, r)
    house(c, 158, 40, 5.0, 2.8, 2.2, "harling", "slate", 10, 0.5, "dark", True)
    house(c, 32, 40, 4.4, 2.6, 2.1, "harling", "slate", -12, 0.5, "dark", True)
    bloom(c, 32, (4, lambda x, y: spike(c, x, y, random.uniform(0.18, 0.3), "heather", 0.6, 0.016)), (3, lambda x, y: flower(c, x, y, random.uniform(0.25, 0.42), "bluebell", "white", 5, 0.024, 0.02)),
          (3, lambda x, y: flower(c, x, y, random.uniform(0.3, 0.5), "yellow", "ochre", 8, 0.024, 0.012)))


def tromso(c):
    """Midnight sun over the fjord. The mountains still wear snow in June, and the birches have just turned green."""
    trees(c, (75, 23, (("birch", 2.0), ("birch", 1.7), ("birch", 2.2))), (98, 29, (("birch", 2.2), ("birch", 1.9))), (130, 24, (("birch", 2.1), ("birch", 1.6))), (165, 28, (("birch", 2.3), ("birch", 2.0), ("birch", 1.7))),
          (200, 23, (("birch", 1.9), ("birch", 2.2))), (232, 27, (("birch", 2.2), ("birch", 1.8), ("birch", 2.0))), (262, 23, (("birch", 1.8), ("birch", 2.1))), (287, 28, (("birch", 1.8),)))
    shrubs(c, about(20, 18.5, 30, (0, 62)), size=(0.35, 0.8))
    copses(c, 9, ("birch",), ((0, 68),), (1.2, 2.0))
    house(c, 312, 31, 3.6, 2.4, 1.6, "red", "turf", 25, 0.45, "white")
    house(c, 321, 30, 2.6, 2.0, 1.4, "red", "slate", 10, 0.5, "white")
    house(c, 50, 33, 3.8, 2.5, 1.8, "yellow wall", "slate", -20, 0.5, "white")
    boat(c, 12, 44, 0.9, "sail", "red")
    bloom(c, 36, (4, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.4), "yellow", "ochre", 5, 0.026, 0.026)), (3, lambda x, y: flower(c, x, y, random.uniform(0.3, 0.5), "cranesbill", "white", 5, 0.032, 0.028)),
          (3, lambda x, y: flower(c, x, y, random.uniform(0.15, 0.3), "white", "yellow", 8, 0.026, 0.012)))
    # All of this stays lower than the fence, for the sun of midnight stands on the water behind that.
    path(c, ((2.6, 7.9), (2.4, 10.0), (4.6, 12.4), (6.6, 14.6), (7.0, 17.0), (5.4, 20.5), (4.4, 24.0)), 0.85, "earth", ("granite", "granite dark"), 0.8)
    stones = [(-5.4, 13.6, 0.42), (-6.3, 13.9, 0.24), (9.8, 12.6, 0.46), (10.7, 12.2, 0.27), (13.9, 4.0, 0.85), (14.6, 5.3, 0.5), (13.2, 3.2, 0.34), (13.2, -9.2, 0.75), (12.3, -10.0, 0.4), (3.6, -12.6, 0.62), (4.7, -12.9, 0.34),
              (-8.2, -11.9, 0.78), (-9.4, -11.6, 0.42), (-13.1, -2.2, 0.74), (-13.4, -3.6, 0.44), (-12.4, 8.2, 0.55), (-12.8, 9.2, 0.3), (1.2, 13.4, 0.22)]
    for x, y, r in stones:
        boulder(c, x, y, r, ("granite", "granite dark", "granite pale"), "moss", 0.7)
    for x, y, r in stones:
        for _ in range(5):
            t = random.uniform(0, 6)
            clump(c, x + math.cos(t) * r * 1.35, y + math.sin(t) * r * 1.35, random.uniform(0.24, 0.42), 7, "bush", 0.13, 0.14)
    along_sides(c, (0, 1), 16, 0.4, "bush")
    along_sides(c, (2, 3, 4, 5), 14, 0.7, "bush")
    # Dwarf birch and crowberry, and fireweed where something once burned.
    for x, y, s in ((14.2, 9.4, 0.7), (13.0, 10.6, 0.5), (14.4, -1.6, 0.8), (13.6, -2.8, 0.55), (8.6, -12.6, 0.75), (9.8, -12.2, 0.55), (-2.8, -12.4, 0.7), (-13.6, 2.8, 0.75), (-12.9, 1.8, 0.5), (-13.2, -8.2, 0.8), (-12.0, -9.4, 0.5)):
        shade(c, x, y, s)
        shrubs(c, [(math.degrees(math.atan2(x, y)), math.hypot(x, y))], band="second", size=(s, s * 1.05), tall=0.85, sprays=55)
    for cx, cy, n in ((12.6, 7.4, 26), (11.8, -6.2, 24), (0.6, -12.2, 26), (-11.9, -5.8, 26), (-11.6, 5.4, 20), (6.6, -11.9, 18)):
        for _ in range(n):
            x, y = cx + random.gauss(0, 0.6), cy + random.gauss(0, 0.45)
            spike(c, x, y, random.uniform(0.55, 0.95), "fireweed", 0.45, 0.035)
    for _ in range(9):
        cx, cy = about_square(1, 8.4, 13.5)[0]
        for _ in range(16):
            flower(c, cx + random.gauss(0, 0.7), cy + random.gauss(0, 0.5), random.uniform(0.22, 0.42), "yellow", "ochre", 4, 0.045, 0.045)
    rowboat(c, -9.6, 11.6, 0.5, "red", "wood")


def about_square(count, near, far):
    """[count] places around the plot, whose square they keep clear of."""
    out = []
    while len(out) < count:
        x, y = random.uniform(-far, far), random.uniform(-far, far)
        if max(abs(x), abs(y)) > near and math.hypot(x, y) < far + 1:
            out.append((x, y))
    return out


def quito(c):
    """High fields under two volcanoes, walls of earth, agaves, and the gum trees that somebody once brought along."""
    trees(c, (22, 28, tuple(("blue gum", s) for s in (3.7, 4.0, 3.5))), (70, 25, (("oak", 1.8),)), (118, 31, tuple(("blue gum", s) for s in (3.6, 3.9, 3.4, 3.8))), (205, 28, tuple(("blue gum", s) for s in (3.9, 3.6, 4.1))),
          (238, 24, (("oak", 1.9), ("oak", 1.5))), (305, 30, tuple(("blue gum", s) for s in (3.6, 3.9, 3.7))), (345, 26, (("oak", 1.9),)))
    for (x, y) in ((-12, 15.4), (-9.3, 15.5), (-3.5, 15.8), (1.4, 16.0), (10.3, 15.2), (13.7, 14.6), (15.1, 11.5), (15.4, 6.3), (15.6, 1.4), (15.6, -7.4), (14.6, -12.2), (9.7, -13.7), (4.2, -13.8), (-1.7, -13.4), (-7.3, -13.3), (-13.2, -13.1), (-14.9, -9), (-14.5, -3.2), (-14.1, 3.4), (-13.6, 9.2)):
        rosette(c, x + random.uniform(-0.4, 0.4), y + random.uniform(-0.3, 0.3), random.uniform(0.75, 1.15), 17, 0.085, (0.25, 1.35), "third", 0.06)
    # Every few years one of them flowers, as high as a house.
    for x, y in ((13.7, 14.6), (-7.3, -13.3), (-14.1, 3.4)):
        foot = Vector((x, y, FLOOR))
        c.trunk(foot, foot + Vector((0.1, 0.1, 4.2)), 0.05, 0)
        for i in range(9):
            t, z = i * 2.4, 2.3 + 0.21 * i
            at = foot + Vector((math.cos(t), math.sin(t), 0)) * (0.62 - 0.05 * i) + Vector((0.05, 0.05, z + 0.12))
            c.crown(at, [(at, Vector((0.2, 0.2, 0.09)))], "bush", 6, 0.12, 2, 5)
    shrubs(c, about(14, 20, 32), size=(0.4, 0.9))
    copses(c, 8, ("blue gum", "oak"))
    house(c, 52, 34, 4.6, 3.0, 2.1, "white", "clay", -15, 0.38, "blue")
    house(c, 160, 36, 5.0, 3.0, 2.1, "white", "clay", 12, 0.38, "green")
    house(c, 330, 40, 4.4, 2.8, 2.0, "ochre", "clay", 20, 0.38, "blue")
    bloom(c, 34, (5, lambda x, y: spike(c, x, y, random.uniform(0.35, 0.6), "lupin", 0.5, 0.03)), (3, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.4), "yellow", "ochre", 7, 0.03, 0.018)),
          (2, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.4), "orange", "red", 6, 0.03, 0.022)))


def rio(c):
    """Forest down to the bay, bare domes of granite, palms and bananas. High summer."""
    trees(c, (15, 25, (("mango", 2.8), ("jungle", 3.6))), (48, 28, (("jungle", 3.9), ("mango", 2.7))), (92, 33, (("mango", 2.4),)), (222, 26, (("mango", 2.7), ("jungle", 3.4))),
          (272, 33, (("mango", 2.3),)), (302, 26, (("jungle", 3.8), ("mango", 2.9))), (338, 30, (("jungle", 4.0), ("mango", 2.6))))
    for where, r, tall in ((34, 21.5, 5.6), (74, 22, 6.2), (79, 24, 5.0), (108, 23, 6.6), (113, 24.5, 5.4), (134, 24, 5.8), (201, 24, 6.4), (207, 23, 5.2), (240, 21.5, 5.9), (246, 24, 6.8), (290, 22, 5.6), (322, 21, 6.3)):
        palm(c, *spot(where, r), tall)
    for where, r in ((60, 18.8), (63, 19.6), (190, 19.5), (228, 19.2), (232, 18.6), (283, 18.4), (287, 19), (352, 19), (356, 19.8), (25, 19.5)):
        x, y = spot(where, r)
        foot = c.land.ground(x, y)
        c.trunk(Vector((x, y, foot)), Vector((x, y, foot + 1.0)), 0.10, 1)
        rosette(c, x, y, random.uniform(1.5, 2.0), 9, 0.14, (0.5, 1.35), "third", 0.45, 0.95)
    shrubs(c, about(20, 19, 30, (160, 58)), size=(0.6, 1.2), tall=1.2)
    copses(c, 9, ("mango", "jungle"), ((160, 60),))
    house(c, 316, 36, 4.4, 3.0, 2.4, "ochre", "clay", 18, 0.35, "white")
    boat(c, 140, 42, 1.2)
    boat(c, 188, 50, 1.2)
    # Hibiscus in the hedges.
    for (a, b), (kind, high) in zip(SIDES_, c.land.sides):
        if kind == "hedge":
            for _ in range(round(math.dist(a, b) * 1.6)):
                t = random.random()
                x, y = a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t
                home = Vector((-x, -y, 0)).normalized()
                at = Vector((x, y, FLOOR + random.uniform(0.35, 0.95) * high)) + home * 0.50
                blossom(c, at, home, 0.085, "hibiscus")
    bloom(c, 30, (3, lambda x, y: flower(c, x, y, random.uniform(0.25, 0.4), "orange", "yellow", 8, 0.034, 0.014)), (3, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.35), "white", "yellow", 5, 0.034, 0.028)),
          (3, lambda x, y: flower(c, x, y, random.uniform(0.25, 0.45), "pink", "yellow", 5, 0.036, 0.030)))
    # A way to the gap in the hedge, and beds of large leaves along it and before the hedges: nothing higher than the eyes.
    path(c, ((2.6, 7.9), (3.4, 10.2), (5.6, 12.6), (6.4, 15.0), (6.9, 17.3), (8.6, 20.5), (7.6, 24.0)), 0.95, "earth", ("granite", "granite dark"))
    for x, y, tall in ((-9.6, 13.4, 1.35), (-10.7, 12.6, 1.1), (-8.5, 14.2, 1.2), (8.9, 14.3, 1.3), (9.9, 13.6, 1.05), (13.9, 9.6, 1.3), (14.4, 8.3, 1.1), (-13.4, -9.6, 1.25), (-12.6, -10.8, 1.05), (13.4, -11.6, 0.95), (-13.6, 3.6, 1.2)):
        heliconia(c, x, y, tall)
    for x, y, r in ((-7.4, 13.0, 0.62), (-6.7, 13.5, 0.36), (8.0, 13.0, 0.44), (14.0, -0.6, 0.80), (14.6, 0.7, 0.45), (-12.9, -4.2, 0.70), (-13.2, -5.4, 0.38), (11.9, -12.4, 0.5), (4.3, -12.9, 0.42), (-12.0, -12.2, 0.46), (4.6, 13.2, 0.30)):
        boulder(c, x, y, r, ("granite", "granite dark", "granite"), "moss")
    along_sides(c, range(6), 24, 0.62, "third", 0.13)
    ferns = [(x + random.gauss(0, 0.9), y + random.gauss(0, 0.7)) for x, y in ((-9.5, 12.4), (-7.0, 12.4), (8.9, 13.2), (13.2, 8.8), (13.3, 0.2), (-12.2, -4.8), (-12.4, -9.8), (12.4, -11.4), (4.4, -12.2), (-12.8, 3.0), (2.2, 12.2), (9.0, 15.0)) for _ in range(4)]
    for x, y in ferns:
        if max(abs(x), abs(y)) > 8.2:
            rosette(c, x, y, random.uniform(0.42, 0.7), 7, 0.10, (0.35, 1.3), "third", 0.5)
    for x, y in ((-11.6, 13.2), (11.6, 13.9), (14.6, 4.6), (15.2, -8.6), (-14.2, -1.0), (-13.8, 8.6), (-3.4, 15.4)):
        shade(c, x, y, 0.8)
        shrubs(c, [(math.degrees(math.atan2(x, y)), math.hypot(x, y))], size=(0.6, 0.85), sprays=70)
        for _ in range(7):
            t = random.uniform(0, 6)
            home = Vector((-x, -y, 0)).normalized()
            blossom(c, Vector((x, y, random.uniform(0.25, 0.8))) + home * random.uniform(0.45, 0.6) + Vector((home.y, -home.x, 0)) * random.uniform(-0.5, 0.5), home, 0.085, random.choice(("pink", "orange", "white")))


def blossom(c, at, way, r, colour):
    """A flower in a hedge, turned to the garden."""
    way = (way + plants.rand_dir() * 0.5).normalized()
    a = way.orthogonal()
    b = way.cross(a)
    for k in range(5):
        t = k * 2 * math.pi / 5
        d, e = a * math.cos(t) + b * math.sin(t), a * math.cos(t + 0.85) + b * math.sin(t + 0.85)
        c.ink([at, at + d * r + way * 0.03, at + (d + e) * 0.62 * r + way * 0.04, at + e * r + way * 0.03], colour, way)


def melbourne(c):
    """The end of a dry summer: gold paddocks, gum trees, a dam with little water, and low blue hills."""
    trees(c, (18, 27, (("gum", 3.5), ("gum", 2.9))), (47, 32, (("gum", 3.8),)), (105, 26, (("gum", 3.3), ("wattle", 1.7))), (140, 30, (("gum", 3.9), ("gum", 3.3))), (178, 25, (("wattle", 1.8), ("gum", 3.2))),
          (212, 29, (("gum", 3.7),)), (240, 25, (("gum", 3.4), ("wattle", 1.6))), (303, 27, (("gum", 3.7), ("gum", 3.1))), (335, 31, (("wattle", 1.9), ("gum", 3.4))))
    # Tussocks of grass.
    for where, r in about(70, 18.5, 30):
        x, y = spot(where, r)
        rosette(c, x, y, random.uniform(0.5, 0.95), 11, 0.03, (0.6, 1.5), "bush", 0.35)
    copses(c, 9, ("gum", "wattle"))
    windpump(c, 356, 27, 6.4)
    house(c, 325, 41, 5.2, 3.4, 2.0, "board", "iron", 15, 0.42, "dark", True)
    for where, r in ((66, 24), (70, 27), (75, 24.5), (82, 28), (150, 23), (155, 25), (262, 24), (268, 27)):
        sheep(c, where, r)
    bloom(c, 22, (4, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.4), "yellow", "ochre", 9, 0.026, 0.010)), (3, lambda x, y: spike(c, x, y, random.uniform(0.4, 0.65), "straw", 0.35, 0.014)),
          (2, lambda x, y: flower(c, x, y, random.uniform(0.2, 0.35), "white", "yellow", 9, 0.024, 0.010)))


from sky import SIDES as SIDES_

LANDS = {
    "toulon": Land(
        fields=["#A79C5E", "#8E9455", "#B39F66", "#7F8A4C", "#A88F5C"], scrub=("#5C6B3C", 0.8), borders="#C2B695", rows=0.12, grow=toulon,
        leaves={"first": ("#1B2E1E", "#46663C", "#5D7A46", 6500, 9, 0.35), "second": ("#253A1C", "#64873C", "#87A050", 8000, 8, 0.22), "third": ("#4A5540", "#96A286", "#B9C0A2", 7000, 9, 0.28),
                "bush": ("#2D3D22", "#6D8049", "#97995C", 8000, 9, 0.35), "far": ("#4C6148", "#7D926A", "#93A07A", 3500, 7, 0.35)},
        barks=("#8A6248", "#7D7365"),
        inks={"stem": "#6F8748", "yellow": "#E6BE34", "ochre": "#CFA468", "white": "#EFEBDD", "lavender": "#7F68B4", "render": "#E4D3AE", "clay": "#B0603F", "blue": "#4F7487", "dark": "#3D3A36", "sail": "#F3EFE4", "hull": "#2F5872"},
        sides=[("wall", 0.80), ("wall", 0.80), ("wall", 0.75), ("wall", 0.55), ("wall", 0.42), ("wall", 0.75)],
        stones=(("#CFC4AA", "#BDB197", "#DBD0B6", "#ADA28A", "#C8BA99"), "#C0B884"),
        top=13.5, base=(2.3, 3.0, 3.9), ribs=0.30, steep=0.72,
        slopes=(((0, "#6F7C48"), (0.10, "#59703F"), (0.24, "#A49C7E")), ((0, "#66764A"), (0.14, "#566C44"), (0.27, "#B5AC93")), ((0, "#5F7149"), (0.30, "#728056"), (0.42, "#B9B09A"), (0.55, "#D8D0BC"))),
        marks=((2, 352, 48, 13.0, "table"), (1, 28, 24, 7.6, "crag"), (1, 318, 22, 6.4, "crag"), (2, 222, 17, 3.7, "table"), (2, 133, 13, 3.1, "dome")),
        water=(178, 52), sea=("#1F6187", "#4F93AC"), shore="#CFC2A2"),
    "edinburgh": Land(
        fields=["#6E8F45", "#7C9A4E", "#5F8340", "#8C9A55", "#A3A062"], scrub=("#57683A", 0.7), borders="#5B6350", grow=edinburgh, mist=0.42, veils=(0.14, 0.30, 0.50),
        leaves={"first": ("#26391C", "#6A8638", "#A59A48", 6500, 13, 0.5), "second": ("#2C4220", "#6F8E45", "#C2582E", 7500, 9, 0.36), "third": ("#1C3029", "#4C6F58", "#66866A", 7500, 9, 0.18),
                "bush": ("#253A1C", "#5D7C38", "#DDB62C", 8500, 9, 0.36), "far": ("#435C48", "#6C8A66", "#8C9A6C", 3500, 7, 0.5)},
        barks=("#94603F", "#77736A"),
        inks={"stem": "#5F7A3E", "yellow": "#E3BC30", "ochre": "#B98A2E", "white": "#EDEBE4", "heather": "#A0568F", "bluebell": "#7C8FD0", "harling": "#D9D3C6", "slate": "#565A60", "dark": "#35343A", "wool": "#E4DDCB"},
        sides=[("wall", 0.55), ("wall", 0.60), ("wall", 0.95), ("wall", 0.95), ("wall", 0.95), ("hedge", 1.2)],
        stones=(("#84827C", "#6F6E6B", "#96928A", "#5F6062", "#7C766C"), "#8E9A6C"),
        top=11.0, base=(2.5, 3.2, 4.3), ribs=0.22, steep=0.85, waves=1.9,
        slopes=(((0, "#6C8B45"), (0.16, "#7B7C48"), (0.24, "#7C5A66")), ((0, "#668448"), (0.30, "#758050"), (0.52, "#7A6A5C"), (0.68, "#6E6A66")), ((0, "#64804E"), (0.24, "#7E7A5A"), (0.34, "#86637A"))),
        marks=((1, 184, 26, 10.6, "crag"), (1, 212, 16, 6.6, "crag"), (2, 235, 34, 5.2, "table"), (2, 20, 20, 4.2, "table"), (2, 338, 24, 3.7, "dome")),
        water=(355, 50), far_shore=0.72, sea=("#3F6478", "#87A3AE"), shore="#8F8A78"),
    "tromso": Land(
        fields=["#6F9A47", "#7FA551", "#648F45"], scrub=("#7C8A52", 0.8), grow=tromso, wall="timber", rails=(0.35, 0.62, 0.90), mist=0.30, veils=(0.10, 0.22, 0.36),
        leaves={"first": ("#38541F", "#8DB34B", "#B5CC66", 9000, 7, 0.6), "second": ("#38502A", "#7E9E54", "#A3B568", 7000, 8, 0.4), "third": ("#2C4632", "#5C8060", "#7C9870", 6000, 8, 0.4),
                "bush": ("#33502A", "#6F9A4C", "#97B062", 8000, 8, 0.5), "far": ("#4E7046", "#83A866", "#9DB878", 3500, 6, 0.6)},
        barks=("#6A5E50", "#DAD6CC"),
        inks={"stem": "#64853F", "yellow": "#F0C822", "ochre": "#C99A2A", "white": "#F2F1EA", "cranesbill": "#A566B0", "red": "#9C3428", "yellow wall": "#D9B25A", "turf": "#73904B", "slate": "#4C525C", "dark": "#34343A", "sail": "#F2F0E8",
              "shade": "#3C5428", "earth": "#6C6844", "granite": "#8B8D8A", "granite dark": "#6A6E70", "granite pale": "#B2B3AC", "moss": "#7C8F4C", "wood": "#8C7A62", "fireweed": "#C24E93"},
        sides=[("fence", 1.0), ("fence", 1.0), ("fence", 1.05), ("fence", 1.05), ("fence", 1.05), ("fence", 1.05)],
        stones=("#6B675F", "#B4AEA2", "#8E9670"),
        cliffs="#6A7075", top=17.0, base=(2.6, 5.2, 6.2), sharp=0.85, waves=3.6, ribs=0.6, steep=0.95,
        slopes=(((0, "#6B8F48"), (0.12, "#5D8046"), (0.20, "#6F7568"), (0.32, "#E9EEF2")), ((0, "#5F8449"), (0.14, "#5C6E54"), (0.20, "#666B6C"), (0.34, "#E6ECF1")), ((0, "#5C7C54"), (0.12, "#63706A"), (0.20, "#6C7479"), (0.30, "#E8EDF2"))),
        marks=((1, 118, 20, 11.5, "peak"), (2, 152, 24, 16.0, "peak"), (1, 184, 17, 11.0, "peak"), (2, 208, 22, 15.0, "peak"), (1, 244, 18, 10.0, "peak"), (2, 82, 18, 7.5, "peak"), (2, 280, 18, 7.4, "peak")),
        water=(0, 58), far_shore=0.58, sea=("#2C5A6E", "#83A9B5"), shore="#9A968A"),
    "quito": Land(
        fields=["#6E9444", "#88A04C", "#5C8840", "#B1A35C", "#7E6A48", "#97AA56"], scrub=("#5F7A40", 0.5), borders="#4B6636", rows=0.12, grow=quito, wall="earthen", mist=0.26, veils=(0.10, 0.22, 0.34),
        leaves={"first": ("#27403A", "#6E9480", "#9DB59A", 8000, 13, 0.16), "second": ("#2A4420", "#6C9040", "#94A850", 7000, 10, 0.4), "third": ("#3E5F58", "#86A898", "#B4C8AE", 2500, 26, 0.12),
                "bush": ("#2C4620", "#6E9440", "#C9B23C", 8000, 9, 0.4), "far": ("#446452", "#76967C", "#8CA680", 3500, 8, 0.25)},
        barks=("#7C7A52", "#B9A78E"),
        inks={"stem": "#5F8440", "yellow": "#EDC52C", "ochre": "#D0A45E", "white": "#F0EADB", "lupin": "#5D5CC0", "orange": "#E07F2A", "red": "#B23A26", "clay": "#A95B3C", "blue": "#3F6C93", "green": "#4C7A56", "dark": "#38332E"},
        sides=[("wall", 0.95), ("wall", 0.95), ("wall", 0.95), ("wall", 0.90), ("wall", 0.90), ("wall", 0.95)],
        stones=("#8C6444", "#C39A6C", "#A85C3E"),
        top=17.5, base=(3.0, 4.6, 5.0), waves=2.8, ribs=0.36, steep=0.9,
        slopes=(((0, "#6D9444"), (0.08, "#8CA04E"), (0.13, "#5F8640"), (0.20, "#7E9A50")), ((0, "#66904A"), (0.12, "#8C9C54"), (0.20, "#5C7F48"), (0.27, "#77864F")), ((0, "#5F8350"), (0.25, "#7C8458"), (0.36, "#6E6458"), (0.50, "#7C706A"), (0.56, "#F0F3F6"))),
        marks=((2, 172, 40, 18.4, "volcano"), (2, 14, 34, 15.0, "volcano"), (1, 212, 26, 7.0, "table"), (1, 335, 24, 6.8, "table"))),
    "rio": Land(
        fields=["#5E8C3A", "#73994A", "#4F7D36"], scrub=("#3F6A30", 0.9), grow=rio, wall="timber", rails=(0.5, 0.92), mist=0.26, veils=(0.08, 0.20, 0.32),
        leaves={"first": ("#16301A", "#3F7434", "#6A9440", 6500, 13, 0.34), "second": ("#1D3A1A", "#548A36", "#8FAF48", 7000, 11, 0.45), "third": ("#2A5220", "#74AC40", "#B2C95A", 1600, 34, 0.12),
                "bush": ("#173318", "#458038", "#74A044", 7500, 12, 0.42), "far": ("#2F5636", "#5C8A50", "#789C58", 3500, 8, 0.5)},
        barks=("#6B5C4A", "#A39882"),
        inks={"stem": "#4F8038", "yellow": "#F2C42C", "white": "#F4F0E4", "orange": "#EC7A28", "pink": "#E0609A", "hibiscus": "#D8283A", "ochre": "#E0AE5E", "clay": "#B65C3A", "dark": "#35332F", "sail": "#F6F2E8", "hull": "#B4442E",
              "shade": "#34501F", "earth": "#76683F", "granite": "#8A857C", "granite dark": "#67645E", "moss": "#5F7F38"},
        sides=[("hedge", 1.25), ("hedge", 1.25), ("hedge", 1.15), ("fence", 0.95), ("fence", 0.95), ("hedge", 1.15)],
        stones=("#5F4A38", "#A08464", "#7E8A5A"),
        top=15.0, base=(3.4, 4.0, 4.4), waves=2.6, ribs=0.24, steep=0.62,
        slopes=(((0, "#3F7434"), (0.10, "#356A30"), (0.2, "#4C7F3A")), ((0, "#3B6E36"), (0.24, "#3F7238"), (0.36, "#756F66"), (0.60, "#8F887C")), ((0, "#3C6C3C"), (0.42, "#467443"), (0.56, "#8A8276"), (0.75, "#938A7E"))),
        marks=((1, 160, 6.6, 13.6, "loaf"), (1, 147, 10, 5.6, "dome"), (2, 176, 14, 5.0, "dome"), (2, 345, 26, 13.6, "crag"), (2, 22, 20, 10.0, "dome"), (1, 318, 17, 8.4, "dome"), (2, 205, 15, 9.2, "dome"), (1, 220, 12, 6.8, "dome")),
        water=(160, 50), sea=("#1D6B7C", "#5FA3A6"), shore="#E2D2AC"),
    "melbourne": Land(
        fields=["#C9AC66", "#BFA25C", "#D2B873", "#B0985A"], scrub=("#9C8650", 0.7), grow=melbourne, wall="timber", rails=(0.45, 0.9), mist=0.24, veils=(0.16, 0.40, 0.62), roll=1.8,
        leaves={"first": ("#38442E", "#87946A", "#B0A878", 7500, 14, 0.15), "second": ("#38442E", "#87946A", "#B0A878", 7000, 12, 0.2), "third": ("#33462C", "#6F8450", "#929A60", 7500, 7, 0.3),
                "bush": ("#7A6840", "#CDB678", "#E4D09A", 4500, 26, 0.10), "far": ("#5F6B54", "#8B966F", "#A29F78", 3500, 8, 0.2)},
        barks=("#5E4E42", "#C6B8A4"),
        inks={"stem": "#9C9350", "yellow": "#E3BB3A", "ochre": "#B98A34", "white": "#EFEADC", "straw": "#D9C288", "board": "#E2DAC6", "iron": "#A3ABAC", "steel": "#8D9698", "pale": "#C3CACB", "red": "#A8442E", "dark": "#3A3733", "wool": "#D8CDB2"},
        sides=[("fence", 1.0), ("fence", 1.0), ("fence", 1.05), ("fence", 1.05), ("fence", 1.05), ("fence", 1.05)],
        stones=("#6E685E", "#ACA497", "#8B8A74"),
        top=8.0, base=(1.6, 2.6, 3.9), waves=1.5, ribs=0.12, steep=0.9,
        slopes=(((0, "#C2A864"), (0.12, "#A89A5E"), (0.19, "#7C8558")), ((0, "#9C9660"), (0.16, "#6F7F5C"), (0.3, "#66785C")), ((0, "#74845F"), (0.2, "#647A66"), (0.4, "#5F7668"))),
        marks=((2, 40, 44, 5.8, "table"), (2, 332, 26, 7.4, "dome"), (2, 190, 50, 4.8, "table"))),
}
