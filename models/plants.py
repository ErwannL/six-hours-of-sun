"""Everything that grows. Leaves are real shapes, not pictures on cards: no edges to flicker in a headset."""
import math
import random

import bpy
import numpy as np
from mathutils import Matrix, Quaternion, Vector

from kit import *
from surfaces import Cloth, relief, soft, srgb

# One shared picture: a column for each kind of leaf, and in each column four rows, from deep shade to light.
TONES = {
    "tree": ("#43672A", "#8EAC52"), "tomato": ("#2E632B", "#6F9E44"), "lettuce": ("#6A9C34", "#C4DB7C"),
    "fern": ("#2C6430", "#74A64C"), "sad": ("#8A7434", "#DABA62"), "stem": ("#5C7A32", "#8CA64C"),
    "fruit": ("#C01A0E", "#F2452B"), "flower": ("#EDE7DA", "#FFFFFF"), "bloom": ("#B01663", "#F761A6"),
    "sun": ("#EE8E00", "#FFCB12"), "seed": ("#2E1A0E", "#6E4522"), "lilac": ("#8E6BC2", "#D0B4F2"),
    "straw": ("#B08D3E", "#F0D994"), "grape": ("#3A1D4E", "#7E4C96"), "red": ("#6E1F2C", "#B4473F"),
    "hedge": ("#2F6130", "#6FA548"), "vine": ("#33601F", "#87A846"), "dead": ("#4B3622", "#9A784A"),
    "oak": ("#7A1F2E", "#C2564A"), "disc": ("#24130A", "#C98A2B"), "grass": ("#3F6426", "#9DBB55"),
    # A leaf that has seen too little sun.
    "pale": ("#8E9C42", "#D2D883"),
}
COLUMNS = list(TONES)
GREEN = ("tree", "tomato", "lettuce", "fern", "sad", "red", "hedge", "vine", "dead", "pale")
ROWS, CELL = 4, 128


def foliage_picture():
    """All the columns, as plain numbers: each model takes with it only those that it wears."""
    rng = np.random.default_rng(4)
    px = np.zeros((ROWS * CELL, len(COLUMNS) * CELL, 3), np.float32)
    v, u = np.mgrid[0:CELL, 0:CELL] / (CELL - 1)
    side = np.abs(u - 0.5) * 2
    veins = np.clip(1 - np.abs(((v * 6 - side * 1.6) % 1) - 0.5) * 9, 0, 1) * (1 - side * 0.7)
    # Between two veins the leaf swells a little, and catches more light on one side.
    swell = np.sin(((v * 6 - side * 1.6) % 1) * 2 * math.pi) * (1 - side * 0.5)
    rib = np.clip(1 - side * 11, 0, 1)
    # A vine leaf has five ribs that spread from its stalk like fingers, with veins between them.
    away, turn = np.hypot(u - 0.5, v - 0.1), np.arctan2(u - 0.5, v - 0.1)
    fingers = np.min([np.abs(turn - a) for a in (0, 0.85, -0.85, 1.75, -1.75)], 0)
    palm_rib = np.clip(1 - fingers * away * 45, 0, 1) * np.clip(1.25 - away, 0, 1)
    palm_veins = np.clip(1 - np.abs(((away * 7 - fingers * 2.2) % 1) - 0.5) * 7, 0, 1)
    palm_swell = np.sin((away * 7 - fingers * 2.2) * 2 * math.pi) * np.clip(fingers * 4, 0, 1)
    for c, name in enumerate(COLUMNS):
        dark, light = (np.array(linear(t)[:3]) for t in TONES[name])
        for row in range(ROWS):
            # Soft patches, not little squares: a leaf may be held before the eyes.
            speck = rng.normal(0, 0.07, (CELL // 4, CELL // 4)).repeat(4, 0).repeat(4, 1)
            for _ in range(3):
                speck = (speck + np.roll(speck, 1, 0) + np.roll(speck, 1, 1) + np.roll(speck, (1, 1), (0, 1))) / 4
            speck = speck + rng.normal(0, 0.012, (CELL, CELL))
            mix = 0.45 + 0.25 * v - 0.2 * side + speck
            if name == "vine":
                mix = 0.42 + 0.25 * palm_rib + 0.12 * palm_veins + 0.10 * palm_swell + 0.2 * away + 1.4 * speck
            elif name in GREEN:
                mix = mix + 0.3 * rib + 0.15 * veins + 0.06 * swell
            if name in ("lettuce", "red"):
                mix = mix + 0.35 * side - 0.1
            if name in ("sun", "bloom"):
                mix = 0.1 + 0.8 * v + 0.2 * side + speck
            if name == "oak":
                # A red lettuce is only red where the sun gets at it: green at its heart, and pale along the rib.
                mix = mix + 0.2 * side
            if name == "seed":
                mix = mix + 0.35 * np.sin(u * 40) * np.sin(v * 40)
            shade = (0.36, 0.60, 0.82, 1.0)[row]
            cell = dark + (light - dark) * np.clip(mix, 0, 1)[..., None]
            if name == "oak":
                heart = np.clip(1.75 - 1.7 * v - 0.8 * side + 3 * speck, 0, 1)[..., None]
                cell = cell + (np.array(linear("#A9C766")[:3]) * (0.7 + 0.5 * mix[..., None]) - cell) * heart
            if name == "disc":
                cell = seed_head(u, v)
            if name in ("sad", "dead"):
                # It dies from its edges inwards, in blotches, and stays green longest along its rib.
                blotch = np.clip((side * 0.7 + v * 0.35 + speck * 9 - 0.62) * 2.6, 0, 1)[..., None]
                cell = cell + (np.array(linear("#5A3D22")[:3]) * (0.8 + 0.5 * mix[..., None]) - cell) * blotch * 0.6
                if name == "sad":
                    alive = np.clip(1 - side * 2.2 - v * 0.5 + speck * 5, 0, 1)[..., None]
                    cell = cell + (np.array(linear("#6F8240")[:3]) - cell) * alive * 0.75
            cell = cell * shade
            px[row * CELL : (row + 1) * CELL, c * CELL : (c + 1) * CELL] = cell
    return srgb(px)


def seed_head(u, v):
    """The face of a sunflower: seeds in two sets of spirals, green and closed in the middle, in bloom at the rim."""
    count, x, y = 330, (u - 0.5) / 0.46, (v - 0.5) / 0.46
    i = np.arange(count) + 0.5
    r, a = np.sqrt(i / count), i * math.pi * (3 - math.sqrt(5))
    far = np.hypot(x[..., None] - r * np.cos(a), y[..., None] - r * np.sin(a)).min(-1) * math.sqrt(count)
    at = np.hypot(x, y)
    ring = np.array([linear(c)[:3] for c in ("#8C9440", "#6E5A22", "#3A1E0E", "#4A2810", "#B8761E", "#D99A2A")])
    colour = np.stack([np.interp(at, (0, 0.25, 0.42, 0.68, 0.86, 1), ring[:, k]) for k in range(3)], -1)
    return colour * (1.35 - 1.0 * np.clip(far - 0.15, 0, 0.95))[..., None]


class Plant:
    """Collects leaves and stems into one mesh."""

    def __init__(self):
        self.v, self.f, self.uv, self.n = [], [], [], []
        self.thin = []
        # Leaves lie down on what is under them: (half width, half depth, height of the soil).
        self.soil = None

    def rest(self, p):
        if self.soil and p.z < self.soil[2] + 0.05:
            p.x = min(max(p.x, 0.02 - self.soil[0]), self.soil[0] - 0.02)
            p.y = min(max(p.y, 0.02 - self.soil[1]), self.soil[1] - 0.02)
            p.z = max(p.z, self.soil[2] + random.uniform(0.012, 0.024))
        return p

    def cell(self, kind, light, u, v):
        row = min(int(max(light, 0) * ROWS), ROWS - 1)
        pad = 0.04
        u, v = pad + u * (1 - 2 * pad), pad + v * (1 - 2 * pad)
        return ((COLUMNS.index(kind) + u) / len(COLUMNS), (row + v) / ROWS)

    def leaf(self, at, way, face, long, wide, kind, light, bend=0.3, fold=0.15, steps=3, tip=0.0, round_from=None, frill=0.0, lobes=0.0, belly=0.42):
        """A leaf from [at] towards [way], its upper side to [face]. [bend] lets its end hang."""
        way = Vector(way).normalized()
        across = way.cross(Vector(face)).normalized()
        up = across.cross(way).normalized()
        start = len(self.v)
        if steps == 1:
            # The cheapest leaf that still looks like one: two triangles, folded along the middle.
            hang = Vector((0, 0, -bend * long))
            for u, v, p in (
                (0.5, 0, Vector()),
                (1, 0.45, way * long * belly + across * wide / 2 + up * fold * wide + hang * 0.2),
                (0.5, 1, way * long + hang),
                (0, 0.45, way * long * belly - across * wide / 2 + up * fold * wide + hang * 0.2),
            ):
                p = self.rest(Vector(at) + p)
                self.v.append(p)
                self.uv.append(self.cell(kind, light, u, v))
                self.n.append(((p - Vector(round_from)).normalized() * 0.7 + up * 0.3 if round_from else up + Vector((0, 0, 0.6))).normalized())
            self.thin += [(start, start + 1, start + 2), (start, start + 2, start + 3)]
            return
        for i in range(steps + 1):
            t = i / steps
            half = wide / 2 * (math.sin(math.pi * min(t * 0.86 + 0.09, 1)) ** 0.8 if i < steps else tip)
            half *= 1 + lobes * (1 if i % 2 else -1)
            # The light follows the bend of the leaf, and rolls over its two halves.
            ahead = way * (1 - 0.3 * bend * t) - Vector((0, 0, 2 * bend * t))
            top = across.cross(ahead).normalized()
            mid = Vector(at) + way * long * t * (1 - 0.15 * bend * t) - Vector((0, 0, 1)) * bend * long * t * t
            for s in (-1, 0, 1):
                wave = frill * random.uniform(-1, 1) * long if s else 0
                p = mid + across * half * s + up * (abs(s) * half * fold * 2 + wave)
                p = self.rest(p)
                self.v.append(p)
                self.uv.append(self.cell(kind, light, (s + 1) / 2, t))
                # Leaves of one crown share its round light, or it sparkles like broken glass.
                n = (p - Vector(round_from)).normalized() * 0.75 + up * 0.25 if round_from else top + across * s * 0.4 + Vector((0, 0, 0.45))
                self.n.append(n.normalized())
        for i in range(steps):
            a = start + i * 3
            for s in (0, 1):
                self.thin.append((a + s, a + s + 1, a + s + 4, a + s + 3))

    def star(self, at, way, long, wide, kind, light, face=(0, 0, 1), bend=0.35):
        """One tip of a green star or a petal, seen from its [face] only."""
        way, face = Vector(way).normalized(), Vector(face).normalized()
        across = way.cross(face).normalized()
        start = len(self.v)
        for u, v in ((0, 0), (0.5, 0.5), (0, 1), (-0.5, 0.5)):
            p = Vector(at) + way * long * v + across * wide * u - face * bend * long * v * v
            self.v.append(p)
            self.uv.append(self.cell(kind, light, u + 0.5, v))
            self.n.append((face + across * u * 0.5 + way * v * 0.4).normalized())
        self.f += [(start, start + 1, start + 2), (start, start + 2, start + 3)]

    def blade(self, at, tip, wide, kind, light):
        """A blade of grass: one triangle, for either side."""
        at, tip = Vector(at), Vector(tip)
        across = (tip - at).cross(rand_dir()).normalized() * wide / 2
        start = len(self.v)
        for p, u, v in ((at - across, 0.2, 0), (at + across, 0.8, 0), (tip, 0.5, 1)):
            self.v.append(p)
            self.uv.append(self.cell(kind, light, u, v))
            self.n.append((Vector((0, 0, 1)) + (tip - at).normalized() * 0.3).normalized())
        self.thin.append((start, start + 1, start + 2))

    def oval(self, at, way, face, long, wide, kind, light, bend=0.2, round_from=None, under=True):
        """A small leaf with a round outline, in four triangles. Without [under] it has no underside."""
        way = Vector(way).normalized()
        across = way.cross(Vector(face)).normalized()
        up = across.cross(way).normalized()
        start = len(self.v)
        for u, v in ((0, 0), (0.42, 0.24), (0.40, 0.62), (0, 1), (-0.40, 0.62), (-0.42, 0.24)):
            p = Vector(at) + way * long * v + across * wide * u * 1.1 + up * wide * abs(u) * 0.3 - Vector((0, 0, bend * long * v * v))
            p = self.rest(p)
            n = (p - Vector(round_from)).normalized() * 0.75 + up * 0.25 if round_from else up + across * u * 0.9 + Vector((0, 0, 0.4))
            self.v.append(p)
            self.uv.append(self.cell(kind, light, u + 0.5, v))
            self.n.append(n.normalized())
        faces = [tuple(start + k for k in t) for t in ((0, 1, 5), (1, 2, 5), (2, 4, 5), (2, 3, 4))]
        if under:
            self.thin += faces
        else:
            self.f += faces

    def ruffle(self, at, a, rise, curl, long, wide, kind, light, frill=0.09, loose=0.45):
        """A broad leaf of lettuce towards the angle [a]: it starts as steep as [rise], in radians, and bends by [curl]
        until its end. Its margin has more cloth than room, and lies in waves."""
        rows, half = 5, 2
        out, across = flat(a), flat(a + math.pi / 2)
        grid, spot, phase = [], Vector(at), random.uniform(0, 6)
        for i in range(rows + 1):
            t = i / rows
            e = rise + curl * t
            ahead, up = out * math.cos(e) + Vector((0, 0, math.sin(e))), out * -math.sin(e) + Vector((0, 0, math.cos(e)))
            if i:
                spot = spot + ahead * long / rows
            broad = wide / 2 * (0.24 + 0.76 * math.sin(math.pi * min(0.1 + t * 0.62, 0.6))) * (1 if i < rows else 0.72)
            line = []
            for j in range(-half, half + 1):
                s = j / half
                wave = frill * long * (abs(s) ** 1.5 * math.sin(phase + i * 2.0 + s * 1.7) + (0.5 * math.sin(phase + j * 2.6) if i == rows else 0)) * min(1, t * 1.8)
                # Rounded at the end, hollow like a hand.
                line.append(self.rest(spot + across * broad * s - ahead * long * 0.13 * s * s * t + up * (wave + loose * broad * s * s)))
            grid.append(line)
        start, wide_ = len(self.v), 2 * half + 1
        for i, line in enumerate(grid):
            for j, p in enumerate(line):
                along = grid[min(i + 1, rows)][j] - grid[max(i - 1, 0)][j]
                side = line[min(j + 1, 2 * half)] - line[max(j - 1, 0)]
                self.v.append(p)
                self.uv.append(self.cell(kind, light, j / (2 * half), i / rows))
                self.n.append((along.cross(side).normalized() + Vector((0, 0, 0.35))).normalized())
        for i in range(rows):
            for j in range(2 * half):
                k = start + i * wide_ + j
                self.thin.append((k, k + wide_, k + wide_ + 1, k + 1))

    # Half the outline of a vine leaf, from its stalk to its tip: (aside, along). Its corners all see the stalk.
    PALM = ((0.40, -0.04), (0.39, 0.22), (0.56, 0.46), (0.27, 0.56))

    def palm(self, at, way, face, long, light, bend=0.3, cup=0.12, whole=True):
        """The leaf of a vine, with its five points. Without [whole], three of them, in fewer triangles."""
        way = Vector(way).normalized()
        across = way.cross(Vector(face)).normalized()
        up = across.cross(way).normalized()
        half = [q for i, q in enumerate(self.PALM) if whole or i != 1]
        rim = half + [(0, 1.0)] + [(-u, v) for u, v in half[::-1]]
        start = len(self.v)
        wave = random.uniform(-1, 1)
        for i, (u, v) in enumerate([(0, 0.1), *rim]):
            # Every point hangs a little, and the bays between them stand up.
            far = math.hypot(u, v)
            lift = cup * (1 if (abs(u), v) in ((0.39, 0.22), (0.27, 0.56)) else -0.4) * far + 0.05 * wave * u
            p = self.rest(Vector(at) + (across * u + way * (v - 0.1) + up * lift) * long - Vector((0, 0, bend * long * far * far * 0.6)))
            self.v.append(p)
            self.uv.append(self.cell("vine", light, 0.5 + u * 0.85, 0.04 + 0.92 * max(v, 0)))
            self.n.append((up + across * u * 0.8 + way * (v - 0.4) * 0.4 + Vector((0, 0, 0.45))).normalized())
        self.thin += [(start, start + k, start + k + 1) for k in range(1, len(rim))]

    def stem(self, points, radii, kind="stem", light=0.6, sides=5):
        start, a = len(self.v), None
        for i, (p, r) in enumerate(zip(points, radii)):
            ahead = (Vector(points[min(i + 1, len(points) - 1)]) - Vector(points[max(i - 1, 0)])).normalized()
            a = a or ahead.orthogonal()
            b = ahead.cross(a).normalized()
            a = b.cross(ahead)
            for s in range(sides):
                t = 2 * math.pi * s / sides
                out = a * math.cos(t) + b * math.sin(t)
                self.v.append(Vector(p) + out * r)
                self.n.append(out)
                self.uv.append(self.cell(kind, light, 0.3 + 0.4 * s / sides, i / max(len(points) - 1, 1)))
        for i in range(len(points) - 1):
            for s in range(sides):
                n = (s + 1) % sides
                self.f.append((start + i * sides + s, start + i * sides + n, start + (i + 1) * sides + n, start + (i + 1) * sides + s))

    def ball(self, at, r, kind, light=0.9, rings=6, sides=9, tall=0.9):
        start = len(self.v)
        for i in range(rings + 1):
            t = math.pi * i / rings
            for s in range(sides + 1):
                p = 2 * math.pi * s / sides
                n = Vector((math.sin(t) * math.cos(p), math.sin(t) * math.sin(p), math.cos(t)))
                self.v.append(Vector(at) + Vector((n.x * r, n.y * r, n.z * r * tall)))
                self.n.append(n)
                self.uv.append(self.cell(kind, light, s / sides, 1 - i / rings))
        for i in range(rings):
            for s in range(sides):
                a = start + i * (sides + 1) + s
                if i < rings - 1:
                    self.f.append((a, a + sides + 1, a + sides + 2))
                if i:
                    self.f.append((a, a + sides + 2, a + 1))

    def done(self, name, image, rough=0.6):
        # A leaf gets a second face of its own instead of one drawn from both sides: that would turn its
        # light round as well, and half the crown would go black.
        count = len(self.v)
        self.f += self.thin + [tuple(count + i for i in reversed(face)) for face in self.thin]
        self.v, self.uv, self.n = self.v * 2, self.uv * 2, self.n * 2
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata([tuple(p) for p in self.v], [], self.f)
        worn = sorted({int(u * len(COLUMNS)) for u, _ in self.uv})
        wide = 2 ** math.ceil(math.log2(len(worn)))
        columns = np.concatenate([image[:, c * CELL : (c + 1) * CELL] for c in (worn * wide)[:wide]], 1)
        place = {c: i for i, c in enumerate(worn)}
        layer = mesh.uv_layers.new(name="UVMap")
        for loop in mesh.loops:
            u, v = self.uv[loop.vertex_index]
            c = int(u * len(COLUMNS))
            layer.data[loop.index].uv = ((place[c] + u * len(COLUMNS) - c) / wide, v)
        mesh.shade_smooth()
        mesh.normals_split_custom_set_from_vertices([tuple(n) for n in self.n])
        ob = bpy.data.objects.new(name, mesh)
        bpy.context.collection.objects.link(ob)
        bpy.context.view_layer.objects.active = ob
        ob.data.validate()
        return finish(ob, {"colour": picture("foliage", columns, (wide * CELL, ROWS * CELL), False), "roughness": rough})


def rand_dir():
    z, a = random.uniform(-1, 1), random.uniform(0, 2 * math.pi)
    r = math.sqrt(1 - z * z)
    return Vector((r * math.cos(a), r * math.sin(a), z))


def bark_picture(size=1024):
    """Old bark, repeating: plates between deep cracks that run up the trunk, with lichen on the plates."""
    c = Cloth(size, 41)
    px, py = c.grain(3, 12, 1.0) * 6, c.grain(3, 12, 1.0) * 6
    cracks = np.abs(c.bend(c.grain(9, 46, 0.5, 1.0, 9.0), px, py))
    cross = np.abs(c.bend(c.grain(9, 40, 0.5, 2.5, 1.0), py, px))
    fibre, sand, broad = c.bend(c.grain(30, 240, 0.4, 1.0, 9.0), px, py), c.grain(120, 420, 0.2), c.grain(2, 9, 1.0)
    plate = soft(cracks, 0.03, 0.55) * (0.75 + 0.25 * soft(cross, 0.02, 0.25))
    high = 0.008 * plate + 0.0012 * fibre * plate + 0.0004 * sand
    deep, mid, pale, moss, lichen = (np.array(linear(h)[:3]) for h in ("#1E1610", "#5E4C3B", "#94826B", "#5F6638", "#A3A78C"))
    ink = mid + (pale - mid) * np.clip(0.45 + 0.28 * fibre + 0.15 * broad, 0, 1)[..., None]
    ink = ink + (moss - ink) * (soft(broad, 0.7, 2.2) * 0.5)[..., None]
    ink = ink + (lichen - ink) * (soft(c.grain(9, 60, 0.6), 1.7, 2.2) * plate * 0.7)[..., None]
    ink = deep + (ink * (1 + 0.07 * sand)[..., None] - deep) * soft(plate, 0.05, 0.75)[..., None]
    return picture("bark", srgb(ink), (size, size), False), picture("bark_normal", relief(high, 0.9)[::2, ::2], (size // 2, size // 2), True)


class Wood:
    """Trunk and limbs in one repeating picture of bark, 0.9 m of it, sharp for somebody who stands before the tree."""

    def __init__(self):
        self.v, self.f, self.uv, self.n = [], [], [], []

    def limb(self, points, radii, sides, times, flare=None):
        """[times]: how often the picture runs around it. [flare] makes roots: how much wider at an angle and a height."""
        start, a, along = len(self.v), None, random.random()
        for i, (p, r) in enumerate(zip(points, radii)):
            ahead = (Vector(points[min(i + 1, len(points) - 1)]) - Vector(points[max(i - 1, 0)])).normalized()
            a = a or (ahead.orthogonal() if abs(ahead.z) < 0.99 else Vector((1, 0, 0)))
            b = ahead.cross(a).normalized()
            a = b.cross(ahead)
            along += (Vector(p) - Vector(points[i - 1])).length / 0.9 if i else 0
            for s in range(sides + 1):
                t = 2 * math.pi * s / sides
                out = a * math.cos(t) + b * math.sin(t)
                self.v.append(Vector(p) + out * r * (1 + (flare(t, p[2]) if flare else 0)))
                self.uv.append((s / sides * times, along))
                self.n.append((out + Vector((0, 0, 0.5 if flare and p[2] < 0.2 else 0))).normalized())
        row = sides + 1
        self.f += [(start + i * row + s, start + i * row + s + 1, start + (i + 1) * row + s + 1, start + (i + 1) * row + s) for i in range(len(points) - 1) for s in range(sides)]

    def done(self, name):
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata([tuple(p) for p in self.v], [], self.f)
        layer = mesh.uv_layers.new(name="UVMap")
        for loop in mesh.loops:
            layer.data[loop.index].uv = self.uv[loop.vertex_index]
        mesh.shade_smooth()
        mesh.normals_split_custom_set_from_vertices([tuple(n) for n in self.n])
        ob = bpy.data.objects.new(name, mesh)
        bpy.context.collection.objects.link(ob)
        colour, normal = bark_picture()
        return finish(ob, {"colour": colour, "normal": normal, "roughness": 0.95})


def tree(image):
    """The crown fills the ball that casts the shade in the rules: 1.5 m around a point 3.5 m up."""
    centre, size = Vector((0, 0, 3.5)), 1.5
    wood_ = Wood()
    turns = [i * 1.26 + random.uniform(-0.3, 0.3) for i in range(5)]

    def roots(t, z):
        near = max(math.cos(min(abs((t - a + math.pi) % (2 * math.pi) - math.pi) * 2.2, math.pi)) for a in turns)
        return math.exp(-max(z, 0) / 0.13) * (0.35 + 0.75 * near) + 0.035 * math.sin(3 * t + z * 1.7)

    heights = (-0.05, 0.02, 0.09, 0.18, 0.32, 0.55, 0.9, 1.35, 1.85, 2.4, 3.1, 3.9)
    girth = (0.19, 0.18, 0.17, 0.16, 0.153, 0.146, 0.14, 0.133, 0.13, 0.105, 0.075, 0.03)
    wood_.limb([(0.05 * math.sin(z * 2.2), 0.04 * math.sin(z * 1.6 + 1) - 0.03, z) for z in heights], girth, 18, 1, roots)
    for i in range(14):
        a = i * 2.4 + random.uniform(-0.3, 0.3)
        low = 1.75 + 1.7 * i / 14
        out = random.uniform(0.8, 1.15) * (1 if 2 < i < 11 else 0.8)
        end = Vector((math.cos(a) * out, math.sin(a) * out, low + random.uniform(0.6, 1.1)))
        start = Vector((0.02, 0, low - 0.05))
        third = start.lerp(end, 0.3) + Vector((0, 0, -0.07))
        if i < 5:
            # The lowest limbs carry most of the crown, and are seen from below: they leave the trunk in a wide fork.
            start = Vector((0.02, 0, low - 0.25))
            wood_.limb([start, start.lerp(end, 0.25) + Vector((0, 0, -0.03)), start.lerp(end, 0.6) + Vector((random.uniform(-0.07, 0.07), random.uniform(-0.07, 0.07), 0.05)), end + Vector((0, 0, 0.15))], [0.1, 0.075, 0.05, 0.016], 8, 0.5)
            continue
        wood_.limb([start, third, start.lerp(end, 0.65) + Vector((random.uniform(-0.06, 0.06), random.uniform(-0.06, 0.06), -0.03)), end], [0.075, 0.05, 0.034, 0.012], 7, 0.4)
    # Somebody has hung a box for the robin.
    front, boards = Vector((0.03, -0.24, 1.55)), wood("#D9B27C", "#94683C", "Z", 0.1)
    house = [box((0.2, 0.16, 0.3), front, boards)]
    house.append(box((0.27, 0.25, 0.03), front + Vector((0, -0.02, 0.17)), painted("#4E7F86"), turn=Matrix.Rotation(0.25, 3, "X")))
    house.append(lathe([(0.032, 0), (0.032, 0.012)], front + Vector((0, -0.075, 0.05)), plain("#1A120C", 0.9), 10, Matrix.Rotation(math.pi / 2, 3, "X")))
    house.append(tube([front + Vector((0, -0.07, -0.03)), front + Vector((0, -0.15, -0.03))], [0.009, 0.009], boards, 5))
    house_ob = bake(join(house, "nest_box"), 256, 32)

    p = Plant()
    # The dark heart of the crown: where leaves would hide one another, and no light comes through.
    for _ in range(9):
        d = rand_dir()
        p.ball(centre + d * 0.36, random.uniform(0.4, 0.5), "tree", 0.1, 5, 8)
    # A crown is made of boughs, each with a round top in the light and a dark hollow under it. They fill the ball,
    # and the hollows between them let the eye see that it is no ball.
    boughs = 16
    for i in range(boughs):
        z = 1 - 2 * (i + 0.5) / boughs
        r = math.sqrt(1 - z * z)
        d = (Vector((r * math.cos(i * 2.4), r * math.sin(i * 2.4), z)) + rand_dir() * 0.2).normalized()
        big = random.uniform(0.5, 0.64)
        c, tone, lump = centre + d * (size - big), random.uniform(-0.1, 0.1), random.uniform(0, 6)
        # What hangs before the eyes of somebody under the tree is smaller and finer.
        low = z < -0.25
        for _ in range(610 if low else 515):
            q = rand_dir()
            if q.dot(d) < -0.35:
                continue
            swell = 1 + 0.13 * math.sin(q.x * 5 + lump) * math.sin(q.y * 5 + 2 * lump) + 0.06 * math.sin(q.z * 9 + lump)
            deep = random.random() ** 2.2
            at = c + q * big * swell * (1 - 0.45 * deep)
            off = at - centre
            far = off.length / size
            if far > 0.985 or far < 0.45:
                continue
            light = (0.62 if low else 0.52) + tone + 0.34 * q.z - 0.5 * deep + 0.5 * (far - 0.85) + 0.08 * off.z / size + random.uniform(-0.13, 0.15)
            # Leaves hang over one another like tiles: away from the bough and a little down.
            way = (q * 0.55 + rand_dir() * 0.75 + Vector((0, 0, -0.45))).normalized()
            long = random.uniform(0.1, 0.15) if low else random.uniform(0.125, 0.19)
            face = q + Vector((0, 0, 0.7)) + rand_dir() * 0.5
            soul = c.lerp(centre, 0.15) - Vector((0, 0, 0.3))
            if deep > 0.12 and not low:
                p.leaf(at, way, face, long, long * 0.62, "tree", max(light, 0.02), 0.25, 0.12, 1, round_from=soul)
            else:
                p.oval(at, way, face, long, long * 0.6, "tree", max(light, 0.02), 0.3, soul, under=off.z < size * 0.2)
    return [wood_.done("trunk"), house_ob, p.done("leaves", image, 0.95)]


SPOTS = [(x, y) for x in (-0.48, 0.0, 0.48) for y in (-0.23, 0.23)]
GROUND = 0.215


def bedding():
    """A plant that keeps its leaves between the boards of the bed."""
    p = Plant()
    p.soil = (0.7, 0.45, GROUND)
    return p


def flat(a, rise=0.0):
    return Vector((math.cos(a), math.sin(a), rise))


# A bed that is not well shows why. With too little sun it is [PALE]: long, limp and nearly without colour. With too much it
# is [DRY]: small and brown, its leaves rolled up. No crop knows both but lettuce, strawberries and mint.
PALE, DRY = "pale", "dry"


def ailing(green, mood, alive=0.15, dead=0.3):
    """No plant fades all at once: some leaves are still green. And no plant dries up all at once: some are brown already."""
    x = random.random()
    if x < alive:
        return green
    return "pale" if mood == PALE else "dead" if x > 1 - dead else "sad"


def tomatoes(image, sad):
    p = bedding()
    green = "tomato"
    for x, y in SPOTS:
        lean = 0.20 if sad else 0.02
        tall = random.uniform(0.62, 0.72) if sad else random.uniform(0.95, 1.1)
        p.stem([(x + 0.03, y, GROUND - 0.05), (x + 0.03, y, GROUND + 1.18)], [0.014, 0.012], "straw", 0.6)
        a0 = random.uniform(0, 6)
        spine = [Vector((x + lean * t * t * math.cos(a0), y + lean * t * t * math.sin(a0), GROUND + tall * t)) for t in np.linspace(0, 1, 6)]
        p.stem(spine, [0.016, 0.014, 0.012, 0.01, 0.007, 0.004], "stem", 0.55)
        whorls = 7 if sad else 12
        for i in range(whorls):
            t = 0.12 + 0.88 * i / (whorls - 1)
            base = spine[0].lerp(spine[-1], t)
            a = a0 + i * 2.4
            out = flat(a, -0.35 if sad else 0.35)
            long = (0.25 if sad else 0.31) * (1 - 0.5 * t)
            tip = base + out.normalized() * long + Vector((0, 0, -0.12 if sad else -0.03))
            p.stem([base, base.lerp(tip, 0.5) + Vector((0, 0, 0.03)), tip], [0.006, 0.005, 0.003], "stem", 0.5, 4)
            light = 0.35 + 0.6 * t
            droop = 1.25 if sad else 0.35
            if sad:
                green = ailing("tomato", sad, 0.22 * (1 - t))
            for k in (0.4, 0.7):
                at = base.lerp(tip, k)
                cross = out.cross(Vector((0, 0, 1))).normalized()
                for s in (-1, 1):
                    p.leaf(at, cross * s + out * 0.6, (0, 0, 1), long * 0.58, long * 0.4, green, light + random.uniform(-0.12, 0.12), droop, 0.16, 3, frill=0.015, lobes=0.12)
            p.leaf(tip, out, (0, 0, 1), long * 0.72, long * 0.5, green, light + 0.1, droop, 0.16, 5, frill=0.015, lobes=0.14)
        for i in range(1 if sad else 5):
            a = a0 + 1.2 + i * 1.75
            z = GROUND + 0.2 + 0.15 * i
            hub = Vector((x, y, z)) + flat(a) * 0.09
            for k in range(3):
                r = random.uniform(0.024, 0.03) if sad else random.uniform(0.038, 0.052)
                at = hub + flat(a + k - 1) * 0.055 + Vector((0, 0, -0.05 * k))
                p.ball(at, r, "fruit", 0.95 if k else 0.7, 5, 8)
                for q in range(5):
                    p.star(at + Vector((0, 0, r * 0.9)), flat(q * 1.257, 0.05), r * 0.95, r * 0.36, "stem", 0.75)
    return [p.done("plants", image, 0.8)]


def lettuces(image, sad):
    """Green heads and red ones in turn: from above the bed looks like a chequered cloth."""
    p = bedding()
    # From the outside in: (leaves, how steep they start, how they bend, length, light). The heart closes over itself.
    rings = [(7, 0.5, -0.45, 0.25, 0.55), (6, 0.85, -0.25, 0.225, 0.78), (6, 1.15, 0.25, 0.19, 0.9), (5, 1.25, 0.95, 0.16, 1.0)]
    for n, (x, y) in enumerate(SPOTS):
        size = (0.86 if sad == DRY else 0.96) * random.uniform(0.92, 1.06)
        turn = random.uniform(0, 6)
        head = "oak" if (n % 4) in (1, 2) else "lettuce"
        for ring, (count, rise, curl, long, light) in enumerate(rings):
            for i in range(count):
                a = turn + ring * 0.4 + i * 2 * math.pi / count + random.uniform(-0.14, 0.14)
                kind = ailing(head, sad, 0.14 * ring, 0.55 - 0.12 * ring) if sad else head
                size_ = long * size * random.uniform(0.88, 1.1)
                if sad == PALE:
                    # It lies flat on the soil, and has no heart.
                    rise_, curl_ = rise * 0.42 + random.uniform(-0.1, 0.15), -0.95
                elif sad:
                    # It rolls up like paper.
                    rise_, curl_ = rise * 0.8 + random.uniform(-0.1, 0.2), random.uniform(0.7, 1.5)
                else:
                    rise_, curl_ = rise + random.uniform(-0.1, 0.1), curl + random.uniform(-0.12, 0.12)
                foot = Vector((x, y, GROUND + 0.012 + 0.012 * ring)) + flat(a) * 0.03
                p.ruffle(foot, a, rise_, curl_, size_, size_ * (0.62 if sad == PALE else 0.8 if sad else 1.1), kind, light - random.uniform(0, 0.12), 0.03 if sad == PALE else 0.07, 0.25 if sad == PALE else 0.9 if sad else 0.45)
    return [p.done("plants", image, 0.8)]


def ferns(image, sad):
    p = bedding()
    for x, y in SPOTS:
        fronds = 13
        for i in range(fronds):
            a = i * 2.4 + random.uniform(-0.2, 0.2)
            long = random.uniform(0.34, 0.45) if sad else random.uniform(0.4, 0.54)
            rise = random.uniform(0.8, 1.6) * (1.15 if sad else 1.0) * (1.5 if i > fronds - 5 else 1)
            frond = ailing("fern", sad, 0.14, 0.40)
            way = flat(a, rise).normalized()
            cross = way.cross(Vector((0, 0, 1))).normalized()
            hang = random.uniform(0.5, 1.0) if sad else 0.45
            # Old fronds are dark and lie low, the young ones in the middle are nearly yellow.
            age = random.uniform(-0.12, 0.14) + (0.26 if i > fronds - 5 else -0.05)
            n = 17
            pts = [p.rest(Vector((x, y, GROUND)) + way * long * t + Vector((0, 0, -1)) * hang * long * t * t) for t in np.linspace(0, 1, n + 1)]
            if sad:
                # A dry frond rolls up to one side.
                pts = [q + cross * (0.16 * long * math.sin(5 * t + i)) * t + Vector((0, 0, 0.42 * long * t**3)) for q, t in zip(pts, np.linspace(0, 1, n + 1))]
            p.stem(pts[::4] + pts[-1:], [0.006, 0.005, 0.004, 0.003, 0.002, 0.001][: len(pts[::4]) + 1], "stem", 0.6, 3)
            for k in range(1, n + 1):
                t = k / n
                ahead = (pts[k] - pts[k - 1]).normalized()
                wing = long * 0.32 * math.sin(math.pi * min(0.18 + 0.82 * t, 0.97)) ** 0.8
                up = cross.cross(ahead)
                light = (0.4 + 0.55 * t if sad else 0.05 + 0.62 * t + age) + random.uniform(-0.08, 0.08)
                for s in (-1, 1):
                    if sad:
                        # Its leaflets close along the stalk and curl, the ones at the end first.
                        kind = "dead" if random.random() < 0.5 * t * t * t else frond
                        way = cross * s + ahead * random.uniform(0.5, 1.3) + Vector((0, 0, random.uniform(-0.5, 0.35)))
                        p.leaf(pts[k], way, (up if up.z > 0 else -up) + cross * random.uniform(-0.7, 0.7), wing * random.uniform(0.65, 1.0), long * 0.062, kind, light * random.uniform(0.6, 1.05), random.uniform(0.0, 0.5), 0.3, 1, belly=0.3)
                        continue
                    p.leaf(pts[k], cross * s + ahead * 0.4, up if up.z > 0 else -up, wing * random.uniform(0.94, 1.06), long * 0.068, "fern", light, 0.3, 0.06, 1, belly=0.2)
    return [p.done("plants", image, 0.8)]


def strawberries(image, sad):
    """Low plants on a bed of straw, as they are grown."""
    p = bedding()
    for _ in range(500):
        a = random.uniform(0, math.pi)
        at = Vector((random.uniform(-0.66, 0.66), random.uniform(-0.42, 0.42), GROUND + random.uniform(0.012, 0.03)))
        p.leaf(at, flat(a, random.uniform(-0.05, 0.12)), (0, 0, 1), random.uniform(0.09, 0.2), 0.012, "straw", random.uniform(0.4, 1), 0, 0, 1)
    for x, y in SPOTS:
        a0 = random.uniform(0, 6)
        for i in range(13 if sad else 15):
            a = a0 + i * 2.4
            tall = random.uniform(0.05, 0.12) if sad == DRY else random.uniform(0.03, 0.12) if sad else 0.1 + 0.012 * i
            out = random.uniform(0.1, 0.19) * (1.25 - i / 22) * (1.2 if sad == PALE else 0.85 if sad else 1)
            tip = Vector((x, y, GROUND + tall)) + flat(a) * out
            p.stem([(x, y, GROUND), (x + math.cos(a) * out * 0.4, y + math.sin(a) * out * 0.4, GROUND + tall * 0.8), tip], [0.006, 0.005, 0.004], "stem", 0.5, 3)
            light = 0.45 + 0.035 * i + random.uniform(-0.1, 0.1)
            kind = ailing("tomato", sad, 0.12, 0.5) if sad else "tomato"
            for s in (-1.15, 0, 1.15):
                if sad == DRY:
                    # Folded along the rib, with its end rolled up.
                    p.leaf(tip, flat(a + s * 0.8, random.uniform(0.1, 0.7)), (random.uniform(-0.6, 0.6), random.uniform(-0.6, 0.6), 1), random.uniform(0.07, 0.10), 0.062, kind, light * random.uniform(0.7, 1.05), random.uniform(-0.9, -0.3), 0.75, 3, tip=0.1, frill=0.05)
                elif sad:
                    # Folded along the rib and hanging from a stalk that has given in.
                    p.leaf(tip, flat(a + s * 0.8, random.uniform(-0.3, 0.3)), (random.uniform(-0.6, 0.6), random.uniform(-0.6, 0.6), 1), random.uniform(0.08, 0.11), 0.075, kind, light * random.uniform(0.7, 1.05), random.uniform(0.6, 1.2), 0.42, 3, tip=0.2, frill=0.05)
                else:
                    p.leaf(tip, flat(a + s, 0.25), (0, 0, 1), 0.115, 0.1, kind, light, 0.3, 0.14, 3, tip=0.25, frill=0.02)
        for i in range(3 if sad == DRY else 0 if sad else 7):
            a = a0 + 0.7 + i * 0.9
            at = Vector((x, y, GROUND + 0.05)) + flat(a) * random.uniform(0.17, 0.215)
            r = 0.02 if sad else random.uniform(0.032, 0.042)
            p.ball(at, r, "fruit", 0.98, 5, 8, 1.25)
            top = at + Vector((0, 0, r * 1.2))
            p.stem([top, Vector((x, y, GROUND + 0.12))], [0.003, 0.004], "stem", 0.7, 3)
            for q in range(6):
                p.leaf(top, flat(q * 1.05, 0.05), (0, 0, 1), r * 1.1, r * 0.6, "stem", 0.9, 0.4, 0, 1)
        for i in range(0 if sad else 4):
            a = a0 + 0.2 + i * 1.6
            flower(p, Vector((x, y, GROUND + 0.27)) + flat(a) * random.uniform(0.08, 0.17), 5, 0.034, 0.034, "flower")
    return [p.done("plants", image, 0.8)]


def flower(p, at, petals, long, wide, kind, face=(0, 0, 1), heart="sun"):
    face = Vector(face).normalized()
    side = face.orthogonal().normalized()
    other = face.cross(side)
    for k in range(petals):
        a = k * 2 * math.pi / petals
        way = side * math.cos(a) + other * math.sin(a)
        p.leaf(at, way + face * 0.25, face, long, wide, kind, 0.95, 0, 0, 1)
    p.ball(at + face * 0.004, long * 0.32, heart, 0.98, 2, 5)


def sunflowers(image, sad):
    p = bedding()
    for n, (x, y) in enumerate(((-0.5, 0.17), (-0.25, -0.2), (0.02, 0.2), (0.27, -0.19), (0.51, 0.16))):
        tall = (1.0 if sad else (1.62, 1.28, 1.75, 1.2, 1.5)[n]) - GROUND
        lean = Vector((random.uniform(-0.05, 0.05), -0.06, 0))
        foot = Vector((x, y, GROUND))
        spine = [foot + lean * t * t + Vector((0, 0, tall * t)) for t in np.linspace(0, 1, 6)]
        if sad:
            spine += [spine[-1] + Vector((0, -0.08, 0.03)), spine[-1] + Vector((0, -0.14, -0.06))]
        p.stem(spine, [0.024, 0.022, 0.02, 0.018, 0.016, 0.015, 0.013, 0.012][: len(spine)], "stem", 0.6, 6)
        a0 = random.uniform(0, 6)
        for i in range(6 if sad else 9):
            t = 0.14 + 0.76 * i / 8
            at = foot + lean * t * t + Vector((0, 0, tall * t))
            out = flat(a0 + i * 2.4, -0.7 if sad else 0.45).normalized()
            long = (0.26 if sad else 0.36) * (1 - 0.45 * t)
            p.stem([at, at + out * 0.08], [0.008, 0.006], "stem", 0.6, 4)
            p.leaf(at + out * 0.08, out, (0, 0, 1), long * 0.85, long * (0.6 if sad else 0.78), ailing("tomato", sad, 0.12) if sad else "tomato", 0.45 + 0.5 * t + random.uniform(-0.08, 0.08), 1.3 if sad else 0.45, 0.14, 4, frill=0.02)
        # The heads look up at the player, who stands where the light comes from.
        face = Vector((0, -0.35, -1) if sad else (random.uniform(-0.3, 0.3), -0.85, 0.75)).normalized()
        hub = spine[-1] + face * 0.02
        side = face.cross(Vector((1, 0, 0))).normalized()
        other = face.cross(side)
        wide = 0.12 if sad else random.uniform(0.125, 0.15)
        start = len(p.v)
        # The rim is there twice: once as the last seeds, once as the green back.
        rings = ((0, 0.018), (0.4, 0.032), (0.75, 0.034), (0.95, 0.018), (1, 0.0), (1, -0.0005), (0.7, -0.04))
        for r, high in rings:
            for s in range(18):
                a = 2 * math.pi * s / 18
                away = side * math.cos(a) + other * math.sin(a)
                p.v.append(hub + away * wide * 0.92 * r + face * high)
                p.n.append((face * (1 if high >= 0 else -1) + away * r * r * 0.9).normalized())
                p.uv.append(p.cell("disc" if high >= 0 else "stem", 0.6 if sad else 0.95, 0.5 + 0.5 * math.cos(a) * r, 0.5 + 0.5 * math.sin(a) * r))
        p.f += [(start + k * 18 + s, start + k * 18 + (s + 1) % 18, start + (k + 1) * 18 + (s + 1) % 18, start + (k + 1) * 18 + s)[::-1] for k in range(len(rings) - 1) for s in range(18)]
        # Three rows of petals, long and pointed, and no two alike: some look forward, some have let go.
        for ring, (count, long, lift) in enumerate(((17, 1.3, -0.08), (17, 1.2, 0.16), (13, 0.85, 0.45))):
            for k in range(count):
                a = (k + ring / 2) * 2 * math.pi / count + random.uniform(-0.1, 0.1)
                way = side * math.cos(a) + other * math.sin(a)
                if sad and (ring == 2 or random.random() < 0.4):
                    continue
                p.leaf(hub + way * wide * 0.78 - face * 0.006 * (1 - ring), way + face * ((1.2 if sad else lift) + random.uniform(-0.12, 0.12)), face + way.cross(face) * random.uniform(-0.35, 0.35), wide * long * random.uniform(0.85, 1.12), wide * 0.36, "straw" if sad else "sun", (0.7, 0.95, 0.95)[ring], random.uniform(0.0, 0.22), 0.2, 3)
        for k in range(10):
            a = k * 0.628
            way = side * math.cos(a) + other * math.sin(a)
            p.leaf(hub + way * wide * 0.6 - face * 0.03, way - face * 0.1, -face, wide * 0.75, wide * 0.4, "stem", 0.7, 0, 0.1, 1)
    return [p.done("plants", image, 0.8)]


def mints(image, sad):
    """Bushy mounds of small leaves in pairs, with lilac spikes when they are well."""
    p = bedding()
    green = "fern"
    for x, y in SPOTS:
        for i in range(13 if sad else 15):
            if sad:
                green = ailing("fern", sad, 0.10, 0.45)
            a = i * 2.4 + random.uniform(-0.2, 0.2)
            out = 0.035 + 0.16 * math.sqrt(i / 15)
            tall = random.uniform(0.18, 0.30) if sad == DRY else random.uniform(0.10, 0.20) if sad else random.uniform(0.34, 0.44) * (1.1 - 0.35 * i / 15)
            foot = Vector((x, y, GROUND)) + flat(a) * out * 0.6
            tip = Vector((x, y, GROUND + tall)) + flat(a) * out * (2.0 if sad == PALE else 1.15 if sad else 1.25)
            p.stem([foot, foot.lerp(tip, 0.5) + Vector((0, 0, 0.04)), tip], [0.006, 0.005, 0.003], "red", 0.8, 3)
            pairs = 5 if sad else 7
            for k in range(1, pairs + 1):
                t = k / pairs
                at = foot.lerp(tip, t) + Vector((0, 0, 0.16 * t * (1 - t)))
                long = 0.088 * (1.2 - 0.55 * t)
                for s in range(4):
                    b = a + k * math.pi / 2 + s * math.pi / 2
                    if s % 2 and k % 2:
                        continue
                    p.leaf(at, flat(b, -0.5 if sad == PALE else 0.8 if sad else 0.35), (0, 0, 1), long * (0.8 if sad == DRY else 1), long * (0.36 if sad == DRY else 0.62), green, 0.25 + 0.7 * t + random.uniform(-0.1, 0.1), 0.9 if sad == PALE else -0.7 if sad else 0.25, 0.6 if sad == DRY else 0.12, 2 if k > pairs - 2 else 1)
            if not sad and i % 3 == 0:
                for k in range(4):
                    p.ball(tip + Vector((0, 0, 0.03 + 0.032 * k)), 0.022 - 0.003 * k, "lilac", 0.95 if k % 2 else 0.8, 3, 6)
    return [p.done("plants", image, 0.8)]


def climb(p, bloom, wall=1.25, height=3.95, leaves=300, inwards=1.5, kind="tree", start=0):
    """A climber on both long walls of a house, close enough to the wall to keep out of the way."""
    for side in (-1, 1):
        root = Vector((side * 2.8, side * (wall + 0.05), 0))
        for i in range(start, 6):
            z = 1.4 + i * 0.5
            end = Vector((root.x - side * (random.uniform(0.4, 1) * inwards * (i / 5) ** 1.5), root.y, min(z + 0.5, height)))
            bow = root.lerp(end, 0.5) + Vector((side * 0.1, 0, 0.35))
            line = [root, root.lerp(bow, 0.5), bow, bow.lerp(end, 0.6) + Vector((0, 0, 0.1)), end]
            p.stem(line, [0.03, 0.024, 0.018, 0.012, 0.006], "stem", 0.3, 3)
            for k in range(leaves // (6 - start)):
                t = random.uniform(0.12, 1) * 4
                j = min(int(t), 3)
                at = line[j].lerp(line[j + 1], t - j) + Vector((random.gauss(0, 0.12), 0, random.gauss(0, 0.13)))
                at.x = min(max(at.x, -2.95), 2.95)
                proud = random.uniform(0.02, 0.12)
                at.y = side * (wall + proud)
                out = Vector((random.uniform(-1, 1), side * 0.5, random.uniform(-0.9, 0.4)))
                flowers = bloom and random.random() < 0.4
                long = random.uniform(0.12, 0.18) * (0.8 if flowers else 1)
                p.oval(at, out, (0, side, 0.5), long, long * 0.85, bloom if flowers else kind, 0.4 + 4.5 * proud + random.uniform(-0.1, 0.1), 0.15, under=False)
    for v in p.v:
        v.y = min(max(v.y, -wall - 0.19), wall + 0.19)
    return p


def espalier(p, fruit, wall=3.0, kind="tree"):
    """A fruit tree trained flat against each bare end of a house: three pairs of arms, and what hangs on them."""
    for end in (-1, 1):
        out = Vector((end, 0, 0))
        x = end * (wall + 0.05)
        p.stem([(x, 0, 0), (x, 0.02, 1.4), (x, 0, 2.62)], [0.04, 0.032, 0.016], "stem", 0.25, 3)
        for tier, (z, reach) in enumerate(((0.85, 0.92), (1.65, 0.86), (2.45, 0.72))):
            for s in (-1, 1):
                p.stem([(x, 0, z - 0.1), (x, s * reach, z + 0.02)], [0.028, 0.01], "stem", 0.3, 3)
                for i in range(6):
                    t = (i + random.random()) / 5.8
                    at = Vector((x + end * random.uniform(0.0, 0.06), s * reach * t, z + random.uniform(-0.12, 0.17)))
                    way = Vector((end * 0.3, random.uniform(-1, 1), random.uniform(-0.7, 0.9)))
                    long = random.uniform(0.25, 0.32)
                    p.oval(at, way, out + Vector((0, 0, 0.5)), long, long * 0.66, kind, random.uniform(0.35, 0.95), 0.15, under=False)
                at = Vector((x + end * 0.09, s * reach * (0.42 + 0.3 * (tier == 1)), z - 0.13))
                p.ball(at, 0.08, fruit, 0.95, 3, 4, 1.15)
    return p


def posy(p, at, spread, bloom, count, tall=0.1):
    """Flowers in a pot or a window box, [spread] metres to each side: leaves below, open blossoms above them."""
    for i in range(count):
        x = random.uniform(-1, 1) * spread
        y = random.uniform(-1, 1) * min(spread, 0.05)
        z = tall * random.random()
        out = Vector((x / spread * 0.7, y * 12, random.uniform(0.2, 1)))
        spot = Vector(at) + Vector((x, y, z))
        if i % 5 >= 2:
            long = random.uniform(0.07, 0.1)
            p.oval(spot, out, (0, 0, 1), long, long * 0.8, "tomato", 0.4 + 5 * z, 0.35)
            continue
        # A geranium looks at whoever looks at it: outwards and up.
        face = Vector((x / spread * 0.4, 1 if at[1] > 0 else -1, random.uniform(0.3, 1.1))).normalized()
        side = face.orthogonal().normalized()
        other = face.cross(side)
        head = spot + Vector((0, 0, 0.045)) + face * 0.02
        turn, r = random.uniform(0, 6), random.uniform(0.024, 0.032)
        for k in range(5):
            a = turn + k * 1.257
            p.star(head, side * math.cos(a) + other * math.sin(a), r, r * 0.95, bloom, 0.95 - 0.25 * (i % 2), face, 0.15)
        p.star(head - side * r * 0.2 + face * 0.004, side, r * 0.4, r * 0.4, "sun", 0.95, face, 0)


def hedge(image):
    """A clipped box hedge: leaves over a dark heart, 4 m long, 1.4 m high, half a metre deep."""
    p = Plant()
    size = Vector((2.0, 0.25, 0.7))
    heart = size - Vector((0.06, 0.06, 0.06))
    start = len(p.v)
    for x in (-1, 1):
        for y in (-1, 1):
            for z in (-1, 1):
                p.v.append(Vector((x * heart.x, y * heart.y, 0.7 + z * heart.z)))
                p.n.append(Vector((x, y * 2, z)).normalized())
                p.uv.append(p.cell("hedge", 0.3, 0.5 + x * 0.3, 0.5 + z * 0.3))
    p.f += [tuple(start + i for i in q) for q in ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (1, 5, 7, 3))]
    faces = [(Vector((0, s, 0)), 640) for s in (-1, 1)] + [(Vector((0, 0, 1)), 330)] + [(Vector((s, 0, 0)), 90) for s in (-1, 1)]
    for out, count in faces:
        for i in range(count):
            at = Vector([out[k] * size[k] if out[k] else random.uniform(-1, 1) * (size[k] - 0.02) for k in range(3)])
            lump = 0.025 * math.sin(at.x * 3.1 + at.y * 9) * math.sin(at.z * 5 + at.x)
            at -= out * (0.06 + lump + random.uniform(0, 0.03))
            way = Vector((random.uniform(-1, 1), random.uniform(-1, 1), random.uniform(-0.6, 0.8)))
            way = way - out * way.dot(out) + out * 0.2
            long = random.uniform(0.15, 0.2)
            light = 0.35 + 0.35 * (at.z / size.z) + (0.15 if out.z else 0) + lump * -6 + random.uniform(-0.16, 0.16)
            p.leaf(at + Vector((0, 0, 0.7)), way, out + rand_dir() * 0.35, long, long * 0.75, "hedge", light, 0.05, 0.12, 1, round_from=at + Vector((0, 0, 0.45)) - out * 0.4)
    ob = p.done("leaves", image, 0.9)
    for v in ob.data.vertices:
        v.co.z = max(v.co.z, 0)
    return [ob]


def lawn(image):
    """Blades that take their colour from the ground they stand on: the game paints both with one picture."""
    v, f, uv, n = [], [], [], []

    def blade(x, y, tall, w, lean, b):
        a = random.uniform(0, 2 * math.pi)
        cx, cy, ox, oy = math.cos(a) * w, math.sin(a) * w, math.cos(b) * lean, math.sin(b) * lean
        # Each blade shows the grass a hand away: neighbours differ, as they do in a real lawn.
        jx, jy = x + random.gauss(0, 0.09), y + random.gauss(0, 0.09)
        spot = (min(max(jx / 10 + 0.5, 0.003), 0.997), min(max(jy / 10 + 0.5, 0.003), 0.997))
        s = len(v)
        v.extend([(x - cx, y - cy, 0), (x + cx, y + cy, 0), (x + ox, y + oy, tall)] * 2)
        f.extend([(s, s + 1, s + 2), (s + 5, s + 4, s + 3)])
        uv.extend([spot] * 6)
        # Its foot looks aside, deep in the grass, and only its tip up at the sun: so one blade stands out from the next.
        tip, foot = Vector((ox * 2.5, oy * 2.5, 1)).normalized(), Vector((math.cos(b) * 0.55, math.sin(b) * 0.55, 1)).normalized()
        n.extend([foot, foot, tip] * 2)

    side = 117
    for i in range(side):
        for j in range(side):
            x = (i + random.random()) / side * 9.94 - 4.97
            y = (j + random.random()) / side * 9.94 - 4.97
            clump = 0.5 + 0.5 * math.sin(x * 2.1 + math.sin(y * 1.7) * 2) * math.sin(y * 2.6 + math.cos(x * 1.3))
            blade(x, y, random.uniform(0.045, 0.085) + 0.04 * clump, random.uniform(0.017, 0.027), random.uniform(0.01, 0.05), random.uniform(0, 6.3))
    # The edge of the cut turf: longer grass that leans out over the soil.
    for q in range(4):
        out = q * math.pi / 2
        for _ in range(500):
            along, back = random.uniform(-4.98, 4.98), 4.985 - random.random() ** 2 * 0.12
            x, y = back * math.cos(out) - along * math.sin(out), back * math.sin(out) + along * math.cos(out)
            blade(x, y, random.uniform(0.05, 0.11), random.uniform(0.012, 0.018), random.uniform(0.03, 0.09), out + random.uniform(-0.9, 0.9))
    mesh = bpy.data.meshes.new("lawn")
    mesh.from_pydata(v, [], f)
    layer = mesh.uv_layers.new(name="UVMap")
    for loop in mesh.loops:
        layer.data[loop.index].uv = uv[loop.vertex_index]
    mesh.shade_smooth()
    mesh.normals_split_custom_set_from_vertices([tuple(q) for q in n])
    ob = bpy.data.objects.new("lawn", mesh)
    bpy.context.collection.objects.link(ob)
    ob.data.materials.append(plain("#5F8A35", 0.8, name="lawn"))
    ob.data.materials[0].use_backface_culling = True
    p = Plant()
    for patch in range(30):
        cx, cy = random.uniform(-4.6, 4.6), random.uniform(-4.6, 4.6)
        kind = ("flower", "flower", "sun", "lilac")[patch % 4]
        for _ in range(random.randint(3, 9)):
            x, y = cx + random.gauss(0, 0.26), cy + random.gauss(0, 0.26)
            if max(abs(x), abs(y)) > 4.9:
                continue
            z = random.uniform(0.09, 0.14)
            p.stem([(x, y, 0), (x, y, z)], [0.004, 0.003], "stem", 0.6, 3)
            blossom(p, Vector((x, y, z)), 0.043, kind, (random.uniform(-0.3, 0.3), random.uniform(-0.3, 0.3), 1), "seed" if kind == "sun" else "sun")
    hem(p)
    return [ob, p.done("daisies", image, 0.7)]


def blossom(p, at, r, kind, face, heart, light=0.95):
    """A flower that is only seen from above: five petals and a heart, in twelve triangles."""
    face = Vector(face).normalized()
    a = face.orthogonal().normalized()
    b, turn = face.cross(a), random.uniform(0, 6)
    for k in range(5):
        w = turn + k * 1.257
        p.star(at, a * math.cos(w) + b * math.sin(w), r, r * 0.95, kind, light, face, 0.15)
    p.star(at - a * r * 0.25 + face * 0.005, a, r * 0.5, r * 0.5, heart, 0.95, face, 0)


def hem(p):
    """What he planted in the gap between the lawn and the wood of the box: thyme, daisies, marigolds, lavender. All of it lies
    outside the plot, so no bed can be put there, and stays lower than the frame of a bed, so it hides none."""
    kinds = (("flower", "sun"), ("sun", "seed"), ("bloom", "sun"), ("lilac", None), ("flower", "sun"), ("lilac", None))
    for q in range(4):
        out, along = flat(q * math.pi / 2), flat(q * math.pi / 2 + math.pi / 2)
        s, patch = -5.02, 0
        while s < 5.02:
            long = random.uniform(0.35, 0.8)
            petals, heart = kinds[(patch + q * 2) % len(kinds)]
            for i in range(int(long / 0.075)):
                at = out * random.uniform(5.02, 5.09) + along * min(s + random.random() * long, 5.03) + Vector((0, 0, -0.02))
                swell = 0.6 + 0.4 * math.sin(math.pi * i / max(long / 0.075, 1))
                # A cushion of leaves that spills over the wood.
                for k in range(3):
                    way = along * random.uniform(-1, 1) + out * random.uniform(-0.5, 0.9) + Vector((0, 0, random.uniform(0.5, 1.2)))
                    r = random.uniform(0.075, 0.11)
                    p.oval(at + Vector((0, 0, 0.05 * random.random())), way, (0, 0, 1), r, r * 0.62, "lettuce" if k % 2 else "tomato", random.uniform(0.55, 1.0), 0.4, under=False)
                if random.random() < 0.3:
                    continue
                top = at + along * random.uniform(-0.03, 0.03) + out * random.uniform(-0.03, 0.04) + Vector((0, 0, random.uniform(0.085, 0.145) * swell))
                if heart is None:
                    for k in range(3):
                        p.oval(top + Vector((0, 0, 0.018 * k - 0.03)), flat(random.uniform(0, 6.3), 0.6), (0, 0, 1), 0.042, 0.03, "lilac", 0.95 - 0.12 * k, 0.1, under=False)
                    continue
                face = out * random.uniform(-0.1, 0.5) + along * random.uniform(-0.3, 0.3) + Vector((0, 0, 1))
                blossom(p, top, random.uniform(0.036, 0.052), petals, face, heart, 0.95 - 0.2 * (i % 2))
            s += long
            patch += 1


def turf_picture(size=512):
    """The lawn of the table from above, for the game to tint with the light each spot gets: ten metres, tuft by tuft.
    True blades would be finer than the eye can tell from there, and the lawn would be green felt. So these are as large as
    a model maker would lay them. No patch of it is darker than the rest, or it would be taken for a shadow."""
    big = size * 4
    rng = np.random.default_rng(9)
    dot = 10 / big
    c = Cloth(big // 4, 9)

    def spread(px):
        return px.repeat(4, 0).repeat(4, 1)

    lean, warm, cool, lush = (spread(c.grain(*q)) for q in ((5, 40, 0.8), (4, 20, 0.8), (5, 26, 0.7), (30, 90, 0.4)))
    root, shade, green, tip, straw, clover = (np.array(linear(h)[:3]) for h in ("#46602A", "#5E7E36", "#7C9A44", "#A2B45C", "#B4AC68", "#5A8A48"))
    px = np.broadcast_to(root, (big, big, 3)).copy()
    count = 210000
    x, y = rng.integers(0, big, count), rng.integers(0, big, count)
    way = lean[y, x] * 1.2 + rng.normal(0, 1.0, count)
    long, wide = rng.uniform(0.04, 0.085, count) / dot, rng.uniform(0.8, 1.7, count)
    high = np.linspace(0, 1, count)
    tone = np.clip(high * 0.72 + 0.10 * lush[y, x] + rng.normal(0, 0.12, count), 0, 1)[:, None]
    ink = np.where(tone < 0.5, shade + (green - shade) * tone * 2, green + (tip - green) * (tone * 2 - 1))
    dry = (0.30 * soft(warm[y, x], 0.2, 1.8) * rng.uniform(0.3, 1.2, count))[:, None]
    leafy = (0.25 * soft(cool[y, x], 0.6, 1.6) * rng.uniform(0.3, 1.2, count))[:, None]
    ink = ink + (straw * (0.6 + 0.5 * tone) - ink) * dry
    ink = ink + (clover * (0.6 + 0.8 * tone) - ink) * leafy
    for part in np.array_split(np.arange(count), 120):
        for s in range(int(long.max()) + 1):
            on = part[long[part] > s]
            t = s / long[on]
            bend = way[on] + 0.6 * t
            i, j = x[on] + np.cos(bend) * s, y[on] + np.sin(bend) * s
            colour = ink[on] * (0.66 + 0.44 * t)[:, None]
            half = wide[on] * (1 - t) ** 0.6
            for k in range(-1, 2):
                # One side of a blade looks at the sky, and the other one does not.
                held = np.abs(k) <= half
                u, v = (i - np.sin(bend) * k).astype(int) % big, (j + np.cos(bend) * k).astype(int) % big
                px[v[held], u[held]] = colour[held] * (1.06 if k > 0 else 0.9)
    return px.reshape(size, 4, size, 4, 3).mean((1, 3))


# How many metres the picture of the grass spans before it starts again.
SWARD = 5.0


def grass_picture(size=1024, seed=17):
    """Mown grass from above, blade by blade, [SWARD] metres wide and without a seam: each blade is laid over the
    ones below it, from the dark at the roots to the tips in the sun. The meadow wears it, and so does the lawn."""
    big = size * 2
    rng = np.random.default_rng(seed)
    dot = SWARD / big
    c = Cloth(big // 4, seed)

    def spread(px):
        return px.repeat(4, 0).repeat(4, 1)

    lush, dry, lean, clover = (spread(c.grain(*q)) for q in ((3, 30, 0.8), (3, 40, 0.7), (4, 24, 0.8), (4, 16, 0.6)))
    root, shade, green, tip, straw, leaf, vein = (np.array(linear(h)[:3]) for h in ("#2B3A1C", "#46642B", "#6B8D3F", "#97AF5A", "#B0A56F", "#477A40", "#88A673"))
    px = np.broadcast_to(root, (big, big, 3)).copy()
    count = int(SWARD * SWARD * 6500)
    x, y = rng.integers(0, big, count), rng.integers(0, big, count)
    # Grass is combed by feet and wind: blades nearby lean the same way, more or less.
    way = lean[y, x] * 1.5 + rng.normal(0, 0.8, count)
    long = rng.uniform(0.025, 0.06, count) / dot
    high = np.linspace(0, 1, count) ** 0.8
    tone = np.clip(high * 0.75 + 0.13 * lush[y, x] + rng.normal(0, 0.14, count), 0, 1)[:, None]
    ink = np.where(tone < 0.5, shade + (green - shade) * tone * 2, green + (tip - green) * (tone * 2 - 1))
    gone = (rng.random(count) < 0.05 + 0.10 * np.clip(dry[y, x], 0, 2))[:, None]
    ink = np.where(gone, straw * (0.55 + 0.45 * tone), ink)
    steps = int(long.max()) + 1
    order = np.argsort(high, kind="stable")
    for part in np.array_split(order, 60):
        for s in range(steps):
            on = part[long[part] > s]
            t = s / long[on]
            bend = way[on] + 0.5 * t
            i, j = (x[on] + np.cos(bend) * s).astype(int), (y[on] + np.sin(bend) * s).astype(int)
            colour = ink[on] * (0.72 + 0.4 * t)[:, None]
            px[j % big, i % big] = colour
            # A blade is a little over 3 mm wide, down to its tip.
            wide = t < 0.7
            px[(j[wide] + 1) % big, i[wide] % big] = colour[wide] * 0.93

    def stamp(cx, cy, r, paint):
        k = int(r + 2)
        v, u = np.mgrid[-k : k + 1, -k : k + 1]
        colour, on = paint(np.hypot(u, v) / r, np.arctan2(v, u))
        rows, columns = (cy + v) % big, (cx + u) % big
        px[rows, columns] = np.where(on[..., None], colour, px[rows, columns])

    # Clover in patches: three round leaves, each with its pale ring.
    for _ in range(26000):
        cx, cy = rng.integers(0, big, 2)
        if clover[cy, cx] < 0.95 + 0.35 * rng.random():
            continue
        turn, r, light = rng.uniform(0, 6.3), rng.uniform(0.008, 0.013) / dot, rng.uniform(0.6, 1.15)

        def trefoil(far, a):
            lobe = np.abs(np.cos(1.5 * (a + turn))) ** 0.6
            ring = (np.abs(far - 0.55 * lobe) < 0.1)[..., None]
            return np.where(ring, vein, leaf) * light * (0.75 + 0.3 * far)[..., None], far < lobe

        stamp(cx, cy, r, trefoil)
    # And daisies, a few in every group.
    for _ in range(11):
        gx, gy = rng.integers(0, big, 2)
        for _ in range(rng.integers(3, 9)):
            cx, cy = (int(q + rng.normal(0, 0.16) / dot) for q in (gx, gy))
            r, turn = rng.uniform(0.010, 0.014) / dot, rng.uniform(0, 6)
            stamp(cx, cy, r, lambda far, a: (np.where((far < 0.36)[..., None], linear("#D9A520")[:3], np.array(linear("#E9E6DA")[:3])), far < 0.78 + 0.22 * np.cos(9 * (a + turn))))
    px = px.reshape(size, 2, size, 2, 3).mean((1, 3))
    # Seen from two steps away, every shade of it still belongs to one lawn.
    return px * (1 + 0.10 * spread(c.grain(2, 9, 0.8))[: size * 2 : 2, : size * 2 : 2])[..., None]
