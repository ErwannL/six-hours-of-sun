"""What the father left behind the house: a heap in which nobody sees anything, until the sun of one hour puts it together.

Before the end wall of the house stand his chair, his hat, his can, his jacket and so on, each on its own and at its own
distance. In the morning, at sixhours.HIS_HOUR, their shadows join on the wall and are a man who waters. In the afternoon, at
sixhours.HER_HOUR, others of them are a woman on a chair. Nothing is drawn: every piece is put where the true sun of that
hour throws it into its place. What belongs to one of the two misses the wall at the hour of the other, because the wall is
only 2.5 m wide. Both are in the middle of the wall and their things a metre or more before it, his all to the right and hers
to the left: so nothing stands between them and the player. core/HisShadow.kt has the ground they stand on.

(0, 0, 0) is the foot of the wall, in its middle, and the player looks north from about 4 m away.

python3 heap.py       his_things.glb, and both shapes as the tests want them (a few minutes)
python3 heap.py FILE  only draws both shadows, before and after their hours: red is missing, blue is too much
"""
import math
import os
import random
import sys

import bpy
import numpy as np
from mathutils import Matrix, Vector
from mathutils.geometry import delaunay_2d_cdt

import figures
from figures import Frame, HER_FACE, curve, limb, melted, outline, oval
from kit import *
from mathutils import noise

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../app/src/main/assets/models")
WANTED = os.path.join(HERE, "../app/src/test/resources")

# The same place, day and hours as in core/HisShadow.kt.
LATITUDE, DAY = 43.1, 329
HIS_HOUR, HER_HOUR = 8.75, 15.25
WALL, HIGH = 2.5, 2.1


def sun(hour):
    """Towards the sun: east, north and up, as core/Sun.kt has it."""
    lat, h = math.radians(LATITUDE), (hour - 12) * math.pi / 12
    dec = math.asin(math.sin(math.radians(-23.44)) * math.cos(2 * math.pi * (DAY + 10) / 365.25))
    south = math.sin(lat) * math.cos(dec) * math.cos(h) - math.cos(lat) * math.sin(dec)
    return Vector((-math.cos(dec) * math.sin(h), -south, math.sin(lat) * math.sin(dec) + math.cos(lat) * math.cos(dec) * math.cos(h)))


def slopes(hour):
    """How far a shadow goes to the west, and how far down, on each metre towards the wall."""
    s = sun(hour)
    return s.x / -s.y, s.z / -s.y


ASIDE, DOWN = slopes(HIS_HOUR)


class Before:
    """Finds the place, [far] metres before the wall, whose shadow is at (u, v) on it: in his hour, or in hers."""

    def __init__(self, far, his):
        self.far, self.way = far, 1 if his else -1
        # A thing that is turned like this shows its side to that sun.
        self.turn = math.radians(45) * self.way
        self.ahead = Vector((math.cos(self.turn), math.sin(self.turn), 0))
        # One metre of it is so much on the wall, because the sun comes from the side.
        self.wide = self.ahead.x + self.way * ASIDE * self.ahead.y

    def __call__(self, u, v):
        return Vector((u + self.way * ASIDE * self.far, -self.far, v + DOWN * self.far))

    def spin(self, tip=0):
        return Matrix.Rotation(self.turn, 3, "Z") @ Matrix.Rotation(math.radians(tip), 3, "Y")


def his(far):
    return Before(far, True)


def hers(far):
    return Before(far, False)


# ---------------------------------------------------------------- the two, as they should be

DOTS = 200
GRID = figures.grid(3.0, HIGH, -1.5, 0, DOTS)
HE_STANDS, SHE_SITS = -0.50, 0.12
# She is drawn a fifth larger than life: somebody who sits is small on a wall.
LARGE, LAP = 1.2, 0.50


def man(p):
    return figures.man(p - (HE_STANDS, 0), **{**figures.FATHER[8], "tip": 25})


HER_TRUNK = [(-0.040, 0.390), (-0.100, 0.345), (-0.140, 0.255), (-0.146, 0.12), (-0.130, 0.00), (-0.150, -0.10), (0.14, -0.10), (0.125, 0.0), (0.145, 0.07), (0.172, 0.140), (0.140, 0.220), (0.092, 0.285), (0.052, 0.325)]
HER_SKIRT = [(-0.13, 0.03), (0.05, 0.095), (0.30, 0.085), (0.415, 0.05), (0.455, -0.03), (0.465, -0.20), (0.505, -0.415), (0.30, -0.425), (0.215, -0.38), (0.185, -0.13), (-0.02, -0.10), (-0.14, -0.10)]
HER_ARM = ((0.005, 0.26, 0.058), (0.115, 0.095, 0.046), (0.325, 0.235, 0.030))
HER_TOMATO = (0.402, 0.352, 0.054)


def body(p):
    """The places on the wall as places on her: how far ahead of her hip, and how far above it."""
    q = np.empty_like(p)
    q[..., 0], q[..., 1] = (SHE_SITS - p[..., 0]) / LARGE, p[..., 1] / LARGE - LAP
    return q


def her_parts(p):
    """She sits, looks to the left at a tomato in her hand, and has her hair in a knot. The chair is not drawn."""
    q = body(p)
    back = Frame((0, 0), 4)
    trunk = back.shape(q, HER_TRUNK)
    head = Frame(back(0.070, 0.480), 5, 0.250)
    trunk = melted(trunk, limb(q, (*back(0, 0.30), 0.066), (*head(-0.06, -0.10), 0.046)), 0.05)
    skull = np.minimum(head.shape(q, HER_FACE), oval(q, *head(-0.05, 0.22), 0.096, 0.093))
    knot = oval(q, *head(-0.60, 0.20), 0.062, 0.060)
    skirt = outline(q, curve(HER_SKIRT))
    feet = limb(q, (0.34, -0.462, 0.034), (0.50, -0.474, 0.024))
    arm = limb(q, *HER_ARM)
    fruit = np.minimum(oval(q, *HER_TOMATO, HER_TOMATO[2] * 0.95), limb(q, (0.345, 0.270, 0.032), (0.385, 0.290, 0.030), (0.428, 0.312, 0.012)))
    return [part * LARGE for part in (trunk, skull, knot, skirt, feet, arm, fruit)]


def woman(p):
    return np.minimum.reduce(her_parts(p))


def edge(shape, every=8):
    """The line around a shape on GRID, as points (u, v)."""
    m = np.pad(shape, 1)
    i = int(np.argmax(m.any(1)))
    start = at = (i, int(np.argmax(m[i])))
    ring = [(0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1)]
    back, line = 4, []
    while True:
        line.append((GRID[0, 0, 0] + (at[1] - 1) / DOTS, GRID[0, 0, 1] - (at[0] - 1) / DOTS))
        for k in range(1, 9):
            turn = (back + k) % 8
            to = (at[0] + ring[turn][0], at[1] + ring[turn][1])
            if m[to]:
                at, back = to, (turn + 4) % 8
                break
        if at == start or len(line) > 20000:
            return line[::every][::-1]


# ---------------------------------------------------------------- paints and pieces


def weave(light, dark, name, threads=420, worn="#FFFFFF"):
    """Coarse cloth: threads both ways, spots, and folds that have faded."""
    p = Paint(name)
    split = p.node("ShaderNodeSeparateXYZ")
    p.put(split.inputs[0], p.at)
    lines = [p.math("ABSOLUTE", p.math("SINE", p.math("MULTIPLY", split.outputs[i], threads))) for i in (0, 2)]
    cloth = p.math("MULTIPLY", p.math("ADD", *lines), 0.5)
    spots = p.noise(7, 6, 0.65)
    base = p.mix(p.ramp(spots, (0.32, "#000000"), (0.68, "#FFFFFF")), dark, light)
    base = p.mix(0.35, base, p.ramp(cloth, (0.1, "#A8A8A8"), (0.7, "#FFFFFF")), "MULTIPLY")
    base = p.mix(p.math("MULTIPLY", p.ramp(p.noise(2.5, 5), (0.55, "#000000"), (0.8, "#FFFFFF")), 0.35), base, worn)
    return p.done(base, 0.95, p.math("ADD", cloth, p.math("MULTIPLY", spots, 0.8)), 0.004)


def stake(p, top, foot, mat, r=0.013):
    """A bean pole from the ground up to [top]. Its shadow goes down to [foot] on the wall, inside of somebody."""
    a, b = p(*top), p(*foot)
    b.z = 0
    middle = a.lerp(b, 0.5) + p.ahead * random.uniform(-0.006, 0.006)
    return tube([b, middle, a], [r, r * 0.95, r * 0.85], mat, 7)


def board(p, top, foot, wide, narrow, mat, thick=0.024):
    """An old board whose broad side looks at the sun."""
    side = Vector((-p.ahead.y, p.ahead.x, 0))
    v = []
    for at, w in ((p(*top), wide), (p(*foot), narrow)):
        for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            out = a * w / 2 / p.wide
            v.append(at + p.ahead * out + side * (b * thick / 2) - Vector((0, 0, DOWN * out * p.ahead.y)))
    low = [i for i in range(4) if v[4 + i].z < 0]
    # Cut off at the ground.
    for i in low:
        t = v[i].z / (v[i].z - v[4 + i].z)
        v[4 + i] = v[i].lerp(v[4 + i], t)
    ob = solid(v, [(0, 1, 2, 3), (7, 6, 5, 4), (4, 5, 1, 0), (5, 6, 2, 1), (6, 7, 3, 2), (7, 4, 0, 3)], mat)
    return ob


def filled(p, shape, thick, mat, seed=0, step=0.065, leans=(0, 0)):
    """Something soft and full, whose shadow is [shape]: a sack, or a jacket on its hook. It [leans] to the sun, by so much for each metre to the east, and up."""
    line = curve(edge(shape), 2)
    low, high = line.min(0), line.max(0)
    inner = np.stack(np.meshgrid(np.arange(low[0], high[0], step), np.arange(low[1], high[1], step)), -1).reshape(-1, 2)
    inner = inner[outline(inner, line) < -step * 0.45]
    v, _, f, *_ = delaunay_2d_cdt([Vector(q) for q in (*line, *inner)], [(i, (i + 1) % len(line)) for i in range(len(line))], [], 1, 1e-6)
    v = np.array([tuple(q) for q in v])
    deep = np.maximum(-outline(v, line), 0)
    middle = v.mean(0)
    side = Vector((-p.ahead.y, p.ahead.x, 0))
    out = []
    for s in (1, -1):
        for (u, z), d in zip(v, deep):
            w = (u - middle[0]) / p.wide
            fold = 1 + 0.45 * noise.noise(Vector((u * 11, z * 3.5, seed + s)))
            x = min(d / (thick * 2.2), 1)
            full = s * thick * math.sqrt(1 - (1 - x) ** 2) * fold if d > 1e-4 else 0
            tilt = (u - middle[0]) * leans[0] + (z - low[1]) * leans[1]
            out.append(p(middle[0], z) + p.ahead * w + side * full + Vector((0, 0, -DOWN * w * p.ahead.y)) + Vector((p.way * ASIDE, -1, DOWN)) * tilt)
    n = len(v)
    return solid(out, [tuple(reversed(t)) for t in f] + [tuple(n + i for i in t) for t in f], mat, smooth=True)


def crate(at, size, turn, mat, gap=0.012):
    """A fruit crate of slats, standing at [at] with its bottom to the sky."""
    w, d, h = size
    spin = Matrix.Rotation(math.radians(turn), 3, "Z")
    parts = [box((0.035, 0.035, h - 0.02), (x * (w / 2 - 0.03), y * (d / 2 - 0.03), h / 2), mat) for x in (-1, 1) for y in (-1, 1)]
    rows = max(2, round(h / 0.11))
    each = h / rows
    for i in range(rows):
        for s in (-1, 1):
            parts.append(box((w, 0.012, each - gap), (0, s * (d / 2 - 0.006), each * (i + 0.5)), mat))
            parts.append(box((0.012, d - 0.026, each - gap), (s * (w / 2 - 0.006), 0, each * (i + 0.5)), mat))
    lanes = max(3, round(d / 0.1))
    for i in range(lanes):
        parts.append(box((w, d / lanes - gap, 0.012), (0, d * ((i + 0.5) / lanes - 0.5), h - 0.006), mat))
    for ob in parts:
        ob.matrix_world = Matrix.Translation(at) @ spin.to_4x4() @ ob.matrix_world
    return parts


HAT = [(0, 0.012), (0.09, 0.008), (0.140, -0.012), (0.147, -0.010), (0.145, -0.004), (0.080, 0.020), (0.077, 0.050), (0.072, 0.088), (0.055, 0.108), (0.030, 0.100), (0, 0.098)]


def chair_parts(leg, straw):
    """The father's chair, plainer than things.chair: here it stands far from the eyes."""
    parts = []
    for s in (-1, 1):
        parts.append(tube([(s * 0.2, -0.19, 0), (s * 0.2, -0.19, 0.22), (s * 0.2, -0.19, 0.46)], [0.015, 0.019, 0.02], leg, 8))
        parts.append(tube([(s * 0.185, 0.2, 0), (s * 0.18, 0.185, 0.44), (s * 0.18, 0.225, 0.7), (s * 0.18, 0.27, 0.93)], [0.016, 0.02, 0.018, 0.014], leg, 8))
        for z in (0.14, 0.27):
            parts.append(tube([(s * 0.199, -0.19, z), (s * 0.184, 0.19, z)], [0.011, 0.011], leg, 6))
    for z in (0.17, 0.3):
        parts.append(tube([(-0.2, -0.19, z), (0.2, -0.19, z)], [0.011, 0.011], leg, 6))
    for z, y in ((0.57, 0.203), (0.69, 0.223), (0.81, 0.25)):
        parts.append(box((0.35, 0.016, 0.062), (0, y, z), leg, 0.005, turn=Matrix.Rotation(-0.2, 3, "X")))
    parts.append(box((0.43, 0.41, 0.045), (0, -0.005, 0.462), straw, 0.014))
    return parts


def can_parts(green):
    """Slender, with a long spout to +x and an arch to hang it by. The arch is at z = 0.335."""
    parts = [lathe([(0.088, 0), (0.093, 0.012), (0.089, 0.025), (0.077, 0.180), (0.077, 0.190), (0.072, 0.200), (0.066, 0.200), (0.066, 0.16), (0, 0.16)], (0, 0, 0), green, 18)]
    parts.append(tube([(0.07, 0, 0.04), (0.165, 0, 0.115), (0.272, 0, 0.255)], [0.030, 0.023, 0.018], green, 10))
    parts.append(tube([(0.07, 0, 0.185), (0.195, 0, 0.150)], [0.007, 0.007], green, 5))
    parts.append(lathe([(0.014, 0), (0.042, 0.050), (0.044, 0.060), (0, 0.066)], (0.268, 0, 0.249), green, 14, Matrix.Rotation(0.62, 3, "Y")))
    parts.append(tube([(-0.080 - 0.058 * math.sin(math.pi * i / 8), 0, 0.035 + 0.14 * i / 8) for i in range(9)], [0.010] * 9, green, 6))
    parts.append(tube([(0.072 * math.cos(math.pi * i / 10), 0, 0.185 + 0.150 * math.sin(math.pi * i / 10)) for i in range(11)], [0.010] * 11, green, 6))
    return parts


def put(parts, matrix):
    for ob in parts:
        ob.matrix_world = matrix @ ob.matrix_world
    return parts


def ball(at, r, mat):
    return lathe([(r * math.cos(a), r * math.sin(a)) for a in np.linspace(-1.35, 1.35, 7)], at, mat, 12)


def bent(points, r, mat, sides=7):
    """A hazel rod through [points], each (u, v, far): it looks grown, and its shadow stays inside of somebody."""
    return tube(points, [r * (1.1 - 0.3 * i / (len(points) - 1)) for i in range(len(points))], mat, sides)


def towards(hour):
    """One step along the ground towards the sun: whatever moves like this goes straight down on the wall, a little."""
    s = sun(hour)
    return Vector((s.x, s.y, 0)).normalized()


def pumpkin(at, r, mat, stalk, tip=0, sides=16):
    """[r] wide and flat, with ribs."""
    v, rings = [], 6
    for i in range(rings):
        a = math.pi * (0.04 + 0.92 * i / (rings - 1))
        for s in range(sides):
            rib = 1 - 0.09 * (s % 2) * math.sin(a)
            v.append((r * math.sin(a) * rib * math.cos(2 * math.pi * s / sides), r * math.sin(a) * rib * math.sin(2 * math.pi * s / sides), r * 0.62 * (1 - math.cos(a)) - 0.10 * r * (math.cos(a) < -0.9)))
    f = [(i * sides + s, i * sides + (s + 1) % sides, (i + 1) * sides + (s + 1) % sides, (i + 1) * sides + s) for i in range(rings - 1) for s in range(sides)]
    f += [tuple(reversed(range(sides))), tuple(range((rings - 1) * sides, rings * sides))]
    parts = [solid(v, f, mat, smooth=True), tube([(0, 0, r * 1.08), (0.01, 0, r * 1.28), (0.04, 0.01, r * 1.40)], [0.020, 0.013, 0.016], stalk, 6)]
    return put(parts, Matrix.Translation(at) @ Matrix.Rotation(math.radians(tip), 4, "X"))


def basket(at, r, high, mat, dark):
    """A wide basket, its willow in rings."""
    n = 5
    side = [(r * (0.80 + 0.20 * i / n) + 0.006 * (i % 2), high * i / n) for i in range(n + 1)]
    parts = [lathe([*side, (r * 1.05, high), (r * 1.05, high + 0.025), (r * 0.95, high + 0.025), (r * 0.92, high * 0.55), (0, high * 0.55)], at, mat, 14)]
    parts.append(tube([Vector(at) + Vector((r * 1.02 * math.cos(a), r * 1.02 * math.sin(a), high + 0.012)) for a in np.linspace(0, 2 * math.pi, 15)], [0.014] * 15, dark, 5))
    return parts


# ---------------------------------------------------------------- the heap


def ladder(p, back, mat, light):
    """The steps he picked olives from, seen exactly from the side by that sun: so its two halves are two legs."""
    wooden, treads = [], []
    for top, foot, wide, narrow, highs in (((0.010, 1.18), (0.208, -0.60), 0.158, 0.104, (0.27, None, 0.88, 1.20, 1.52)), ((-0.018, 0.86), (-0.296, -0.60), 0.146, 0.098, (None,))):
        top, foot = ((HE_STANDS + u, v) for u, v in (top, foot))
        for s in (0, 1):
            rail = board(p, top, foot, wide, narrow, mat)
            rail.matrix_world = Matrix.Translation(back * s)
            wooden.append(rail)
        for high in highs:
            # The step on which a clog stands is where the feet are.
            high = high or p(0, 0).z + 0.30 * back.length * 0.35 / 1.43 * 0.5
            t = (high - DOWN * p.far - foot[1]) / (top[1] - foot[1])
            at = p(foot[0] + (top[0] - foot[0]) * t, 0) + back / 2
            step = box((0.082, back.length + 0.03, 0.022), (0, 0, 0), light, 0.004)
            step.matrix_world = Matrix.Translation((at.x, at.y, high)) @ p.spin().to_4x4()
            wooden.append(step)
            treads.append(Vector((at.x, at.y, high + 0.011)))
    return wooden, treads


def heap():
    """Everything, in two parts: what is of wood, and all the rest. And his chair, whose shadow is hers."""
    u, v = GRID[..., 0], GRID[..., 1]
    he = man(GRID) < 0
    trunk, skull, _, skirt, *_ = (part < 0 for part in her_parts(GRID))
    old = wood("#B08A60", "#6A4A2E", "Z", 0.55)
    flat = wood("#B9905F", "#75522F", "X", 0.5)
    pole = wood("#CDAF74", "#8C6E3E", "Z", 0.3, name="pole")
    straw = plain("#E0C27C", 0.95, name="straw")
    willow, bark_ = weave("#B58A52", "#7A5630", "willow", 300), plain("#6E4C2C", 0.9, name="willow rim")
    jute = weave("#C8AB78", "#94774A", "jute")
    blue = weave("#4A6C96", "#2C4468", "work", 700, "#9FB4CC")
    red_clay, green = clay(), painted("#4C8E7E", "#6B716C")
    string = plain("#D8C6A0", 0.95, name="string")
    wooden, others = [], []

    # ---- he
    def on(x, y, far):
        return his(far)(HE_STANDS + x, y)

    sunny = towards(HIS_HOUR)
    p = his(1.50)
    steps, treads = ladder(p, sunny * 0.34, old, flat)
    wooden += steps
    for tread, ahead in ((treads[1], 0.040), (treads[5], 0.045)):
        clog = lathe([(0, -0.003), (0.046, -0.003), (0.050, 0.014), (0.043, 0.046), (0, 0.058)], (0, 0, 0), pole, 12)
        wooden += put([clog], Matrix.Translation(tread + p.ahead * ahead) @ p.spin().to_4x4() @ Matrix.Diagonal((2.1, 1, 1.15, 1)))
    # His jacket hangs on a rod that leans on the steps.
    p = his(1.84)
    chest = he & (v < 1.48) & (v > 0.78) & (u < HE_STANDS + 0.30) & ~((v < 1.10) & (u > HE_STANDS + 0.17))
    others.append(filled(p, chest, 0.055, blue, 2))
    along = sunny * 1.0
    for s in (-1, 1):
        others.append(tube([p(HE_STANDS + x, y) + along * out * s for x, y, out in ((0.085, 1.395, 0.03), (0.060, 1.30, 0.085), (0.048, 1.12, 0.10), (0.07, 0.90, 0.085))], [0.030, 0.050, 0.046, 0.040], blue, 9))
        others.append(tube([p(HE_STANDS + x, y) + along * 0.045 * s for x, y in ((0.05, 1.37), (0.10, 1.41), (0.17, 1.395))], [0.012, 0.020, 0.012], blue, 6))
    wooden.append(bent([on(0.03, 1.45, 1.84), on(0.055, 0.75, 1.83), on(0.14, 0.05, 1.84), on(0.18, -0.54, 1.82)], 0.016, old))
    # A rolled mat and an old pole are put through the steps, and the can hangs from their ends.
    roll = [on(0.582 - 0.612 * k, 0.995 + 0.225 * k, 1.12 + 0.68 * k) for k in (1, 0.88, 0.45, 0)]
    others.append(tube(roll, [0.046, 0.052, 0.043, 0.030], weave("#D9C184", "#A88E52", "reed", 260), 10))
    for k in (0.22, 0.5):
        others.append(tube([roll[3].lerp(roll[0], k + d) for d in (-0.012, 0.012)], [0.041 + 0.012 * k] * 2, string, 10))
    wooden.append(tube([on(0.49 - 0.49 * k, 0.915 + 0.255 * k, 1.12 + 0.62 * k) for k in (1, 0.6, 0)], [0.034, 0.034, 0.024], old, 8))
    p = his(1.12)
    hang = Matrix.Translation(on(0.657, 0.960, 1.12)) @ p.spin(40).to_4x4() @ Matrix.Translation((0, 0, -0.335))
    others += put(can_parts(green), hang)
    # In a tub before them stand two rods, one with a pot on it, as they keep them out of one's eyes, and one with his hat.
    tub = on(0.13, 0, 1.32)
    others.append(lathe([(0.135, 0), (0.150, 0.03), (0.165, 0.24), (0.176, 0.245), (0.176, 0.268), (0.158, 0.268), (0.150, 0.20), (0, 0.205)], (tub.x, tub.y, 0), green, 16))
    p = his(1.55)
    crown = on(0.232, 1.645, 1.55)
    others.append(lathe(HAT, crown, straw, 20, p.spin(30)))
    others.append(lathe([(0.0815, 0.0), (0.0795, 0.026)], crown + p.spin(30) @ Vector((0, 0, 0.018)), plain("#4A3A2C", 0.9, name="band"), 20, p.spin(30)))
    wooden.append(bent([on(0.19, 1.67, 1.55), on(0.085, 0.80, 1.44), on(0.15, -0.20, 1.34)], 0.013, pole))
    p = his(1.05)
    others.append(lathe([(0, 0), (0.054, 0), (0.069, 0.165), (0.072, 0.167), (0.072, 0.2), (0, 0.2)], on(0.230, 1.450, 1.05), red_clay, 16, p.spin(-2)))
    wooden.append(bent([on(0.185, 1.50, 1.05), on(0.090, 0.80, 1.20), on(0.14, -0.20, 1.30)], 0.013, pole))

    # ---- she
    def at(x, y, far):
        return hers(far)(SHE_SITS - LARGE * x, LARGE * (y + LAP))

    p = hers(1.75)
    seat = at(0.0, -LAP - 0.060, 1.75)
    his_chair = put(chair_parts(old, straw), Matrix.Translation(seat) @ Matrix.Rotation(math.radians(-135), 4, "Z") @ Matrix.Diagonal((0.95, 0.90, 1.32, 1)))
    others += his_chair
    wooden += crate((seat.x, seat.y, 0), (0.47, 0.44, seat.z), -45, flat)
    others.append(filled(p, trunk & (v > LARGE * (LAP - 0.09)), 0.11, jute, 5, leans=(0, 0.30)))
    # A gourd is stuck on a rod, and the rod between the slats of a crate.
    p = hers(0.9)
    others.append(filled(p, skull, 0.095, plain("#C99B4A", 0.5, name="gourd"), 7, 0.05))
    wooden.append(bent([at(0.075, 0.47, 0.9), at(0.15, 0.0, 0.98), at(0.30, -0.50, 1.08)], 0.013, pole))
    # The ball leans on the back of the chair. What is round on the wall is narrow here: that sun draws all things out.
    p = hers(2.1)
    knot = at(-0.050, 0.549, 2.1)
    others += put([ball((0, 0, 0), 0.074, string)], Matrix.Translation(knot) @ p.spin().to_4x4() @ Matrix.Diagonal((0.74, 1, 1, 1)))
    wooden.append(bent([at(-0.045, 0.53, 2.1), at(-0.065, 0.25, 2.08), at(-0.150, -0.06, 2.05), at(-0.235, -LAP - 0.51, 2.03)], 0.012, pole))
    # An old blanket lies from the chair to a stack of long pots: her lap, and her skirt down to the shoes.
    p = hers(1.42)
    others.append(filled(p, skirt & (v > LARGE * (LAP - 0.115)), 0.10, weave("#C98878", "#96584E", "faded cloth", 300, "#D9B5A0"), 9, leans=(0.80, 0)))
    p = hers(1.10)
    low = at(0.355, 0, 1.10)
    wooden += crate((low.x, low.y, 0), (0.36, 0.28, 0.250), 45, flat)
    for high in (0, 0.21):
        shape = [(0.117, 0), (0.125, 0.006), (0.125, 0.060), (0.116, 0.064), (0.104, 0.360), (0.090, 0.372), (0, 0.372)]
        others.append(lathe(shape if high else shape[:5], Vector((low.x, low.y, 0.250 + high)) + p.ahead * (0.020 if high else 0.004), red_clay, 16))
    for s in (-0.05, 0.05):
        clog = lathe([(0, 0), (0.040, 0), (0.044, 0.014), (0.036, 0.050), (0, 0.062)], (0, 0, 0), pole, 12)
        wooden += put([clog], Matrix.Translation(Vector((low.x, low.y, 0.252)) - p.ahead * 0.115 + towards(HER_HOUR) * s) @ p.spin().to_4x4() @ Matrix.Diagonal((1.6, 1, 1.35, 1)))
    # A hand broom lies on it, and on that the last tomato, which keeps until winter.
    _, (x1, y1, r1), (x2, y2, r2) = HER_ARM
    reach = [at(x1 - 0.05, y1 - 0.033, 1.48), at(x1, y1, 1.45), at(x2 - 0.03, y2 - 0.020, 1.39), at(x2 + 0.03, 0.262, 1.38)]
    others.append(tube(reach[:3], [0.050, r1 * LARGE, r2 * LARGE * 1.05], weave("#D9B86A", "#9C7A3E", "broom", 200), 10))
    others.append(tube([reach[1].lerp(reach[2], k) for k in (0.60, 0.68)], [0.0475, 0.0455], string, 10))
    wooden.append(tube([reach[2].lerp(reach[1], 0.1), reach[2], reach[3]], [0.030, r2 * LARGE, 0.030], old, 8))
    p = hers(1.38)
    fx, fy, fr = HER_TOMATO
    others.append(lathe([(0, -0.012), (0.022, -0.010), (0.036, 0.012), (0.040, 0.030), (0.035, 0.030), (0, 0.010)], at(0.385, 0.285, 1.38), old, 12, p.spin(12)))
    others.append(lathe([(0, -0.064), (0.022, -0.060), (0.040, -0.034), (0.046, 0.004), (0.041, 0.040), (0.022, 0.060), (0, 0.052)], at(fx, fy, 1.38), plain("#A8301C", 0.35, name="tomato"), 14))
    others.append(tube([at(fx, fy, 1.38) + Vector((0, 0, z)) for z in (0.052, 0.076, 0.090)], [0.007, 0.005, 0.006], bark_, 5))

    # ---- what lies about is so low that its shadow never reaches the wall while one of the two is there.
    orange, grey = plain("#C9692A", 0.55, name="pumpkin"), plain("#7F8F7C", 0.6, name="squash")
    others += pumpkin((1.62, -1.32, 0), 0.17, orange, bark_)
    others += pumpkin((1.38, -1.12, 0), 0.115, grey, bark_, 14)
    others += pumpkin((-0.92, -1.42, 0), 0.13, orange, bark_, -10)
    others += basket((-1.05, -1.78, 0), 0.16, 0.17, willow, bark_)
    for i, (x, y) in enumerate(((-0.055, 0.03), (0.06, 0.045), (0.0, -0.06), (0.03, -0.01))):
        others.append(lathe([(0, -0.040), (0.040, -0.024), (0.048, 0.002), (0.030, 0.028), (0.008, 0.044), (0.005, 0.066)], (-1.05 + x, -1.78 + y, 0.135 + 0.028 * (i == 3)), plain("#B9824A", 0.6, name="onion"), 9))
    for x, y, z, tip, turn in ((1.00, -1.72, 0.07, 82, 30), (1.12, -1.90, 0.0, 0, 0), (1.12, -1.90, 0.045, 0, 40), (-0.86, -1.12, 0.07, 90, -35)):
        others += put([lathe([(0, 0), (0.05, 0), (0.07, 0.13), (0.076, 0.132), (0.076, 0.165), (0.066, 0.165), (0.05, 0.02), (0, 0.02)], (0, 0, 0), red_clay, 12)], Matrix.Translation((x, y, z)) @ Matrix.Rotation(math.radians(turn), 4, "Z") @ Matrix.Rotation(math.radians(tip), 4, "X"))
    for i in range(3):
        ring = [Vector((-0.92 + (0.20 - 0.012 * i) * math.cos(a), -2.28 + (0.20 - 0.012 * i) * math.sin(a), 0.016 + 0.026 * i + 0.006 * math.sin(3 * a))) for a in np.linspace(0, 2 * math.pi, 15)]
        others.append(tube(ring, [0.013] * 15, green, 5))
    return wooden, others, his_chair


# ---------------------------------------------------------------- to look at it


def triangles(only=None):
    graph, found = bpy.context.evaluated_depsgraph_get(), []
    for ob in bpy.context.scene.objects:
        if ob.type != "MESH" or "scenery" in ob or only and ob not in only:
            continue
        mesh = ob.evaluated_get(graph).to_mesh()
        mesh.calc_loop_triangles()
        at = np.array([tuple(ob.matrix_world @ p.co) for p in mesh.vertices])
        found.append(at[[tuple(t.vertices) for t in mesh.loop_triangles]])
    return np.concatenate(found)


def on_wall(tris, hour, dots=DOTS):
    """The shadow of [tris] on the wall: True where there is no sun."""
    from PIL import Image, ImageDraw

    aside, down = slopes(hour)
    image = Image.new("L", (round(WALL * dots), round(HIGH * dots)), 0)
    pen = ImageDraw.Draw(image)
    across = (tris[..., 0] + aside * tris[..., 1] + WALL / 2) * dots
    along = (HIGH - tris[..., 2] - down * tris[..., 1]) * dots
    for a, b in zip(across, along):
        pen.polygon([(a[0], b[0]), (a[1], b[1]), (a[2], b[2])], fill=255)
    return np.array(image) > 0


def wanted(chair):
    """Both of them as they should be, on the wall. Her chair is wanted just as a chair throws its shadow."""
    p = figures.grid(WALL, HIGH, -WALL / 2, 0, DOTS)
    return man(p) < 0, (woman(p) < 0) | on_wall(triangles(chair), HER_HOUR)


def alike(a, b):
    """How much of both together belongs to both."""
    return (a & b).sum() / max((a | b).sum(), 1)


def write_wanted(shapes):
    """For the tests in core: fifty dots to the metre, the top row first."""
    os.makedirs(WANTED, exist_ok=True)
    each = DOTS // 50
    for name, shape in zip(("he_waters", "she_sits"), shapes):
        small = shape[: shape.shape[0] // each * each].reshape(-1, each, shape.shape[1] // each, each).mean((1, 3)) > 0.5
        with open(os.path.join(WANTED, name + ".txt"), "w") as out:
            out.write("\n".join("".join("#" if dot else "." for dot in row) for row in small) + "\n")


def draw(shapes, path):
    from PIL import Image

    tris, rows = triangles(), []
    for hour, want in zip((HIS_HOUR, HER_HOUR), shapes):
        row = []
        for off in (-1.5, -0.75, -1 / 3, 0, 1 / 3, 0.75, 1.5):
            there = on_wall(tris, hour + off)
            print(f"{hour + off:.2f}: {alike(there, want):.2f}", flush=True)
            px = np.full((*there.shape, 3), 235, np.uint8)
            px[there] = 60
            if off == 0:
                px[want & ~there], px[there & ~want] = (230, 120, 90), (70, 90, 200)
            row.append(np.pad(px, ((4, 4), (4, 4), (0, 0))))
        rows.append(np.concatenate(row, 1))
    Image.fromarray(np.concatenate(rows)).reduce(2).save(path)


if __name__ == "__main__":
    clear()
    random.seed("heap")
    wooden, others, his_chair = heap()
    shapes = wanted(his_chair)
    if sys.argv[1:]:
        draw(shapes, sys.argv[1])
        sys.exit()
    write_wanted(shapes)
    timber = bake(bury(join(wooden, "wood")), 1024)
    rest = bake(bury(join(others, "things")), 1024)
    export([timber, rest], os.path.join(OUT, "his_things.glb"))
