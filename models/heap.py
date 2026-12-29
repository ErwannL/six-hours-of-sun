"""What the father left behind the house: a heap in which nobody sees anything, until the sun of one hour puts it together.

Before the end wall of the house stand his chair, his hat, his can, his jacket and so on, each on its own and at its own
distance. In the morning, at sixhours.HIS_HOUR, their shadows join on the wall and are a man who waters. In the afternoon, at
sixhours.HER_HOUR, others of them are a woman on a chair. Nothing is drawn: every piece is put where the true sun of that
hour throws it into its place. What belongs to one of the two misses the wall at the hour of the other, because the wall is
only 2.5 m wide.

(0, 0, 0) is the foot of the wall, in its middle, and the player looks north from about 4 m away.

python3 heap.py       his_things.glb, and both shapes as the tests in core want them (a few minutes)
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
import plants
from figures import Frame, HER_FACE, curve, limb, melted, outline, oval
from kit import *
from mathutils import noise

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../app/src/main/assets/models")
WANTED = os.path.join(HERE, "../core/src/test/resources")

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
HE_STANDS, SHE_SITS = -0.86, 0.74


def man(p):
    return figures.man(p - (HE_STANDS, 0), **{**figures.FATHER[8], "tip": 25})


def woman(p):
    """She sits, looks to the left at a tomato in her hand, and has her hair in a knot. The chair is not drawn."""
    q = p.copy()
    q[..., 0] = SHE_SITS - p[..., 0]
    q = q - (0, 0.50)
    body = Frame((0, 0), 4)
    out = body.shape(q, [(-0.052, 0.385), (-0.112, 0.330), (-0.143, 0.235), (-0.140, 0.09), (-0.13, -0.02), (-0.12, -0.10), (0.14, -0.10), (0.135, 0.0), (0.158, 0.06), (0.166, 0.125), (0.140, 0.205), (0.090, 0.275), (0.052, 0.325)])
    head = Frame(body(0.075, 0.470), 6, 0.232)
    out = melted(out, limb(q, (*body(0, 0.30), 0.070), (*head(-0.05, -0.12), 0.052)), 0.05)
    out = melted(out, np.minimum(head.shape(q, HER_FACE), np.minimum(oval(q, *head(-0.08, 0.22), 0.088, 0.085), oval(q, *head(-0.62, 0.02), 0.058, 0.056))), 0.018)
    skirt = outline(q, curve([(-0.13, 0.03), (0.05, 0.10), (0.30, 0.085), (0.42, 0.05), (0.455, -0.03), (0.46, -0.20), (0.50, -0.40), (0.30, -0.41), (0.20, -0.38), (0.16, -0.12), (-0.02, -0.10), (-0.13, -0.08)]))
    out = np.minimum(melted(out, skirt, 0.02), limb(q, (0.36, -0.46, 0.035), (0.50, -0.475, 0.022)))
    shoulder = body(0, 0.26)
    out = np.minimum(out, limb(q, (*shoulder, 0.058), (0.13, 0.10, 0.045), (0.33, 0.24, 0.034), (0.37, 0.29, 0.034)))
    return np.minimum(out, oval(q, 0.40, 0.355, 0.052, 0.050))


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


def filled(p, shape, thick, mat, seed=0, step=0.045):
    """Something soft and full, whose shadow is [shape]: a sack, or a jacket on its hook."""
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
            out.append(p(middle[0], z) + p.ahead * w + side * full - Vector((0, 0, DOWN * w * p.ahead.y)))
    n = len(v)
    return solid(out, [tuple(t) for t in f] + [tuple(n + i for i in reversed(t)) for t in f], mat, smooth=True)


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
    parts = [lathe([(0.082, 0), (0.086, 0.012), (0.082, 0.025), (0.072, 0.180), (0.077, 0.190), (0.072, 0.200), (0.066, 0.200), (0.066, 0.16), (0, 0.16)], (0, 0, 0), green, 18)]
    parts.append(tube([(0.07, 0, 0.04), (0.165, 0, 0.115), (0.272, 0, 0.255)], [0.026, 0.019, 0.014], green, 10))
    parts.append(tube([(0.07, 0, 0.185), (0.195, 0, 0.150)], [0.007, 0.007], green, 5))
    parts.append(lathe([(0.014, 0), (0.042, 0.050), (0.044, 0.060), (0, 0.066)], (0.268, 0, 0.249), green, 14, Matrix.Rotation(0.62, 3, "Y")))
    parts.append(tube([(-0.080 - 0.058 * math.sin(math.pi * i / 8), 0, 0.035 + 0.14 * i / 8) for i in range(9)], [0.010] * 9, green, 6))
    parts.append(tube([(0.072 * math.cos(math.pi * i / 10), 0, 0.185 + 0.150 * math.sin(math.pi * i / 10)) for i in range(11)], [0.010] * 11, green, 6))
    return parts


def put(parts, matrix):
    for ob in parts:
        ob.matrix_world = matrix @ ob.matrix_world
    return parts


def round_of_wood(at, r, high, mat):
    return lathe([(r * 1.04, 0), (r, high * 0.5), (r * 0.98, high - 0.008), (r * 0.94, high), (0, high)], (at.x, at.y, 0), mat, 12)


# ---------------------------------------------------------------- the plant

# Where its four tomatoes have their shadows: the first in her hand.
FOUR = ((0.340, 0.853, 0.0), (0.665, 0.700, -0.10), (0.560, 0.545, 0.11), (0.700, 0.500, 0.13))


def tomato(p, she, root):
    """It has climbed up its pole, and along the next one. Every leaf stays where its shadow is a part of her."""
    r = random.Random("heap")
    along = sun(HER_HOUR) * (1 / math.hypot(*sun(HER_HOUR)[:2]))
    plant = plants.Plant()

    def inside(q):
        u, v = q.x + -ASIDE * q.y, q.z + DOWN * q.y
        if v < 0:
            return True
        i, j = round((GRID[0, 0, 1] - v) * DOTS), round((u - GRID[0, 0, 0]) * DOTS)
        return 0 <= i < she.shape[0] and 0 <= j < she.shape[1] and she[i, j]

    way = [root, p(0.655, 0.30), p(0.695, 0.55), p(0.60, 0.635), p(0.46, 0.745), p(0.385, 0.805)]
    plant.stem([q + p.ahead * 0.012 for q in way], [0.011, 0.010, 0.009, 0.007, 0.006, 0.004], "stem", 0.6)
    hung, tries = 0, 0
    while hung < 58 and tries < 6000:
        tries += 1
        k = r.uniform(0.1, len(way) - 1.001)
        at = way[int(k)].lerp(way[int(k) + 1], k % 1)
        out = Vector((r.uniform(-1, 1), r.uniform(-1, 1), r.uniform(-0.5, 0.6))).normalized()
        stalk, long = r.uniform(0.03, 0.17), r.uniform(0.08, 0.14)
        base = at + out * stalk
        end = base + out * long
        side = out.cross(Vector((0, 0, 1))).normalized() * long * 0.42
        if not all(inside(q) for q in (base, end + Vector((0, 0, -0.045)), base + out * long * 0.5 + side, base + out * long * 0.5 - side)):
            continue
        plant.stem([at, base], [0.004, 0.003], "stem", 0.5, 4)
        plant.leaf(base, out, (0, 0, 1), long, long * 0.8, "tomato", r.uniform(0.35, 0.85), 0.4, 0.16, 4, frill=0.015, lobes=0.14)
        hung += 1
    red = plain("#C22A16", 0.32, name="tomato")
    fruits = []
    for i, (u, v, out) in enumerate(FOUR):
        at, size = p(u, v) + along * out, 0.040
        near = min(way, key=lambda q: (q - at).length)
        plant.stem([near, at + Vector((0, 0, size * 0.7))], [0.005, 0.004], "stem", 0.55, 5)
        fruits.append(lathe([(0, -0.034), (0.020, -0.032), (0.036, -0.016), (0.041, 0.004), (0.035, 0.024), (0.018, 0.033), (0, 0.027)], at, red, 14))
    return plant, fruits


# ---------------------------------------------------------------- the heap


def heap():
    """Everything, in two parts: what is of wood, and all the rest. And the plant with its four tomatoes."""
    u, v = GRID[..., 0], GRID[..., 1]
    he, she = man(GRID) < 0, woman(GRID) < 0
    old = wood("#B08A60", "#6A4A2E", "Z", 0.55)
    flat = wood("#B9905F", "#75522F", "X", 0.5)
    pole = wood("#CDAF74", "#8C6E3E", "Z", 0.3, name="pole")
    straw = plain("#E0C27C", 0.95, name="straw")
    jute = weave("#C8AB78", "#94774A", "jute")
    blue = weave("#4A6C96", "#2C4468", "work", 700, "#9FB4CC")
    red_clay, green = clay(), painted("#4C8E7E", "#6B716C")
    wooden, others = [], []

    # ---- he: the hat, a pot as his head, his jacket, two poles as arms, the can, two boards as legs, two clogs.
    p = his(1.5)
    others.append(lathe(HAT, p(-0.628, 1.645), straw, 20, p.spin(26)))
    others.append(lathe([(0.0815, 0.0), (0.0795, 0.026)], p(-0.628, 1.645) + p.spin(26) @ Vector((0, 0, 0.018)), plain("#4A3A2C", 0.9, name="band"), 20, p.spin(26)))
    wooden.append(stake(p, (-0.680, 1.67), (-0.82, 0), pole))
    p = his(1.1)
    others.append(lathe([(0, 0), (0.054, 0), (0.069, 0.165), (0.072, 0.167), (0.072, 0.2), (0, 0.2)], p(-0.630, 1.450), red_clay, 16, p.spin(-2)))
    wooden.append(stake(p, (-0.685, 1.50), (-0.82, 0), pole))
    p = his(2.1)
    trunk = he & (v < 1.48) & (v > 0.78) & (u < -0.56) & ~((v < 1.10) & (u > -0.69))
    others.append(filled(p, trunk, 0.055, blue, 2))
    # Towards the sun or away from it nothing changes on the wall: so the sleeves can hang at its sides, and its collar stands out.
    along = sun(HIS_HOUR) * (1 / math.hypot(*sun(HIS_HOUR)[:2]))
    for s in (-1, 1):
        others.append(tube([p(*at) + along * out * s for at, out in (((-0.775, 1.395), 0.03), ((-0.800, 1.30), 0.085), ((-0.812, 1.12), 0.10), ((-0.79, 0.90), 0.085))], [0.030, 0.050, 0.046, 0.040], blue, 9))
        others.append(tube([p(*at) + along * 0.045 * s for at in ((-0.86, 1.36), (-0.76, 1.425), (-0.66, 1.40), (-0.64, 1.31))], [0.010, 0.018, 0.018, 0.006], blue, 6))
    wooden.append(stake(p, (-0.72, 1.45), (-0.80, 0), old, 0.018))
    p = his(1.25)
    wooden.append(tube([p(-0.82, 1.205), p(-0.55, 1.110), p(-0.270, 1.010)], [0.052, 0.042, 0.028], old, 9))
    wooden.append(tube([p(-0.74, 1.105), p(-0.37, 0.915)], [0.036, 0.024], old, 8))
    wooden.append(stake(p, (-0.785, 1.24), (-0.785, 0), old, 0.016))
    hang = Matrix.Translation(p(-0.211, 0.960)) @ p.spin(40).to_4x4() @ Matrix.Translation((0, 0, -0.335))
    others += put(can_parts(green), hang)
    wooden.append(board(his(1.7), (-0.828, 0.86), (-0.660, -0.6), 0.165, 0.085, old))
    wooden.append(board(his(2.0), (-0.872, 0.86), (-1.150, -0.6), 0.150, 0.090, old))
    for far, at in ((1.45, -0.99), (1.8, -0.695)):
        p = his(far)
        block = p(at, 0.004)
        wooden.append(round_of_wood(block, 0.085, block.z - 0.02, old))
        clog = lathe([(0, -0.02), (0.050, -0.02), (0.052, 0.0), (0.043, 0.036), (0, 0.048)], (0, 0, 0), old, 12)
        wooden += put([clog], Matrix.Translation(block) @ p.spin().to_4x4() @ Matrix.Diagonal((1.85, 1, 1.1, 1)))

    # ---- she: his chair with a sack on it, a gourd as her head, a ball of string, another sack as her skirt, a pole as her arm.
    p = hers(2.0)
    seat = p(0.735, 0) - Vector((0, 0, DOWN * 0.30))
    his_chair = put(chair_parts(old, straw), Matrix.Translation(seat) @ Matrix.Rotation(math.radians(-135), 4, "Z") @ Matrix.Scale(0.95, 4))
    others += his_chair
    wooden += crate((seat.x, seat.y, 0), (0.50, 0.46, seat.z), -40, flat)
    others.append(filled(p, she & (v > 0.40) & (v < 0.90) & (u > 0.55) & (u < 0.90), 0.075, jute, 5))
    p = hers(1.35)
    others.append(lathe([(0, 0), (0.026, 0.003), (0.052, 0.035), (0.063, 0.09), (0.062, 0.14), (0.045, 0.180), (0.018, 0.198), (0, 0.2)], p(0.660, 0.888), plain("#D9A441", 0.45, name="gourd"), 16, p.spin(-10)))
    others.append(tube([p(0.60, 0.985), p(0.578, 0.968), p(0.566, 0.950)], [0.020, 0.014, 0.007], straw, 6))
    wooden.append(stake(p, (0.675, 0.94), (0.58, 0), pole))
    p = hers(1.7)
    others.append(lathe([(0, 0), (0.026, 0.006), (0.040, 0.030), (0.041, 0.070), (0.026, 0.100), (0, 0.105)], p(0.776, 0.925), jute, 14))
    wooden.append(stake(p, (0.780, 0.96), (0.92, 0), pole))
    p = hers(1.45)
    others.append(filled(p, she & (v < 0.60) & (v > 0.085) & (u < 0.60) & (u > 0.2), 0.085, weave("#A88F6A", "#6F5A3C", "jute2"), 9))
    foot = p(0.40, 0.09)
    wooden += crate((foot.x - 0.03, foot.y - 0.10, 0), (0.42, 0.28, foot.z - 0.05), 35, flat)
    p = hers(1.6)
    wooden.append(tube([p(0.80, 0.455), p(0.366, 0.788)], [0.034, 0.024], old, 8))
    root = p(0.63, 0)
    root.z = 0.2
    wooden.append(stake(p, (0.70, 0.56), (0.63, 0), pole))
    others.append(lathe([(0.10, 0), (0.135, 0.19), (0.145, 0.192), (0.148, 0.235), (0.132, 0.237), (0.127, 0.2), (0.004, 0.205)], (root.x, root.y, 0), red_clay, 18))
    plant, fruits = tomato(p, she, root)
    p = hers(1.15)
    block = p(0.305, 0.0)
    wooden.append(round_of_wood(block, 0.07, block.z - 0.02, old))
    others += put([lathe([(0, -0.02), (0.045, -0.02), (0.046, 0.0), (0.036, 0.034), (0, 0.044)], (0, 0, 0), red_clay, 12)], Matrix.Translation(block) @ p.spin().to_4x4() @ Matrix.Diagonal((1.6, 1, 1.1, 1)))
    # What lies about is so low that its shadow never reaches the wall while the two are there.
    for x, y, tip, turn in ((0.10, -0.62, 82, 30), (-0.13, -0.70, 90, -25)):
        others += put([lathe([(0, 0), (0.05, 0), (0.07, 0.13), (0.076, 0.132), (0.076, 0.165), (0.066, 0.165), (0.05, 0.02), (0, 0.02)], (0, 0, 0), red_clay, 14)], Matrix.Translation((x, y, 0.07)) @ Matrix.Rotation(math.radians(turn), 4, "Z") @ Matrix.Rotation(math.radians(tip), 4, "X"))
    for i in range(3):
        ring = [Vector((0.02 + (0.20 - 0.012 * i) * math.cos(a), -1.25 + (0.20 - 0.012 * i) * math.sin(a), 0.016 + 0.026 * i + 0.006 * math.sin(3 * a))) for a in np.linspace(0, 2 * math.pi, 21)]
        others.append(tube(ring, [0.013] * 21, green, 6))
    return wooden, others, plant, fruits, his_chair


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
    wooden, others, plant, fruits, his_chair = heap()
    shapes = wanted(his_chair)
    if sys.argv[1:]:
        plant.done("plants", plants.foliage_picture(), 0.8)
        draw(shapes, sys.argv[1])
        sys.exit()
    write_wanted(shapes)
    timber = bake(bury(join(wooden, "wood")), 1024)
    rest = bake(bury(join(others, "things")), 1024)
    export([timber, rest, plant.done("plants", plants.foliage_picture(), 0.8), join(fruits, "tomatoes")], os.path.join(OUT, "his_things.glb"))
