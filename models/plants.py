"""Everything that grows. Leaves are real shapes, not pictures on cards: no edges to flicker in a headset."""
import math
import random

import bpy
import numpy as np
from mathutils import Matrix, Quaternion, Vector

from kit import *

# One shared picture: a column for each kind of leaf, and in each column four rows, from deep shade to light.
COLUMNS = ["tree", "tomato", "lettuce", "fern", "sad", "stem", "fruit", "flower", "bloom"]
ROWS = 4
CELL = 128


def foliage_picture():
    rng = np.random.default_rng(4)
    tones = {
        "tree": ("#3A6426", "#86AC48"), "tomato": ("#33632C", "#6F9F46"), "lettuce": ("#6FA535", "#C8E07C"),
        "fern": ("#2B6632", "#6CA84E"), "sad": ("#7E7434", "#B9A552"), "stem": ("#56702F", "#7C9345"),
        "fruit": ("#B3190F", "#E8402A"), "flower": ("#EDE7DA", "#FFFFFF"), "bloom": ("#A8155F", "#F0559B"),
    }
    px = np.zeros((ROWS * CELL, len(COLUMNS) * CELL, 3), np.float32)
    v, u = np.mgrid[0:CELL, 0:CELL] / (CELL - 1)
    side = np.abs(u - 0.5) * 2
    veins = np.clip(1 - np.abs(((v * 7 - side * 1.6) % 1) - 0.5) * 7, 0, 1) * (1 - side * 0.6)
    rib = np.clip(1 - side * 9, 0, 1)
    for c, name in enumerate(COLUMNS):
        dark, light = (np.array(linear(t)[:3]) for t in tones[name])
        for row in range(ROWS):
            speck = rng.normal(0, 0.05, (CELL // 4, CELL // 4)).repeat(4, 0).repeat(4, 1)
            mix = 0.45 + 0.25 * v - 0.2 * side + speck
            if name in ("tree", "tomato", "lettuce", "fern", "sad"):
                mix = mix + 0.3 * rib + 0.16 * veins
            if name == "lettuce":
                mix = mix + 0.35 * side - 0.1
            if name == "sad":
                mix = mix - 0.5 * np.clip(side + speck * 5 - 0.7, 0, 1)
            shade = (0.34, 0.58, 0.82, 1.05)[row]
            cell = (dark + (light - dark) * np.clip(mix, 0, 1)[..., None]) * shade
            px[row * CELL : (row + 1) * CELL, c * CELL : (c + 1) * CELL] = cell
    px = np.clip(px, 0, 1)
    px = np.where(px <= 0.0031308, px * 12.92, 1.055 * px ** (1 / 2.4) - 0.055)
    return picture("foliage", px, (len(COLUMNS) * CELL, ROWS * CELL), False)


class Plant:
    """Collects leaves and stems into one mesh."""

    def __init__(self):
        self.v, self.f, self.uv, self.n = [], [], [], []
        self.thin = []

    def cell(self, kind, light, u, v):
        row = min(int(max(light, 0) * ROWS), ROWS - 1)
        pad = 0.04
        u, v = pad + u * (1 - 2 * pad), pad + v * (1 - 2 * pad)
        return ((COLUMNS.index(kind) + u) / len(COLUMNS), (row + v) / ROWS)

    def leaf(self, at, way, face, long, wide, kind, light, bend=0.3, fold=0.15, steps=3, tip=0.0, round_from=None, frill=0.0):
        """A leaf from [at] towards [way], its upper side to [face]. [bend] lets its end hang."""
        way = Vector(way).normalized()
        across = way.cross(Vector(face)).normalized()
        up = across.cross(way).normalized()
        start = len(self.v)
        for i in range(steps + 1):
            t = i / steps
            half = wide / 2 * (math.sin(math.pi * min(t * 0.86 + 0.09, 1)) ** 0.8 if i < steps else tip)
            mid = Vector(at) + way * long * t * (1 - 0.15 * bend * t) - Vector((0, 0, 1)) * bend * long * t * t
            for s in (-1, 0, 1):
                wave = frill * random.uniform(-1, 1) * long if s else 0
                p = mid + across * half * s + up * (abs(s) * half * fold * 2 + wave)
                self.v.append(p)
                self.uv.append(self.cell(kind, light, (s + 1) / 2, t))
                # Leaves of one crown share its round light, or it sparkles like broken glass.
                n = (p - Vector(round_from)).normalized() * 0.75 + up * 0.25 if round_from else up + Vector((0, 0, 0.6))
                self.n.append(n.normalized())
        for i in range(steps):
            a = start + i * 3
            for s in (0, 1):
                self.thin.append((a + s, a + s + 1, a + s + 4, a + s + 3))

    def stem(self, points, radii, kind="stem", light=0.6, sides=5):
        start = len(self.v)
        for i, (p, r) in enumerate(zip(points, radii)):
            ahead = (Vector(points[min(i + 1, len(points) - 1)]) - Vector(points[max(i - 1, 0)])).normalized()
            a = ahead.orthogonal().normalized()
            b = ahead.cross(a)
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

    def ball(self, at, r, kind, light=0.9, rings=6, sides=9, flat=0.9):
        start = len(self.v)
        for i in range(rings + 1):
            t = math.pi * i / rings
            for s in range(sides + 1):
                p = 2 * math.pi * s / sides
                n = Vector((math.sin(t) * math.cos(p), math.sin(t) * math.sin(p), math.cos(t)))
                self.v.append(Vector(at) + Vector((n.x * r, n.y * r, n.z * r * flat)))
                self.n.append(n)
                self.uv.append(self.cell(kind, light, s / sides, 1 - i / rings))
        for i in range(rings):
            for s in range(sides):
                a = start + i * (sides + 1) + s
                self.f.append((a, a + sides + 1, a + sides + 2, a + 1))

    def done(self, name, image, rough=0.6):
        # A leaf gets a second face of its own instead of one drawn from both sides: that would turn its
        # light round as well, and half the crown would go black.
        count = len(self.v)
        self.f += self.thin + [tuple(count + i for i in reversed(face)) for face in self.thin]
        self.v, self.uv, self.n = self.v * 2, self.uv * 2, self.n * 2
        mesh = bpy.data.meshes.new(name)
        mesh.from_pydata([tuple(p) for p in self.v], [], self.f)
        layer = mesh.uv_layers.new(name="UVMap")
        for loop in mesh.loops:
            layer.data[loop.index].uv = self.uv[loop.vertex_index]
        mesh.shade_smooth()
        mesh.normals_split_custom_set_from_vertices([tuple(n) for n in self.n])
        ob = bpy.data.objects.new(name, mesh)
        bpy.context.collection.objects.link(ob)
        bpy.context.view_layer.objects.active = ob
        ob.data.validate()
        return finish(ob, {"colour": image, "roughness": rough})


def rand_dir():
    z, a = random.uniform(-1, 1), random.uniform(0, 2 * math.pi)
    r = math.sqrt(1 - z * z)
    return Vector((r * math.cos(a), r * math.sin(a), z))


def tree(image):
    """The crown fills the ball that casts the shade in the rules: 1.5 m around a point 3.5 m up."""
    centre, size = Vector((0, 0, 3.5)), 1.5
    mat = bark()
    limbs = [tube([(0, 0, -0.05), (0.02, 0.01, 0.25), (0.05, -0.02, 1.0), (0.0, 0.03, 1.9), (0.03, 0, 2.9), (0, 0, 3.9)], [0.27, 0.17, 0.14, 0.125, 0.085, 0.03], mat, 12)]
    ends = []
    for i in range(16):
        a = i * 2.4 + random.uniform(-0.3, 0.3)
        low = 1.75 + 1.7 * i / 16
        out = random.uniform(0.75, 1.15) * (1 if 2 < i < 13 else 0.8)
        end = Vector((math.cos(a) * out, math.sin(a) * out, low + random.uniform(0.55, 1.1)))
        start = Vector((0.02, 0, low))
        mid = start.lerp(end, 0.5) + Vector((0, 0, -0.08))
        limbs.append(tube([start, mid, end], [0.06, 0.042, 0.014], mat, 7))
        ends.append((start, mid, end))
        for _ in range(3):
            t = random.uniform(0.4, 0.95)
            p = mid.lerp(end, t)
            e = p + (rand_dir() + Vector((0, 0, 0.4))) * 0.4
            limbs.append(tube([p, e], [0.018, 0.006], mat, 5))
    wood_ob = bake(join(limbs, "trunk"), 512, 32)
    p = Plant()
    clumps = []
    while len(clumps) < 85:
        d = rand_dir()
        r = size * random.uniform(0.45, 0.88)
        clumps.append(centre + Vector((d.x * r, d.y * r, d.z * r * 0.93)))
    for c in clumps:
        radius = random.uniform(0.28, 0.42)
        for _ in range(48):
            d = rand_dir()
            at = c + d * radius * random.random() ** 0.4
            off = at - centre
            far = off.length / size
            if far > 1.03:
                continue
            way = (d + off.normalized() * 0.6 + Vector((0, 0, -0.25))).normalized()
            light = 0.12 + 0.62 * far**2 + 0.22 * off.z / size + 0.12 * d.z + random.uniform(-0.08, 0.1)
            long = random.uniform(0.13, 0.2)
            p.leaf(at, way, off.normalized() + Vector((0, 0, 0.5)) + rand_dir() * 0.5, long, long * 0.58, "tree", light, 0.25, 0.12, 2, round_from=centre)
    return [wood_ob, p.done("leaves", image, 0.55)]


SPOTS = [(x, y) for x in (-0.48, 0.0, 0.48) for y in (-0.23, 0.23)]
GROUND = 0.215


def tomatoes(image, sad):
    p = Plant()
    green = "sad" if sad else "tomato"
    for x, y in SPOTS:
        lean = 0.12 if sad else 0.02
        tall = random.uniform(0.62, 0.72) if sad else random.uniform(0.95, 1.1)
        p.stem([(x + 0.03, y, GROUND - 0.05), (x + 0.03, y, GROUND + 1.18)], [0.013, 0.011], "stem", 0.3)
        a0 = random.uniform(0, 6)
        spine = [Vector((x + lean * t * t * math.cos(a0), y + lean * t * t * math.sin(a0), GROUND + tall * t)) for t in np.linspace(0, 1, 6)]
        p.stem(spine, [0.016, 0.014, 0.012, 0.01, 0.007, 0.004], "stem", 0.55)
        whorls = 7 if sad else 11
        for i in range(whorls):
            t = 0.12 + 0.88 * i / (whorls - 1)
            base = spine[0].lerp(spine[-1], t) if t < 1 else spine[-1]
            a = a0 + i * 2.4
            out = Vector((math.cos(a), math.sin(a), -0.35 if sad else 0.35))
            long = (0.27 if sad else 0.33) * (1 - 0.5 * t)
            tip = base + out.normalized() * long + Vector((0, 0, -0.12 if sad else -0.03))
            p.stem([base, base.lerp(tip, 0.5) + Vector((0, 0, 0.03)), tip], [0.006, 0.005, 0.003], "stem", 0.5, 4)
            light = 0.3 + 0.6 * t
            droop = 1.3 if sad else 0.35
            for k in (0.4, 0.7):
                at = base.lerp(tip, k)
                cross = out.cross(Vector((0, 0, 1))).normalized()
                for s in (-1, 1):
                    p.leaf(at, cross * s + out * 0.6, (0, 0, 1), long * 0.55, long * 0.34, green, light + random.uniform(-0.1, 0.1), droop, 0.2, 3, frill=0.03)
            p.leaf(tip, out, (0, 0, 1), long * 0.7, long * 0.45, green, light + 0.1, droop, 0.2, 3, frill=0.03)
        if not sad:
            for i in range(4):
                a = a0 + 1.2 + i * 1.75
                z = GROUND + 0.2 + 0.17 * i
                hub = Vector((x + math.cos(a) * 0.075, y + math.sin(a) * 0.075, z))
                for k in range(3):
                    r = random.uniform(0.034, 0.05)
                    at = hub + Vector((math.cos(a + k - 1) * 0.05, math.sin(a + k - 1) * 0.05, -0.05 * k))
                    p.ball(at, r, "fruit", 0.95 if k else 0.7)
                    for q in range(5):
                        b = q * 1.257
                        p.leaf(at + Vector((0, 0, r * 0.88)), (math.cos(b), math.sin(b), 0.1), (0, 0, 1), r * 0.8, r * 0.3, "stem", 0.7, 0.3, 0, 1)
    return [p.done("plants", image, 0.5)]


def lettuces(image, sad):
    p = Plant()
    for x, y in SPOTS:
        size = 0.75 if sad else 1.0
        turn = random.uniform(0, 6)
        for ring, (count, rise, long, light) in enumerate([(9, 0.12, 0.2, 0.42), (8, 0.55, 0.185, 0.62), (7, 1.2, 0.15, 0.85), (5, 2.6, 0.11, 0.98)]):
            for i in range(count):
                a = turn + ring * 0.4 + i * 2 * math.pi / count + random.uniform(-0.12, 0.12)
                out = Vector((math.cos(a), math.sin(a), rise * (0.35 if sad else 1)))
                at = (x + math.cos(a) * 0.012, y + math.sin(a) * 0.012, GROUND + 0.005 + 0.012 * ring)
                kind = "sad" if sad and ring < 3 else "lettuce"
                face = Vector((-math.cos(a) * 0.4, -math.sin(a) * 0.4, 1))
                p.leaf(at, out, face, long * size * random.uniform(0.9, 1.1), long * size * 0.95, kind, light, 0.75 if sad else 0.12, 0.28, 5, tip=0.5, frill=0.05 if sad else 0.075)
    return [p.done("plants", image, 0.45)]


def ferns(image, sad):
    p = Plant()
    for x, y in SPOTS:
        fronds = 8 if sad else 13
        for i in range(fronds):
            a = i * 2.4 + random.uniform(-0.2, 0.2)
            long = random.uniform(0.27, 0.34) if sad else random.uniform(0.36, 0.5)
            rise = random.uniform(0.7, 1.5) * (0.5 if sad else 1.0) * (1.4 if i > fronds - 4 else 1)
            flat = Vector((math.cos(a), math.sin(a), 0))
            way = (flat + Vector((0, 0, rise))).normalized()
            cross = way.cross(Vector((0, 0, 1))).normalized()
            hang = 0.75 if sad else 0.5
            n = 15
            pts = [Vector((x, y, GROUND)) + way * long * t + Vector((0, 0, -1)) * hang * long * t * t for t in np.linspace(0, 1, n + 1)]
            p.stem(pts[::3], [0.005, 0.0045, 0.004, 0.003, 0.0025, 0.0015], "stem", 0.35, 4)
            for k in range(2, n + 1):
                t = k / n
                wing = 0.105 * math.sin(math.pi * (0.12 + 0.86 * t)) * long / 0.42
                ahead = (pts[k] - pts[k - 1]).normalized()
                up = cross.cross(ahead)
                light = 0.35 + 0.5 * t + random.uniform(-0.06, 0.06)
                for s in (-1, 1):
                    p.leaf(pts[k], cross * s + ahead * 0.35, up if up.z > 0 else -up, wing, long * 0.062, "sad" if sad else "fern", light, 0.2, 0.1, 2)
    return [p.done("plants", image, 0.6)]


def vine(image, bloom):
    """A climber on both long walls of the house, close enough to the wall to keep out of the way."""
    p = Plant()
    for side in (-1, 1):
        wall = side * 1.25
        root = Vector((side * 2.72, wall + side * 0.05, 0))
        for i in range(8):
            z = 1.2 + i * 0.38
            end = Vector((root.x - side * random.uniform(0.1, 1.5) * (i / 7) ** 1.5 + random.uniform(-0.1, 0.1), wall + side * 0.05, min(z + 0.5, 3.95)))
            bow = root.lerp(end, 0.5) + Vector((side * 0.12, 0, 0.35))
            line = [root, root.lerp(bow, 0.5), bow, bow.lerp(end, 0.6) + Vector((0, 0, 0.1)), end]
            p.stem(line, [0.03, 0.024, 0.018, 0.012, 0.006], "stem", 0.3)
            for k in range(130):
                t = random.uniform(0.12, 1) * 4
                j = min(int(t), 3)
                at = line[j].lerp(line[j + 1], t - j) + Vector((random.gauss(0, 0.11), 0, random.gauss(0, 0.11)))
                at.y = wall + side * random.uniform(0.02, 0.13)
                out = Vector((random.uniform(-1, 1), side * 0.8, random.uniform(-0.9, 0.5)))
                deep = 0.35 + 5 * (abs(at.y) - 1.25) + random.uniform(-0.1, 0.1)
                kind = bloom if bloom and random.random() < 0.42 else "tree"
                long = random.uniform(0.07, 0.12)
                p.leaf(at, out, (0, side, 0.5), long, long * 0.75, kind, deep, 0.2, 0.15, 2)
    return p.done("vine", image, 0.6)


def lawn(image):
    """Blades that take their colour from the ground they stand on: the game paints both with one picture."""
    v, f, uv, n = [], [], [], []
    side = 190
    for i in range(side):
        for j in range(side):
            x = (i + random.random()) / side * 9.96 - 4.98
            y = (j + random.random()) / side * 9.96 - 4.98
            clump = 0.5 + 0.5 * math.sin(x * 2.1 + math.sin(y * 1.7) * 2) * math.sin(y * 2.6 + math.cos(x * 1.3))
            tall = random.uniform(0.04, 0.085) + 0.04 * clump
            a, b, lean = random.uniform(0, 2 * math.pi), random.uniform(0, 2 * math.pi), random.uniform(0.01, 0.06)
            w = random.uniform(0.012, 0.02)
            cx, cy, ox, oy = math.cos(a) * w, math.sin(a) * w, math.cos(b) * lean, math.sin(b) * lean
            tri = [(x - cx, y - cy, 0), (x + cx, y + cy, 0), (x + ox, y + oy, tall)]
            jx, jy = x + random.gauss(0, 0.05), y + random.gauss(0, 0.05)
            spot = (min(max(jx / 10 + 0.5, 0.002), 0.998), min(max(jy / 10 + 0.5, 0.002), 0.998))
            s = len(v)
            v.extend(tri * 2)
            f.extend([(s, s + 1, s + 2), (s + 5, s + 4, s + 3)])
            uv.extend([spot] * 6)
            n.extend([Vector((ox * 1.5, oy * 1.5, 1)).normalized()] * 6)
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
    for _ in range(26):
        cx, cy = random.uniform(-4.6, 4.6), random.uniform(-4.6, 4.6)
        for _ in range(random.randint(2, 9)):
            x, y = cx + random.gauss(0, 0.28), cy + random.gauss(0, 0.28)
            if max(abs(x), abs(y)) > 4.9:
                continue
            z = random.uniform(0.09, 0.13)
            p.stem([(x, y, 0), (x, y, z)], [0.004, 0.003], "stem", 0.6, 3)
            for k in range(7):
                a = k * 2 * math.pi / 7
                p.leaf((x, y, z), (math.cos(a), math.sin(a), 0.25), (0, 0, 1), 0.034, 0.022, "flower", 0.95, 0, 0, 1, tip=0.7)
            p.ball((x, y, z + 0.004), 0.011, "sad", 0.98, 3, 5)
    return [ob, p.done("daisies", image, 0.7)]


def turf_picture(size=512):
    """The lawn from above, for the game to tint with the light each spot gets."""
    rng = np.random.default_rng(9)

    def cloud(cells):
        g = rng.random((cells, cells)).astype(np.float32)
        t = np.linspace(0, cells, size, endpoint=False)
        i = t.astype(int)
        w = t - i
        w = w * w * (3 - 2 * w)
        a = g[i % cells] * (1 - w)[:, None] + g[(i + 1) % cells] * w[:, None]
        return a[:, i % cells] * (1 - w) + a[:, (i + 1) % cells] * w

    big = 0.5 * cloud(6) + 0.3 * cloud(14) + 0.2 * cloud(30)
    fine = 0.4 * cloud(90) + 0.6 * rng.random((size, size))
    dark, light, dry = (np.array(linear(c)[:3]) for c in ("#3B5E21", "#86A846", "#A9A557"))
    mix = np.clip(0.15 + 0.5 * big + 0.55 * (fine - 0.35), 0, 1)[..., None]
    base = dark + (light - dark) * mix
    patch = np.clip((cloud(8) - 0.62) * 2.4, 0, 0.6)[..., None]
    return base * (1 - patch) + dry * patch
