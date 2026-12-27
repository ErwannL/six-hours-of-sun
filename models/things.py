"""What a gardener leaves about: a pergola, a bench, a kitchen chair, a cold frame, a rain barrel, a can and a few flat stones."""
import math
import random

import bpy
from mathutils import Matrix, Vector

from kit import *
from plants import Plant, flat, foliage_picture, rand_dir


def pergola():
    """3 m wide, 2.5 high and 2 deep, under a vine with grapes."""
    post = wood("#C99F6E", "#765334", "Z", 0.4)
    beam = wood("#C99F6E", "#765334", "X", 0.4)
    rafter = wood("#C99F6E", "#765334", "Y", 0.4)
    parts = []
    for x in (-1.3, 1.3):
        for y in (-0.8, 0.8):
            parts.append(box((0.13, 0.13, 2.2), (x, y, 1.1), post))
            parts.append(box((0.19, 0.19, 0.12), (x, y, 0.06), stone(), 0.01))
            for s in (-1, 1):
                if abs(x + s * 0.2) < 1.4:
                    parts.append(box((0.07, 0.07, 0.5), (x + s * 0.17, y, 2.02), post, turn=Matrix.Rotation(s * 0.785, 3, "Y")))
    for y in (-0.8, 0.8):
        parts.append(box((3.0, 0.09, 0.16), (0, y, 2.27), beam))
    for i in range(8):
        parts.append(box((0.06, 2.0, 0.11), (-1.4 + i * 0.4, 0, 2.39), rafter))
    ob = bake(bury(join(parts, "pergola")), 1024)
    p = Plant()
    for x, y in ((-1.3, 0.8), (1.3, -0.8)):
        s = -1 if x > 0 else 1
        climb_ = [Vector((x + 0.09 * s, y, 0)), Vector((x - 0.08, y - 0.09, 0.8)), Vector((x + 0.08, y + 0.08, 1.6)), Vector((x, y, 2.45)), Vector((x + 0.7 * s, y * 0.4, 2.5)), Vector((x + 1.6 * s, -y * 0.2, 2.5))]
        p.stem(climb_, [0.035, 0.03, 0.026, 0.022, 0.016, 0.008], "stem", 0.25, 5)
        for _ in range(85):
            t = random.uniform(0.6, 2.9)
            at = climb_[int(t)].lerp(climb_[int(t) + 1], t % 1) + rand_dir() * 0.12
            p.palm(at, rand_dir() + Vector((0, 0, -0.6)), (at - Vector((x, y, at.z))) + Vector((0, 0, 0.05)), random.uniform(0.09, 0.17), random.uniform(0.3, 0.95), 0.2)
    for _ in range(640):
        x, y = random.uniform(-1.45, 1.45), random.uniform(-0.95, 0.95)
        # Light still falls through in places.
        if math.sin(x * 3.2 + 1) * math.sin(y * 4 + x) > 0.45:
            continue
        high = random.random()
        at = Vector((x, y, 2.42 + 0.17 * high + 0.05 * math.sin(x * 5) * math.sin(y * 6)))
        long = random.uniform(0.13, 0.21)
        p.palm(at, flat(random.uniform(0, 6.3), random.uniform(-0.6, 0.25)), (random.uniform(-0.5, 0.5), random.uniform(-0.5, 0.5), 1), long, 0.1 + 0.6 * high + random.uniform(-0.1, 0.3), 0.35, whole=False)
    for i in range(9):
        at = Vector((-1.2 + 2.4 * i / 8, random.uniform(-0.75, 0.75), 2.28))
        for k in range(7):
            r = 0.042
            p.ball(at + Vector((random.gauss(0, 0.028), random.gauss(0, 0.028), -0.045 * k)), r * (1.1 - k * 0.08), "grape", random.uniform(0.6, 1), 4, 7)
    return [ob, p.done("vine", foliage_picture(), 0.5)]


def bench():
    """1.4 m wide, with its back to the north."""
    slat = wood("#D0A06A", "#855A35", "X", 0.25)
    leg = wood("#B98A58", "#6E4A2B", "Z", 0.25)
    parts = []
    for i in range(5):
        parts.append(box((1.4, 0.078, 0.03), (0, -0.2 + i * 0.092, 0.445), slat))
    for i in range(3):
        parts.append(box((1.4, 0.025, 0.085), (0, 0.235 + i * 0.028, 0.58 + i * 0.115), slat, turn=Matrix.Rotation(-0.22, 3, "X")))
    for x in (-0.6, 0.6):
        parts.append(box((0.06, 0.06, 0.64), (x, -0.2, 0.32), leg))
        parts.append(box((0.06, 0.05, 0.92), (x, 0.245, 0.45), leg, turn=Matrix.Rotation(-0.14, 3, "X")))
        parts.append(box((0.05, 0.44, 0.06), (x, 0.0, 0.4), leg))
        parts.append(box((0.085, 0.52, 0.035), (x, 0.0, 0.655), leg))
    # A cushion and a straw hat: somebody has only just got up.
    cushion = Paint("cloth")
    split = cushion.node("ShaderNodeSeparateXYZ")
    cushion.put(split.inputs[0], cushion.at)
    stripe = cushion.math("GREATER_THAN", cushion.math("FRACT", cushion.math("MULTIPLY", split.outputs[0], 14)), 0.5)
    parts.append(box((0.42, 0.38, 0.07), (-0.36, -0.01, 0.497), cushion.done(cushion.mix(stripe, "#F3EBDA", "#4C86A0"), 0.95), 0.025))
    straw = plain("#E3C377", 0.9, name="straw")
    parts.append(lathe([(0.17, 0), (0.172, 0.008), (0.095, 0.02), (0.088, 0.085), (0.05, 0.105)], (0.33, -0.02, 0.462), straw, 16))
    parts.append(lathe([(0.099, 0), (0.096, 0.028)], (0.33, -0.02, 0.482), plain("#B8432F", 0.9, name="ribbon"), 16))
    return [bake(bury(join(parts, "bench")), 1024)]


def chair():
    """A kitchen chair with a seat of straw, 0.92 m high, its back to the north. Somebody took it out of the house."""
    leg = wood("#B07B48", "#6B4527", "Z", 0.35)
    rung = wood("#B07B48", "#6B4527", "X", 0.35)
    side = wood("#B07B48", "#6B4527", "Y", 0.35)
    parts = []
    for s in (-1, 1):
        parts.append(tube([(s * 0.2, -0.19, 0), (s * 0.2, -0.19, 0.22), (s * 0.2, -0.19, 0.46)], [0.015, 0.019, 0.02], leg, 8))
        # The back leans, and its posts end in a small knob.
        parts.append(tube([(s * 0.185, 0.2, 0), (s * 0.18, 0.185, 0.44), (s * 0.18, 0.225, 0.7), (s * 0.18, 0.27, 0.9)], [0.016, 0.02, 0.018, 0.014], leg, 8))
        parts.append(lathe([(0.0, 0), (0.018, 0.006), (0.021, 0.02), (0.012, 0.036), (0.0, 0.04)], (s * 0.18, 0.272, 0.895), leg, 8))
        for z in (0.14, 0.27):
            parts.append(tube([(s * 0.199, -0.19, z), (s * 0.184, 0.19, z)], [0.011, 0.011], side, 6))
    for z in (0.17, 0.3):
        parts.append(tube([(-0.2, -0.19, z), (0.2, -0.19, z)], [0.011, 0.011], rung, 6))
    parts.append(tube([(-0.183, 0.19, 0.22), (0.183, 0.19, 0.22)], [0.011, 0.011], rung, 6))
    for z, y in ((0.57, 0.203), (0.69, 0.223), (0.81, 0.25)):
        parts.append(box((0.35, 0.016, 0.062), (0, y, z), rung, 0.006, turn=Matrix.Rotation(-0.2, 3, "X")))
    # The straw is laid from the four edges to the middle: four triangles that meet, each with lines along its own edge.
    straw = Paint("rush")
    split = straw.node("ShaderNodeSeparateXYZ")
    straw.put(split.inputs[0], straw.at)
    x, y = (straw.math("ABSOLUTE", split.outputs[i]) for i in (0, 1))
    along = straw.math("MAXIMUM", x, y)
    lines = straw.math("ABSOLUTE", straw.math("SUBTRACT", straw.math("FRACT", straw.math("MULTIPLY", along, 62)), 0.5))
    cross = straw.math("ABSOLUTE", straw.math("SUBTRACT", x, y))
    gold = straw.mix(straw.ramp(lines, (0.1, "#000000"), (0.42, "#FFFFFF")), "#E6C982", "#8E6A34")
    parts.append(box((0.43, 0.41, 0.045), (0, -0.005, 0.462), straw.done(straw.mix(straw.ramp(cross, (0.004, "#FFFFFF"), (0.012, "#000000")), gold, "#7A5829"), 0.95), 0.016))
    chair_ = bake(bury(join(parts, "chair")), 512)
    # His straw hat over one post of the back. The game shows it once he has his shade.
    lean = Matrix.Rotation(-0.42, 3, "X") @ Matrix.Rotation(0.2, 3, "Y")
    at = Vector((0.18, 0.287, 0.872))
    straw = Paint("plait")
    split = straw.node("ShaderNodeSeparateXYZ")
    straw.put(split.inputs[0], straw.at)
    rings = straw.math("ABSOLUTE", straw.math("SUBTRACT", straw.math("FRACT", straw.math("MULTIPLY", straw.math("ADD", straw.math("MULTIPLY", split.outputs[2], 1.6), straw.math("SQRT", straw.math("ADD", straw.math("POWER", straw.math("SUBTRACT", split.outputs[0], at.x), 2), straw.math("POWER", straw.math("SUBTRACT", split.outputs[1], at.y), 2)))), 60)), 0.5))
    straw = straw.done(straw.mix(straw.ramp(rings, (0.08, "#000000"), (0.4, "#FFFFFF")), "#EBCF8C", "#B98F4C"), 0.95)
    brim = [(0.0, 0.012), (0.09, 0.008), (0.168, -0.012), (0.178, -0.010), (0.176, -0.004), (0.096, 0.02), (0.091, 0.05), (0.086, 0.088), (0.066, 0.108), (0.03, 0.1), (0.0, 0.098)]
    hat_ = [lathe(brim, at, straw, 20, lean), lathe([(0.0985, 0.0), (0.0965, 0.028)], at + lean @ Vector((0, 0, 0.018)), plain("#4A3A2C", 0.9, name="band"), 20, lean)]
    return [chair_, bake(join(hat_, "hat"), 256)]


def barrel():
    """0.62 m across and 0.95 high, with a tap to the south."""
    p = Paint("staves")
    split = p.node("ShaderNodeSeparateXYZ")
    p.put(split.inputs[0], p.at)
    turn = p.math("MULTIPLY", p.math("ARCTAN2", split.outputs[1], split.outputs[0]), 18 / (2 * math.pi))
    gap = p.math("ABSOLUTE", p.math("SUBTRACT", p.math("FRACT", turn), 0.5))
    grain = p.noise(2.6, 9, 0.68, p.stretch((8, 8, 0.6)))
    base = p.ramp(grain, (0.3, "#6F4A2C"), (0.7, "#B98957"))
    seam = p.ramp(gap, (0.42, "#000000"), (0.48, "#FFFFFF"))
    staves = p.done(p.mix(seam, base, "#23160D"), 0.75, p.math("SUBTRACT", grain, seam), 0.01)
    iron = plain("#4A4A48", 0.45, name="hoop")
    out = lambda z: 0.25 + 0.06 * math.sin(math.pi * z / 0.9)
    parts = [lathe([(out(z), z) for z in (0, 0.15, 0.3, 0.45, 0.6, 0.75, 0.9)] + [(0.225, 0.9), (0.225, 0.82)], (0, 0, 0), staves, 22)]
    for z in (0.08, 0.27, 0.6, 0.8):
        parts.append(lathe([(out(z) - 0.004, z - 0.022), (out(z) + 0.008, z - 0.02), (out(z) + 0.008, z + 0.02), (out(z) - 0.004, z + 0.022)], (0, 0, 0), iron, 22))
    parts.append(lathe([(0.2, 0), (0.224, 0.004)], (0, 0, 0.835), plain("#1E3A44", 0.06, name="water"), 18))
    brass = plain("#D2A04A", 0.3, name="brass")
    parts += [tube([(0, -0.27, 0.2), (0, -0.37, 0.2), (0, -0.385, 0.16)], [0.02, 0.018, 0.02], brass, 8), box((0.09, 0.012, 0.02), (0, -0.345, 0.235), brass)]
    ob = bake(bury(join(parts, "barrel")), 1024)
    g = Plant()
    for i in range(3):
        a = i * 2.1
        g.ball(Vector((0, 0, 0.838)) + flat(a) * 0.11, 0.055, "fern", 0.9, 2, 9, 0.12)
    g.ball((0.05, 0.11, 0.86), 0.028, "bloom", 0.98, 3, 7, 0.8)
    return [ob, g.done("plants", foliage_picture(), 0.4)]


def watering_can():
    """0.36 m high. The spout points to +x."""
    enamel = Paint("enamel")
    chips = enamel.ramp(enamel.noise(9, 8, 0.7), (0.66, "#000000"), (0.69, "#FFFFFF"))
    green = enamel.done(enamel.mix(chips, "#3F8A7C", "#59615E"), 0.3, edge=0.004, worn="#8FA8A0")
    parts = [lathe([(0.125, 0), (0.13, 0.012), (0.125, 0.025), (0.118, 0.2), (0.124, 0.21), (0.118, 0.22), (0.112, 0.22), (0.112, 0.17)], (0, 0, 0), green, 20)]
    parts.append(plate_half(green))
    parts.append(tube([(0.1, 0, 0.05), (0.2, 0, 0.13), (0.33, 0, 0.3)], [0.03, 0.022, 0.015], green, 10))
    aim = Matrix.Rotation(0.75, 3, "Y")
    parts.append(lathe([(0.016, 0), (0.045, 0.045), (0.047, 0.055), (0.0, 0.062)], (0.322, 0, 0.29), green, 14, aim))
    arc = [(-0.115 - 0.09 * math.sin(math.pi * i / 8), 0, 0.05 + 0.16 * i / 8) for i in range(9)]
    parts.append(tube(arc, [0.011] * 9, green, 6))
    arc = [(0.11 * math.cos(math.pi * i / 8), 0, 0.21 + 0.13 * math.sin(math.pi * i / 8)) for i in range(9)]
    parts.append(tube(arc, [0.011] * 9, green, 6))
    return [bake(join(parts, "watering_can"), 512)]


def plate_half(mat):
    """The cover over the front half of the can, so that it does not spill."""
    n = 10
    v = [(0.119 * math.cos(math.pi * (i / n - 0.5)), 0.119 * math.sin(math.pi * (i / n - 0.5)), 0.2215) for i in range(n + 1)]
    return solid(v, [tuple(range(n + 1))], mat)


def stepping_stones():
    """Five flat stones along x, 3 m in all, a little prouder than the grass."""
    parts = []
    for i in range(5):
        x, y = -1.22 + i * 0.61, 0.09 * (-1) ** i
        n = 11
        ring = []
        for k in range(n):
            a = 2 * math.pi * k / n
            r = random.uniform(0.215, 0.255) * (1 + 0.14 * math.cos(2 * a + i))
            ring.append(Vector((x + r * math.cos(a), y + r * math.sin(a), 0)))
        mid = Vector((x, y, 0))
        v = [q for q in ring] + [q + Vector((0, 0, 0.055)) for q in ring] + [q.lerp(mid, 0.08) + Vector((0, 0, 0.072)) for q in ring] + [mid + Vector((0, 0, 0.076))]
        f = [(k + a * n, (k + 1) % n + a * n, (k + 1) % n + (a + 1) * n, k + (a + 1) * n) for a in (0, 1) for k in range(n)]
        f += [(2 * n + k, 2 * n + (k + 1) % n, 3 * n) for k in range(n)]
        parts.append(solid(v, f, slab(), smooth=True))
    return [bake(join(parts, "stepping_stones"), 512)]


def slab():
    p = Paint("slab")
    grain = p.noise(7, 10, 0.72)
    base = p.ramp(grain, (0.3, "#8B8578"), (0.7, "#CFC7B4"))
    base = p.mix(0.7, base, p.ramp(p.piece, (0, "#C9C2B4"), (1, "#FFFFFF")), "MULTIPLY")
    moss = p.ramp(p.noise(4, 8, 0.7), (0.56, "#000000"), (0.68, "#B0B0B0"))
    return p.done(p.mix(moss, base, "#7F9150"), 0.92, grain, 0.02)


def cold_frame():
    """1.2 m wide, 0.8 deep: seedlings under a window that stands open. The low side looks south."""
    boards = wood("#D3A777", "#8A6340", "X", 0.4)
    side_boards = wood("#D3A777", "#8A6340", "Y", 0.4)
    white = painted("#F1EEE2")
    parts = [box((1.2, 0.04, 0.26), (0, -0.38, 0.13), boards), box((1.2, 0.04, 0.44), (0, 0.38, 0.22), boards)]
    for s in (-1, 1):
        x = s * 0.58
        v = [(x + dx, y, z) for dx in (-0.02, 0.02) for y, z in ((-0.36, 0), (0.36, 0), (0.36, 0.43), (-0.36, 0.25))]
        parts.append(solid(v, [(3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], side_boards))
    nx, ny = 24, 14
    v = [((i / nx - 0.5) * 1.12, (j / ny - 0.5) * 0.72, 0.13 + random.uniform(-0.01, 0.012)) for j in range(ny + 1) for i in range(nx + 1)]
    parts.append(solid(v, [(j * (nx + 1) + i, j * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i) for j in range(ny) for i in range(nx)], soil(), smooth=True))
    lean = Matrix.Rotation(-0.75, 3, "X")
    hinge = Vector((0, 0.37, 0.45))
    place = lambda x, y, z=0.0: hinge + lean @ Vector((x, y - 0.8, z))
    for x in (-0.57, 0, 0.57):
        parts.append(box((0.06, 0.8, 0.04), place(x, 0.4), white, turn=lean))
    for y in (0.03, 0.4, 0.77):
        parts.append(box((1.08, 0.06, 0.036), place(0, y), white, turn=lean))
    glass = join([box((1.1, 0.76, 0.012), place(0, 0.4), plain("#9FC4CC", 0.08, name="pane"), turn=lean)], "glass")
    parts.append(tube([(0.565, -0.1, 0.3), place(0.565, 0.3, -0.02)], [0.01, 0.01], white, 5))
    ob = bake(bury(join(parts, "cold_frame"), ()), 1024)
    p = Plant()
    for i in range(6):
        for j in range(3):
            at = Vector((-0.44 + i * 0.176, -0.22 + j * 0.2, 0.13))
            kind = ("lettuce", "red", "tomato")[j]
            for k in range(9):
                a = k * 2.4 + i
                p.leaf(at + Vector((0, 0, 0.005 * k)), flat(a, 0.5 + 0.14 * k), (0, 0, 1), random.uniform(0.07, 0.1), 0.06, kind, 0.5 + 0.055 * k, 0.2, 0.2, 1 if k < 5 else 2)
    return [ob, glass, p.done("plants", foliage_picture(), 0.45)]
