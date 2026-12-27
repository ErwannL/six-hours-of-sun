"""Who comes by in each of the six places: python3 visitors.py [names]. Makes visitor_*.glb at true size.

Swifts, a goose, a cockatoo, a hummingbird, a blue morpho and a sea eagle. They look south and spread their wings: nodes
body, wing_left and wing_right at the shoulders, and for the large ones tip_left and tip_right at the wrists, which hang
on the wings. The game turns these and nothing else. How they fly is in core/, Flight.kt."""
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy
import numpy as np
from mathutils import Vector

from build import OUT
from kit import clear, export, linear, picture
from sky import patch, srgb

SIZE = 256
UP = Vector((0, 0, 1))


class Bird:
    """Collects triangles for each node. Every colour is a column of the picture, from its dark to its light."""

    def __init__(self, inks):
        self.inks, self.parts = inks, {}

    def ink(self, name, light, across=0.5):
        return (list(self.inks).index(name) + 0.12 + 0.76 * across) / len(self.inks), 0.01 + 0.98 * min(max(light, 0), 1)

    def paint(self):
        px, wide = np.zeros((SIZE, SIZE, 3)), SIZE / len(self.inks)
        up = np.linspace(0, 1, SIZE)[:, None, None]
        rng = np.random.default_rng(3)
        for i, (low, high) in enumerate(self.inks.values()):
            a, b = round(i * wide), round((i + 1) * wide)
            low, high = (np.array(linear(h)[:3]) for h in (low, high))
            # The barbs of a feather.
            barbs = 1 + 0.10 * np.sin((np.arange(SIZE)[:, None] + np.abs(np.arange(b - a) - (b - a) / 2)[None, :] * 1.5) * 0.9)[..., None]
            px[a * 0 : SIZE, a:b] = (low + (high - low) * up) * barbs * rng.uniform(0.95, 1.05, (SIZE, b - a, 1))
        return picture("feathers", srgb(np.clip(px, 0, 1)), (SIZE, SIZE), False)

    def tri(self, node, points, places, normals):
        v, f, uv, n = self.parts.setdefault(node, ([], [], [], []))
        if (points[1] - points[0]).cross(points[2] - points[0]).dot(sum(normals, Vector())) < 0:
            points, places, normals = ([q[0], q[2], q[1]] for q in (points, places, normals))
        start = len(v)
        v += [tuple(p) for p in points]
        uv += places
        n += [tuple(q.normalized()) for q in normals]
        f.append((start, start + 1, start + 2))

    def quad(self, node, points, places, normals):
        for t in ((0, 1, 2), (0, 2, 3)):
            self.tri(node, [points[k] for k in t], [places[k] for k in t], [normals[k] for k in t])

    def loft(self, stations, sides=10, node="body"):
        """A body through [stations] from beak to tail: (y, z, half its width, half its height, colour above, below)."""
        rings = []
        for i, (y, z, w, h, over, under) in enumerate(stations):
            before, after = stations[max(i - 1, 0)], stations[min(i + 1, len(stations) - 1)]
            slope = (after[2] + after[3] - before[2] - before[3]) / 2 / max(after[0] - before[0], 1e-4)
            rings.append([(Vector((w * math.cos(a), y, z + h * math.sin(a))), Vector((math.cos(a) / max(w, 1e-3), 0, math.sin(a) / max(h, 1e-3))).normalized() - Vector((0, slope, 0)), a) for a in (2 * math.pi * k / sides for k in range(sides + 1))])
        for i in range(len(rings) - 1):
            for k in range(sides):
                up = math.sin((rings[i][k][2] + rings[i][k + 1][2]) / 2) > -0.05
                corners = [(i, k), (i, k + 1), (i + 1, k + 1), (i + 1, k)]
                points = [rings[a][b][0] for a, b in corners]
                normals = [rings[a][b][1] for a, b in corners]
                # Colours belong to the front end of a stretch, so that a mask or a bib ends sharply.
                name = stations[i][4 if up else 5]
                self.quad(node, points, [self.ink(name, 0.55 + 0.40 * n.normalized().z, (b % 4) / 4) for n, (a, b) in zip(normals, corners)], normals)

    def feather(self, node, foot, tip, wide, over, under, light=0.6, lift=0.0, blunt=0.65):
        """One feather, from above and from below."""
        way = tip - foot
        side = Vector((-way.y, way.x, 0)).normalized() * wide / 2
        for face, name in ((1, over), (-1, under)):
            normal = UP * face
            off = UP * (lift + 0.0015 * face * way.length)
            a, b, c = foot + off, foot + way * 0.72 + off, tip + off
            pts = (a - side * 0.7, a + side * 0.7, b + side, b - side)
            tones = [self.ink(name, light + d, e) for d, e in ((-0.1, 0), (-0.1, 1), (0.05, 1), (0.05, 0))]
            tilt = side.normalized() * 0.35
            self.quad(node, pts, tones, [normal - tilt, normal + tilt, normal + tilt, normal - tilt])
            end = side * blunt
            mid = foot + way * 0.93 + off
            self.quad(node, (pts[3], pts[2], mid + end, mid - end), [tones[3], tones[2], self.ink(name, light + 0.1, 0.9), self.ink(name, light + 0.1, 0.1)], [normal] * 4)
            self.tri(node, (mid - end, mid + end, c), [self.ink(name, light + 0.1, 0.1), self.ink(name, light + 0.1, 0.9), self.ink(name, light + 0.05)], [normal] * 3)

    def wing(self, s, shoulder, wrist, end, arm, hand, long, inks, width, tip=True, fingers=0.55, outward=78, blunt=0.65):
        """
        The wing on side [s] in the plane, with its bone from [shoulder] by [wrist] to [end]. [arm] and [hand] are how many
        feathers grow on each part and [long] how long they are at the shoulder, the wrist and the end. [inks] name the
        colours: coverts above and below, feathers of the arm above and below, those of the hand above and below.
        """
        wing = "wing_left" if s < 0 else "wing_right"
        outer = ("tip_left" if s < 0 else "tip_right") if tip else wing
        flip = lambda p: Vector((s * p[0], p[1], p[2]))
        a, b, c = (Vector(p) for p in (shoulder, wrist, end))
        rows = []
        for k in range(arm + hand):
            here = k < arm
            t = k / arm if here else (k - arm + 0.5) / hand
            foot = a.lerp(b, t) if here else b.lerp(c, t)
            length = long[0] + (long[1] - long[0]) * t if here else long[1] + (long[2] - long[1]) * t**0.8
            turn = math.radians(outward * (0.10 * t if here else 0.10 + 0.90 * t**1.1))
            way = Vector((math.sin(turn), math.cos(turn), 0))
            wide = width * (1 if here else 1 - (1 - fingers) * t)
            node = wing if here else outer
            rows.append((node, foot, way, length))
            self.feather(node, flip(foot), flip(foot + way * length + UP * 0.01 * length), wide, inks[2 if here else 4], inks[3 if here else 5], random.uniform(0.45, 0.65), 0.0011 * k * width / 0.05, blunt)
        # The small feathers lie over the roots of the long ones, in two rows, with a round edge in front.
        for part, reach, ink in (("low", 0.52, 0), ("high", 0.28, 0)):
            for (n0, p0, w0, l0), (n1, p1, w1, l1) in zip(rows, rows[1:]):
                e0, e1 = p0 + w0 * l0 * reach, p1 + w1 * l1 * reach
                thick = width * (0.10 if part == "low" else 0.2)
                for face, name in ((1, inks[0]), (-1, inks[1])):
                    front = -(w0 + w1).normalized() * width * 0.18
                    pts = [flip(p0 + front), flip(p1 + front), flip(p1 + UP * thick * face), flip(p0 + UP * thick * face)]
                    tone = 0.75 if part == "high" else 0.5
                    self.quad(n1, pts, [self.ink(name, tone, 0.2), self.ink(name, tone, 0.8), self.ink(name, tone + 0.2, 0.8), self.ink(name, tone + 0.2, 0.2)], [flip(front.normalized() + UP * face * 0.6)] * 2 + [UP * face] * 2)
                    self.quad(n1, [pts[3], pts[2], flip(e1 + UP * thick * 0.3 * face), flip(e0 + UP * thick * 0.3 * face)], [self.ink(name, tone + 0.2, 0.2), self.ink(name, tone + 0.2, 0.8), self.ink(name, tone - 0.25, 0.8), self.ink(name, tone - 0.25, 0.2)], [UP * face] * 4)

    def tail(self, foot, long, count, spread, wide, over, under, fork=0.0, blunt=0.65):
        for k in range(count):
            t = k / (count - 1) * 2 - 1
            a = math.radians(spread * t)
            reach = long * (1 + fork * (abs(t) - 0.5))
            at = Vector(foot)
            self.feather("body", at + Vector((t * wide * 0.8, 0, 0)), at + Vector((math.sin(a) * reach, math.cos(a) * reach, 0)), wide, over, under, 0.5 + 0.1 * (k % 2), 0.0016 * k * wide / 0.02, blunt)

    def ball(self, at, r, ink, light=0.5, node="body"):
        at = Vector(at)
        rows = [[at + r * Vector((math.cos(a) * math.cos(e), math.sin(a) * math.cos(e), math.sin(e))) for a in (k * math.pi / 3 for k in range(7))] for e in (-1.57, -0.5, 0.5, 1.57)]
        for p, q in zip(rows, rows[1:]):
            for k in range(6):
                pts = [p[k], p[k + 1], q[k + 1], q[k]]
                self.quad(node, pts, [self.ink(ink, light + 0.4 * (x - at).z / r) for x in pts], [x - at + UP * 1e-6 for x in pts])

    def done(self, joints):
        image, made = self.paint(), {}
        for node, (v, f, uv, n) in self.parts.items():
            home = Vector(joints.get(node, (0, 0, 0)))
            made[node] = patch(node, [tuple(Vector(p) - home) for p in v], f, uv, image, 0.6, n)
        first = made["body"].data.materials[0]
        for node, ob in made.items():
            ob.data.materials[0] = first
            over = "wing" + node[3:] if node.startswith("tip") else "body" if node != "body" else None
            if over:
                ob.parent = made[over]
                ob.location = Vector(joints[node]) - Vector(joints.get(over, (0, 0, 0)))
        return list(made.values())


def joints(shoulder, wrist=None):
    found = {}
    for s, side in ((-1, "left"), (1, "right")):
        found["wing_" + side] = (s * shoulder[0], shoulder[1], shoulder[2])
        if wrist:
            found["tip_" + side] = (s * wrist[0], wrist[1], wrist[2])
    return found


def swift():
    """A sickle in the sky: 0.42 m from tip to tip."""
    b = Bird({"back": ("#17130F", "#5A4C40"), "under": ("#1C1712", "#6A5C4E"), "quill": ("#14100D", "#453A31"), "throat": ("#A79C8C", "#EDE5D8"), "eye": ("#050403", "#2A2522")})
    b.loft([(-0.088, 0, 0.001, 0.001, "eye", "eye"), (-0.080, 0.001, 0.007, 0.005, "back", "throat"), (-0.066, 0.002, 0.014, 0.012, "back", "throat"), (-0.045, 0.002, 0.018, 0.016, "back", "under"), (-0.010, 0, 0.020, 0.018, "back", "under"), (0.030, 0, 0.013, 0.011, "back", "under"), (0.062, 0.001, 0.004, 0.003, "back", "under")], 8)
    shoulder, wrist = (0.014, -0.034, 0.004), (0.060, -0.050, 0.005)
    for s in (-1, 1):
        b.wing(s, shoulder, wrist, (0.105, -0.038, 0.005), 3, 6, (0.045, 0.055, 0.125), ("back", "under", "quill", "quill", "quill", "quill"), 0.025, False, 0.6, 66, 0.35)
        b.ball((s * 0.0115, -0.070, 0.005), 0.003, "eye", 0.4)
    b.tail((0, 0.045, 0.001), 0.050, 6, 17, 0.010, "quill", "quill", 0.5, 0.3)
    return b.done(joints(shoulder))


def goose():
    """A barnacle goose: black neck, white face, grey wings barred with black. 1.4 m from tip to tip."""
    b = Bird({"black": ("#0B0B0C", "#3A393B"), "white": ("#A9A79F", "#FFFDF6"), "grey": ("#4A5058", "#B9C0C6"), "bar": ("#1E2024", "#6A7078"), "pale": ("#8D9094", "#E9EAEA"), "quill": ("#17181A", "#4C4F53")})
    b.loft([(-0.420, 0.030, 0.004, 0.004, "black", "black"), (-0.400, 0.033, 0.012, 0.012, "black", "black"), (-0.378, 0.040, 0.021, 0.024, "white", "white"), (-0.345, 0.042, 0.026, 0.030, "black", "white"), (-0.315, 0.034, 0.022, 0.025, "black", "black"), (-0.250, 0.018, 0.021, 0.023, "black", "black"), (-0.190, 0.006, 0.032, 0.036, "black", "black"),
            (-0.130, -0.004, 0.062, 0.062, "grey", "black"), (-0.060, -0.010, 0.084, 0.080, "grey", "pale"), (0.040, -0.008, 0.086, 0.080, "grey", "pale"), (0.130, -0.002, 0.062, 0.056, "bar", "white"), (0.200, 0.006, 0.034, 0.028, "white", "white"), (0.250, 0.008, 0.008, 0.008, "white", "white")], 12)
    shoulder, wrist = (0.062, -0.105, 0.030), (0.330, -0.165, 0.032)
    for s in (-1, 1):
        b.wing(s, shoulder, wrist, (0.520, -0.125, 0.032), 6, 7, (0.215, 0.185, 0.245), ("grey", "pale", "bar", "pale", "quill", "bar"), 0.066, True, 0.62, 72, 0.6)
        b.ball((s * 0.0235, -0.372, 0.046), 0.005, "black", 0.3)
    b.tail((0, 0.185, 0.008), 0.125, 6, 24, 0.050, "black", "black")
    return b.done(joints(shoulder, wrist))


def cockatoo():
    """A sulphur-crested cockatoo, 1.0 m from tip to tip: white, and yellow under its wings and on its head."""
    b = Bird({"white": ("#BDBCB4", "#FFFFFA"), "yellow": ("#D9A514", "#FFE24A"), "cream": ("#E3D27E", "#FFF9D8"), "beak": ("#1B1A1B", "#4E4C4E"), "shade": ("#9C9C9C", "#F2F2EC")})
    b.loft([(-0.200, -0.020, 0.003, 0.004, "beak", "beak"), (-0.196, -0.004, 0.012, 0.017, "beak", "beak"), (-0.180, 0.008, 0.018, 0.024, "white", "white"), (-0.158, 0.014, 0.030, 0.032, "white", "white"), (-0.128, 0.010, 0.034, 0.035, "white", "white"), (-0.095, 0.003, 0.036, 0.037, "white", "white"), (-0.050, -0.003, 0.050, 0.050, "white", "white"), (0.010, -0.004, 0.053, 0.052, "white", "white"), (0.080, 0, 0.038, 0.034, "white", "white"), (0.135, 0.004, 0.018, 0.014, "white", "cream"), (0.160, 0.005, 0.005, 0.004, "white", "cream")], 12)
    shoulder, wrist = (0.036, -0.075, 0.022), (0.205, -0.125, 0.024)
    for s in (-1, 1):
        b.wing(s, shoulder, wrist, (0.345, -0.085, 0.024), 5, 7, (0.185, 0.175, 0.185), ("white", "cream", "white", "yellow", "white", "cream"), 0.055, True, 0.7, 74, 0.75)
        b.ball((s * 0.0285, -0.170, 0.020), 0.0058, "beak", 0.2)
    b.tail((0, 0.120, 0.004), 0.150, 7, 26, 0.046, "white", "yellow", 0, 0.8)
    # The crest lies back in flight, and curls up at its end.
    for k in range(6):
        foot = Vector((0, -0.170 + 0.010 * k, 0.040 + 0.001 * k))
        for s in (-1, 1):
            tip = foot + Vector((s * 0.008, 0.075 - 0.004 * k, 0.036 + 0.003 * k))
            mid = foot.lerp(tip, 0.6) - UP * 0.008
            side = Vector((0, -0.4, 1)).normalized() * 0.007
            b.quad("body", [foot - side, foot + side, mid + side, mid - side], [b.ink("yellow", q) for q in (0.3, 0.3, 0.8, 0.8)], [Vector((s, 0, 0.5))] * 4)
            b.tri("body", [mid - side, mid + side, tip], [b.ink("yellow", q) for q in (0.8, 0.8, 1)], [Vector((s, 0, 0.5))] * 3)
    return b.done(joints(shoulder, wrist))


def eagle():
    """A white-tailed eagle, the flying barn door: 2.4 m from tip to tip, with seven fingers at each."""
    b = Bird({"brown": ("#2A1D12", "#86684A"), "dark": ("#1C130C", "#5C452F"), "pale": ("#6B543A", "#CDB38C"), "white": ("#B4AFA2", "#FFFEF8"), "yellow": ("#A97A12", "#F6CF48"), "quill": ("#120D09", "#3F3126")})
    b.loft([(-0.400, -0.026, 0.004, 0.005, "yellow", "yellow"), (-0.392, -0.006, 0.012, 0.022, "yellow", "yellow"), (-0.355, 0.006, 0.020, 0.027, "yellow", "yellow"), (-0.335, 0.010, 0.034, 0.036, "pale", "pale"), (-0.290, 0.010, 0.044, 0.044, "pale", "pale"), (-0.230, 0.004, 0.052, 0.052, "pale", "pale"), (-0.160, -0.004, 0.082, 0.076, "brown", "brown"), (-0.050, -0.012, 0.100, 0.094, "brown", "dark"), (0.080, -0.010, 0.088, 0.080, "brown", "dark"), (0.200, 0, 0.054, 0.044, "dark", "dark"), (0.290, 0.004, 0.018, 0.014, "white", "white"), (0.310, 0.004, 0.004, 0.004, "white", "white")], 12)
    shoulder, wrist = (0.070, -0.150, 0.040), (0.560, -0.215, 0.046)
    for s in (-1, 1):
        b.wing(s, shoulder, wrist, (0.800, -0.150, 0.046), 13, 10, (0.400, 0.405, 0.440), ("brown", "dark", "dark", "quill", "quill", "quill"), 0.082, True, 0.55, 76, 0.7)
        b.ball((s * 0.031, -0.343, 0.022), 0.007, "quill", 0.2)
    b.tail((0, 0.250, 0.006), 0.225, 10, 36, 0.064, "white", "white", -0.25, 0.8)
    return b.done(joints(shoulder, wrist))


def hummingbird():
    """A sparkling violetear, 0.14 m long with its bill: green like metal, blue on the breast and over the ear."""
    b = Bird({"green": ("#0A2E1C", "#3FA862"), "blue": ("#123A5E", "#2F86B8"), "violet": ("#2E1466", "#8F5CE0"), "bill": ("#0A0908", "#38332E"), "tail": ("#0E3A52", "#3FB0C8"), "wing": ("#2E2A2E", "#8C8790"), "white": ("#D8D8D8", "#FFFFFF")})
    b.loft([(-0.086, 0.012, 0.0003, 0.0003, "bill", "bill"), (-0.070, 0.0145, 0.0009, 0.0009, "bill", "bill"), (-0.054, 0.0160, 0.0016, 0.0017, "bill", "bill"), (-0.050, 0.0162, 0.0046, 0.0045, "green", "green"), (-0.043, 0.0168, 0.0086, 0.0084, "green", "violet"), (-0.034, 0.0158, 0.0095, 0.0092, "green", "green"), (-0.025, 0.0110, 0.0092, 0.0098, "green", "blue"), (-0.012, 0.0030, 0.0128, 0.0128, "green", "blue"), (0.002, -0.0060, 0.0122, 0.0120, "green", "green"), (0.016, -0.0130, 0.0078, 0.0076, "green", "green"), (0.026, -0.0165, 0.0038, 0.0036, "green", "green")], 14)
    shoulder = (0.0085, -0.014, 0.0095)
    for s in (-1, 1):
        b.wing(s, shoulder, (0.019, -0.019, 0.0095), (0.036, -0.016, 0.0095), 3, 8, (0.016, 0.024, 0.044), ("green", "wing", "wing", "wing", "wing", "wing"), 0.0085, False, 0.7, 74, 0.5)
        # A violet ear, and an eye with a light in it.
        for k in range(5):
            foot = Vector((s * 0.0088, -0.041 + 0.002 * k, 0.0165 - 0.001 * (k % 2)))
            tip = foot + Vector((s * 0.0035, 0.0095, -0.0015 + 0.001 * k))
            b.tri("body", [foot - UP * 0.0022, foot + UP * 0.0022, tip], [b.ink("violet", 0.5), b.ink("violet", 0.7), b.ink("violet", 1)], [Vector((s, 0, 0.4))] * 3)
        b.ball((s * 0.0078, -0.0452, 0.0185), 0.0019, "bill", 0.2)
        b.ball((s * 0.0090, -0.0462, 0.0195), 0.0006, "white", 0.9)
    v = len(b.parts["body"][0])
    b.tail((0, 0.016, -0.0125), 0.036, 7, 20, 0.0085, "tail", "tail", 0.25, 0.7)
    # The tail hangs down behind it while it stands in the air.
    points = b.parts["body"][0]
    for i in range(v, len(points)):
        x, y, z = points[i]
        points[i] = (x, y, z - (y - 0.016) * 0.55)
    return b.done(joints(shoulder))


def morpho():
    """A blue morpho, 0.15 m from tip to tip: blue like metal above, brown with yellow eyes below."""
    n = 256
    y, x = np.mgrid[0:n, 0:n] / n  # y runs from the front of the wing to its end
    noise = np.random.default_rng(5).normal(0, 1, (n, n, 1))
    fore = [(0.02, 0.46), (0.10, 0.36), (0.30, 0.20), (0.55, 0.09), (0.80, 0.03), (0.93, 0.05), (0.97, 0.13), (0.93, 0.25), (0.86, 0.36), (0.80, 0.45), (0.66, 0.50), (0.40, 0.52), (0.10, 0.54)]
    hind = [(0.02, 0.48), (0.30, 0.46), (0.62, 0.48), (0.78, 0.55), (0.82, 0.66), (0.78, 0.78), (0.68, 0.88), (0.54, 0.95), (0.40, 0.97), (0.26, 0.90), (0.14, 0.76), (0.05, 0.62)]

    def inside(poly):
        """How far a dot is from the edge of the wing, about: positive inside."""
        far, within = np.full((n, n), 9.0), np.zeros((n, n), bool)
        for (ax, ay), (bx, by) in zip(poly, poly[1:] + poly[:1]):
            t = np.clip(((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / ((bx - ax) ** 2 + (by - ay) ** 2), 0, 1)
            far = np.minimum(far, np.hypot(x - ax - t * (bx - ax), y - ay - t * (by - ay)))
            within ^= ((ay > y) != (by > y)) & (x < (bx - ax) * (y - ay) / (by - ay + 1e-9) + ax)
        return np.where(within, far, -far)

    edge = np.where(y < 0.47, inside(fore), np.maximum(inside(hind), inside(fore)))
    root = np.hypot(x, (y - 0.5) * 1.1)
    a = np.arctan2(y - 0.5, x + 0.02)
    vein = np.abs(((a * 7.5) % 1) - 0.5) < 0.03
    c = lambda h: np.array(linear(h)[:3])
    soft = lambda q, low, high: np.clip((q - low) / (high - low), 0, 1)[..., None]
    blue = c("#1238C8") + (c("#58C8FF") - c("#1238C8")) * (0.35 + 0.65 * np.sin(np.clip(root * 3.0, 0, math.pi)) ** 2)[..., None]
    over = blue * (1 - 0.35 * vein[..., None]) * (1 + 0.05 * noise)
    black = c("#08070A")
    margin = 0.05 + 0.13 * np.clip(x - 0.45, 0, 1) * (y < 0.47)
    over = black + (over - black) * soft(edge, margin, margin + 0.035)
    over = c("#2A1C14") + (over - c("#2A1C14")) * soft(root, 0.05, 0.16)
    for px_, py_ in ((0.88, 0.15), (0.86, 0.24), (0.81, 0.33), (0.76, 0.41), (0.74, 0.62), (0.71, 0.74), (0.62, 0.84), (0.50, 0.91)):
        over = over + (c("#F4F4FF") - over) * (1 - soft(np.hypot(x - px_, y - py_), 0.010, 0.018))
    below = c("#5A3A20") * (1 + 0.10 * noise) * (1 - 0.35 * vein[..., None])
    wave = np.abs(np.sin(edge * 60)) < 0.3
    below = np.where((wave & (edge < 0.16))[..., None], c("#A8814E"), below)
    for px_, py_, r in ((0.62, 0.24, 0.055), (0.66, 0.38, 0.045), (0.60, 0.62, 0.065), (0.52, 0.76, 0.060), (0.36, 0.80, 0.055)):
        d = np.hypot(x - px_, y - py_) / r
        for limit, ink in ((1.0, "#E8B93C"), (0.78, "#0C0806"), (0.42, "#7A4A28"), (0.18, "#FFFFFF")):
            below = below + (c(ink) - below) * (1 - soft(d, limit * 0.92, limit))
    # The picture: above on the left, below on the right, and in a corner that no wing covers the black of its body.
    px = np.concatenate([over, below], 1)
    px[:16, :16] = c("#1A120E")
    image = picture("morpho", srgb(np.clip(px[::-1], 0, 1)), (2 * n, n), False)
    half, long = 0.078, 0.088
    made = []
    v, f, uv, normals = [], [], [], []
    stations, sides = [(-0.030, 0.0025), (-0.024, 0.0034), (-0.016, 0.0048), (-0.004, 0.0046), (0.006, 0.0030), (0.022, 0.0026), (0.034, 0.0008)], 6
    for yy, r in stations:
        for k in range(sides):
            t = 2 * math.pi * k / sides
            v.append((r * math.cos(t), yy, r * math.sin(t)))
            normals.append(Vector((math.cos(t), 0, math.sin(t))))
            uv.append((0.01, 0.98))
    for i in range(len(stations) - 1):
        for k in range(sides):
            p, q = i * sides + k, i * sides + (k + 1) % sides
            f += [(p, q, q + sides), (p, q + sides, p + sides)]
    for s in (-1, 1):
        # Feelers with a knob at the end.
        start = len(v)
        for p in ((s * 0.001, -0.029, 0.002), (s * 0.002, -0.029, 0.003), (s * 0.014, -0.050, 0.010)):
            v.append(p)
            normals.append(UP)
            uv.append((0.01, 0.98))
        f += [(start, start + 1, start + 2), (start, start + 2, start + 1)]
    made.append(patch("body", v, f, uv, image, 0.8, normals))
    for s, name in ((-1, "wing_left"), (1, "wing_right")):
        v, f, uv, normals = [], [], [], []
        for poly, lift in ((hind, 0.0), (fore, 0.0008)):
            for face in (1, -1):
                start = len(v)
                centre = (sum(p[0] for p in poly) / len(poly), sum(p[1] for p in poly) / len(poly))
                for wx, wy in [centre] + poly:
                    v.append((s * wx * half, (wy - 0.5) * long, lift + 0.0002 * face))
                    normals.append(UP * face)
                    uv.append(((wx * 0.996 + 0.002 + (0 if face > 0 else 1)) / 2, 1 - wy))
                m = len(poly)
                for k in range(m):
                    t = (start, start + 1 + k, start + 1 + (k + 1) % m)
                    p = [Vector(v[q]) for q in t]
                    f.append(t if (p[1] - p[0]).cross(p[2] - p[0]).z * face > 0 else (t[0], t[2], t[1]))
        ob = patch(name, v, f, uv, image, 0.35, normals)
        ob.data.materials[0] = made[0].data.materials[0]
        ob.parent = made[0]
        ob.location = (s * 0.003, -0.012, 0.004)
        made.append(ob)
    return made


VISITORS = {"toulon": swift, "edinburgh": goose, "tromso": eagle, "quito": hummingbird, "rio": morpho, "melbourne": cockatoo}

if __name__ == "__main__":
    for name in sys.argv[1:] or VISITORS:
        random.seed("visitor " + name)
        clear()
        made = VISITORS[name]()
        bpy.context.view_layer.update()
        export(made, os.path.join(os.environ.get("TO", OUT), f"visitor_{name}.glb"))
