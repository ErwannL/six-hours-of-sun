"""The house, in the dress of each place, the shed, the fence and the plot itself."""
import math
import random

import bpy
from mathutils import Matrix, Vector

from kit import *
from plants import foliage_picture, vine

HOUSE = (6.0, 2.5, 4.5)
EAVES, RIDGE = 4.12, 0.78


def roof_place(side, along, up):
    """A spot on the roof: [up] metres from the eaves on the slope facing [side] in y."""
    half = HOUSE[1] / 2 + 0.16
    pitch = math.atan2(RIDGE, half)
    y = side * (half - up * math.cos(pitch))
    return Vector((along, y, EAVES + up * math.sin(pitch))), pitch, half / math.cos(pitch)


def tiles(mat):
    """Round clay tiles, laid one by one."""
    parts, wide, long = [], 0.21, 0.42
    count = int((HOUSE[0] + 0.4) / wide)
    for side in (-1, 1):
        _, pitch, slope = roof_place(side, 0, 0)
        rows = math.ceil(slope / (long * 0.8))
        for row in range(rows):
            for c in range(count):
                x = (c - (count - 1) / 2) * wide
                up = min(row * long * 0.8 + long / 2 - 0.03, slope - long / 2 + 0.05)
                at, _, _ = roof_place(side, x, up)
                arc = [math.pi * i / 6 for i in range(7)]
                v = []
                for end, r in ((-long / 2, 0.112), (long / 2, 0.092)):
                    for shell in (0, 0.018):
                        v += [((r - shell) * math.cos(a), end, (r - shell) * math.sin(a) * 0.8) for a in arc]
                f = [(14 + i, 15 + i, i + 1, i) for i in range(6)]
                f += [(i + 1, 8 + i, 7 + i, i) for i in range(6)]
                part = solid(v, f, mat, smooth=False)
                turn = Matrix.Rotation(0 if side < 0 else math.pi, 4, "Z") @ Matrix.Rotation(pitch + 0.05 + random.uniform(-0.02, 0.02), 4, "X")
                lift = Vector((random.uniform(-0.008, 0.008), 0, 0.03 + row * 0.004))
                part.matrix_world = Matrix.Translation(at + lift) @ turn
                parts.append(part)
    for i in range(16):
        x = (i - 7.5) * 0.405
        arc = [math.pi * k / 6 for k in range(7)]
        v = [(end, 0.15 * math.cos(a), 0.13 * math.sin(a)) for end in (-0.22, 0.22) for a in arc]
        ridge = solid(v, [(k, k + 1, 8 + k, 7 + k) for k in range(6)], mat)
        ridge.matrix_world = Matrix.Translation((x, 0, EAVES + RIDGE + 0.05 + 0.008 * (i % 2)))
        parts.append(ridge)
    return parts


def slates(mat):
    parts, wide, show = [], 0.26, 0.2
    count = int((HOUSE[0] + 0.3) / wide)
    for side in (-1, 1):
        _, pitch, slope = roof_place(side, 0, 0)
        for row in range(math.ceil(slope / show)):
            for c in range(count + row % 2):
                x = (c - (count - 1 + row % 2) / 2) * wide
                at, _, _ = roof_place(side, x, min(row * show + 0.1, slope - 0.05))
                turn = Matrix.Rotation(0 if side < 0 else math.pi, 3, "Z") @ Matrix.Rotation(pitch + 0.07, 3, "X")
                parts.append(box((wide - 0.012, 0.3, 0.018), at + Vector((0, 0, 0.045 + random.uniform(0, 0.006))), mat, turn=turn))
    parts.append(box((HOUSE[0] + 0.3, 0.24, 0.09), (0, 0, EAVES + RIDGE + 0.07), mat, 0.03))
    return parts


def sheets(mat):
    parts = []
    for side in (-1, 1):
        _, pitch, slope = roof_place(side, 0, 0)
        steps, width = 240, HOUSE[0] + 0.4
        v = []
        for up in (-0.06, slope + 0.03):
            for i in range(steps + 1):
                x = i / steps * width - width / 2
                p, _, _ = roof_place(side, x, up)
                v.append(p + Vector((0, 0, 0.05 + 0.022 * math.sin(i / steps * width * 2 * math.pi / 0.16))))
        n = steps + 1
        f = [(i, i + 1, n + i + 1, n + i) for i in range(steps)]
        parts.append(solid(v, f if side < 0 else [q[::-1] for q in f], mat, smooth=True))
    parts.append(box((HOUSE[0] + 0.4, 0.3, 0.05), (0, 0, EAVES + RIDGE + 0.08), mat, 0.02))
    return parts


def window(x, z, w, h, side, trim, shut, pane, sill):
    """The frame, the bars, the shutters and the glass that fill a hole in the wall."""
    face = side * HOUSE[1] / 2
    parts = []
    deep = face - side * 0.12
    for dx in (-w / 2 + 0.035, w / 2 - 0.035, 0):
        parts.append(box((0.07 if dx else 0.045, 0.06, h), (x + dx, deep, z), trim))
    for dz in (-h / 2 + 0.035, h / 2 - 0.035, h * 0.12):
        parts.append(box((w, 0.055, 0.07 if abs(dz) > h * 0.3 else 0.04), (x, deep, z + dz), trim))
    parts.append(box((w + 0.22, 0.24, 0.08), (x, face - side * 0.04, z - h / 2 - 0.03), sill, 0.015))
    if shut:
        for s in (-1, 1):
            cx = x + s * (w / 2 + w / 4 + 0.03)
            y = face + side * 0.035
            for dx in (-w / 4 + 0.03, w / 4 - 0.03):
                parts.append(box((0.06, 0.05, h), (cx + dx, y, z), shut))
            slats = int(h / 0.085)
            for i in range(slats):
                turn = Matrix.Rotation(side * -0.5, 3, "X")
                parts.append(box((w / 2 - 0.08, 0.05, 0.02), (cx, y, z - h / 2 + 0.05 + i * (h - 0.09) / (slats - 1)), shut, turn=turn))
    glass = box((w, 0.02, h), (x, deep - side * 0.03, z), pane)
    return parts, glass


def house(name, wall, roof, trim, shut, door, sill, chimney, bloom):
    w, d, _ = HOUSE
    top = EAVES + RIDGE - 0.06
    v = [(x, y, z) for x in (-w / 2, w / 2) for y, z in ((-d / 2, 0), (d / 2, 0), (d / 2, EAVES + 0.03), (0, top), (-d / 2, EAVES + 0.03))]
    f = [(4, 3, 2, 1, 0), (5, 6, 7, 8, 9)] + [(i, (i + 1) % 5, 5 + (i + 1) % 5, 5 + i) for i in range(5)]
    body = solid(v, f, wall)
    pane = plain("#20303A", 0.08, name="pane")
    parts, panes = [], []
    # The same face to the north and to the south: the player looks from both.
    holes = [(-1.95, 1.55, 0.95, 1.25), (1.95, 1.55, 0.95, 1.25), (-1.95, 3.3, 0.85, 1.05), (0, 3.3, 0.85, 1.05), (1.95, 3.3, 0.85, 1.05)]
    for side in (-1, 1):
        for x, z, ww, hh in holes:
            cut(body, (ww, 0.34, hh), (x, side * d / 2, z))
            made, glass = window(x, z, ww, hh, side, trim, shut, pane, sill)
            parts += made
            panes.append(glass)
        cut(body, (1.0, 0.34, 2.15), (0, side * d / 2, 1.075))
        y = side * (d / 2 - 0.13)
        parts.append(box((1.0, 0.05, 2.15), (0, y, 1.075), trim))
        for i in range(5):
            parts.append(box((0.165, 0.05, 2.02), (-0.36 + i * 0.18, y + side * 0.03, 1.02), door, 0.01))
        for z in (0.45, 1.65):
            parts.append(box((0.88, 0.03, 0.1), (0, y + side * 0.065, z), door, 0.01))
        parts.append(box((0.05, 0.08, 0.05), (0.32, y + side * 0.09, 1.05), sill))
        parts.append(box((1.5, 0.5, 0.14), (0, side * (d / 2 + 0.2), 0.07), sill, 0.03))
        for s in (-1, 1):
            parts.append(box((0.16, 0.1, 2.25), (s * 0.58, side * d / 2, 1.12), sill, 0.02))
        parts.append(box((1.4, 0.12, 0.2), (0, side * d / 2, 2.27), sill, 0.03))
    for x in (-w / 2, w / 2):
        out = 1 if x > 0 else -1
        for y in (-d / 2 + 0.0, d / 2 - 0.0):
            for i in range(14):
                long = 0.34 if i % 2 else 0.2
                parts.append(box((long, 0.3 if i % 2 == 0 else 0.2, 0.27), (x - out * (long / 2 - 0.03), y - (1 if y > 0 else -1) * ((0.3 if i % 2 == 0 else 0.2) / 2 - 0.03), 0.15 + i * 0.29), sill, 0.012))
    # Rafters under the eaves, and a gutter along each.
    for side in (-1, 1):
        for i in range(16):
            at, pitch, _ = roof_place(side, (i - 7.5) * 0.4, 0.14)
            turn = Matrix.Rotation(-side * pitch, 3, "X")
            parts.append(box((0.07, 0.42, 0.09), at - Vector((0, 0, 0.06)), trim, turn=turn))
        gutter = side * (d / 2 + 0.22)
        parts.append(tube([(-3.2, gutter, EAVES - 0.03), (3.2, gutter, EAVES - 0.05)], [0.055, 0.055], shut or trim, 8))
        parts.append(tube([(3.02, gutter, EAVES - 0.05), (3.02, side * (d / 2 + 0.06), EAVES - 0.35), (3.02, side * (d / 2 + 0.06), 0.1)], [0.035] * 3, shut or trim, 8))
    deck = []
    for side in (-1, 1):
        a, _, slope = roof_place(side, 0, -0.03)
        b, _, _ = roof_place(side, 0, slope)
        x = w / 2 + 0.17
        q = [(-x, a.y, a.z), (x, a.y, a.z), (x, b.y, b.z), (-x, b.y, b.z)]
        low = [(p[0], p[1], p[2] - 0.05) for p in q]
        f = [(0, 1, 2, 3), (7, 6, 5, 4), (0, 4, 5, 1), (1, 5, 6, 2), (2, 6, 7, 3), (3, 7, 4, 0)]
        deck.append(solid(q + low, f if side < 0 else [t[::-1] for t in f], trim))
    stack = box((0.62, 0.5, 1.0), (1.9, 0.25, EAVES + 0.85), chimney, 0.02)
    cap = box((0.76, 0.64, 0.09), (1.9, 0.25, EAVES + 1.36), sill, 0.02)
    pots = [tube([(1.9 + dx, 0.25, EAVES + 1.38), (1.9 + dx, 0.25, EAVES + 1.62)], [0.09, 0.075], clay()) for dx in (-0.15, 0.15)]
    ob = bake(join([body, stack, cap] + pots + deck + roof + parts, name), 2048)
    glass = join(panes, "glass")
    return [ob, glass, vine(foliage_picture(), bloom)]


def toulon():
    return house("house", plaster(), tiles(clay()), wood("#8A6A48", "#4E3622", "X"), painted("#7F9FA3"), painted("#5F8287"), stone_plain("#CDBB98"), plaster("#E3CFA8", "#BFA177"), "bloom")


def edinburgh():
    return house("house", stone(), slates(slate()), painted("#EDEAE0"), None, painted("#7A2430"), stone_plain("#A79F90"), stone(), None)


def melbourne():
    p = Paint("boards")
    lap = p.math("FRACT", p.math("MULTIPLY", p.height(), 6.2))
    base = p.mix(p.ramp(lap, (0.02, "#FFFFFF"), (0.12, "#000000")), "#DFE3DC", "#7C8580")
    base = p.mix(0.3, base, p.ramp(p.noise(4, 8), (0.3, "#A0A0A0"), (0.65, "#FFFFFF")), "MULTIPLY")
    boards = p.done(base, 0.7, lap, -0.03)
    return house("house", boards, sheets(tin()), painted("#F4F2EA"), painted("#3E5A4C"), painted("#3E5A4C"), painted("#F4F2EA"), stone(("#7A3B2C", "#8E4A36", "#A2583F", "#6E3427"), "#C9BCA8"), "flower")


def stone_plain(tone):
    p = Paint("dressed stone")
    grain = p.noise(9, 9, 0.7)
    base = p.mix(0.7, tone, p.ramp(grain, (0.3, "#8E8E8E"), (0.65, "#FFFFFF")), "MULTIPLY")
    base = p.mix(0.4, base, p.ramp(p.piece, (0, "#C8C8C8"), (1, "#FFFFFF")), "MULTIPLY")
    return p.done(base, 0.9, grain, 0.015)


def shed():
    w, d, h = 2.0, 1.5, 2.4
    boards = wood("#A9835A", "#5F432B", "Z", 0.6)
    trim = wood("#8C6B49", "#4A3422", "X", 0.4)
    felt = Paint("felt")
    felt = felt.done(felt.ramp(felt.noise(9, 9), (0.3, "#2C3430"), (0.7, "#4E5A50")), 0.95, felt.noise(60, 3), 0.01)
    parts = []

    def top(y):
        return h + 0.13 - (y + d / 2) / d * 0.26

    for side in (-1, 1):
        n = 15
        for i in range(n):
            x = (i + 0.5) / n * w - w / 2
            z = top(side * d / 2)
            jut = random.uniform(-0.006, 0.006)
            parts.append(box((w / n - 0.008, 0.035, z), (x, side * (d / 2 - 0.018) + jut, z / 2), boards, 0.005))
        n = 11
        for i in range(n):
            y = (i + 0.5) / n * d - d / 2
            z = top(y)
            parts.append(box((0.035, d / n - 0.008, z), (side * (w / 2 - 0.018) + random.uniform(-0.006, 0.006), y, z / 2), boards, 0.005))
    core = plain("#241A12", 0.95, name="dark")
    parts.append(box((w - 0.08, d - 0.08, h - 0.25), (0, 0, (h - 0.25) / 2), core))
    for x in (-w / 2, w / 2):
        for y in (-d / 2, d / 2):
            parts.append(box((0.09, 0.09, top(y)), (x * 0.985, y * 0.98, top(y) / 2), trim, 0.01))
    pitch = math.atan2(-0.26, d)
    turn = Matrix.Rotation(pitch, 3, "X")
    parts.append(box((w + 0.24, d + 0.28, 0.06), (0, 0, h + 0.03), trim, turn=turn))
    for i in range(4):
        y = -d / 2 - 0.02 + (i + 0.5) * (d + 0.16) / 4 - 0.04
        parts.append(box((w + 0.28, (d + 0.4) / 4, 0.02), (0, y, top(y) + 0.08), felt, 0.005, Matrix.Rotation(pitch + 0.03, 3, "X")))
    front = -d / 2
    green = painted("#4F6B57")
    for i in range(5):
        parts.append(box((0.158, 0.035, 1.88), (-0.45 - 0.33 + i * 0.165, front - 0.03, 0.98), green, 0.006))
    for z in (0.4, 1.0, 1.6):
        parts.append(box((0.8, 0.03, 0.11), (-0.45, front - 0.06, z), green, 0.006))
    iron = plain("#2A2A2A", 0.45, name="iron")
    for z in (0.4, 1.6):
        parts.append(box((0.4, 0.02, 0.05), (-0.62, front - 0.082, z), iron))
    parts.append(box((0.03, 0.05, 0.16), (-0.12, front - 0.09, 1.0), iron))
    parts.append(box((0.62, 0.03, 0.62), (0.5, front - 0.015, 1.45), plain("#20303A", 0.1, name="pane")))
    white = painted("#E9E5D8")
    for dx, sx in ((-0.32, 0.06), (0, 0.035), (0.32, 0.06)):
        parts.append(box((sx, 0.05, 0.7), (0.5 + dx, front - 0.035, 1.45), white, 0.005))
    for dz, sz in ((-0.32, 0.06), (0, 0.035), (0.32, 0.06)):
        parts.append(box((0.72, 0.056, sz), (0.5, front - 0.035, 1.45 + dz), white, 0.005))
    # A few tools and a pot, so that somebody lives here.
    parts.append(tube([(0.86, front - 0.12, 0.0), (0.9, front - 0.05, 1.5)], [0.018, 0.018], wood("#C9A26C", "#8C6637", "Z", 0)))
    parts.append(box((0.2, 0.02, 0.28), (0.855, front - 0.13, 0.14), iron, turn=Matrix.Rotation(-0.05, 3, "X")))
    parts.append(tube([(0.42, front - 0.18, 0), (0.42, front - 0.18, 0.2), (0.42, front - 0.18, 0.23)], [0.09, 0.125, 0.135], clay(), 14))
    return [bake(join(parts, "shed"), 1024)]


def fence():
    w, h = 4.0, 1.8
    boards = wood("#B08C64", "#6B4E34", "Z", 0.7)
    parts, n = [], 27
    for i in range(n):
        x = (i + 0.5) / n * w - w / 2
        tall = h - random.uniform(0, 0.05)
        half, y = (w / n - 0.012) / 2, -0.055 if i % 2 else 0.055
        t = 0.012
        v = [(sx, sy, z) for sy in (-t, t) for sx, z in ((-half, 0.03), (half, 0.03), (half, tall - 0.06), (0, tall), (-half, tall - 0.06))]
        f = [(0, 1, 2, 3, 4), (9, 8, 7, 6, 5)] + [(i2, 5 + i2, 5 + (i2 + 1) % 5, (i2 + 1) % 5) for i2 in range(5)]
        p = solid(v, f, boards)
        p.matrix_world = Matrix.Translation((x, y, 0)) @ Matrix.Rotation(random.uniform(-0.008, 0.008), 4, "Y")
        parts.append(p)
    rail = wood("#8F6F4E", "#4F3825", "X", 0.5)
    for z in (0.35, 1.4):
        parts.append(box((w, 0.08, 0.1), (0, 0, z), rail, 0.012))
    for x in (-w / 2 + 0.06, 0, w / 2 - 0.06):
        parts.append(box((0.11, 0.11, h + 0.02), (x, 0, h / 2), rail, 0.012))
        parts.append(box((0.15, 0.15, 0.04), (x, 0, h + 0.03), rail, 0.012))
    return [bake(join(parts, "fence"), 1024)]


def bed():
    w, d, h = 1.5, 1.0, 0.26
    boards = wood("#A07A50", "#5B4028", "X", 0.45)
    parts = []
    for side in (-1, 1):
        for i in range(2):
            z = 0.065 + i * 0.13
            parts.append(box((w, 0.045, 0.122), (0, side * (d / 2 - 0.022), z), boards, 0.008))
            parts.append(box((0.045, d - 0.09, 0.122), (side * (w / 2 - 0.022), 0, z), boards, 0.008))
        for x in (-w / 2 + 0.07, w / 2 - 0.07):
            parts.append(box((0.06, 0.06, h + 0.03), (x, side * (d / 2 - 0.07), (h + 0.03) / 2), boards, 0.008))
    # Earth that somebody has raked.
    nx, ny = 46, 30
    v = [
        ((i / nx - 0.5) * (w - 0.08), (j / ny - 0.5) * (d - 0.08), 0.215 + 0.018 * math.sin(j * 1.1) + random.uniform(-0.013, 0.013))
        for j in range(ny + 1)
        for i in range(nx + 1)
    ]
    f = [(j * (nx + 1) + i, j * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i) for j in range(ny) for i in range(nx)]
    parts.append(solid(v, f, soil(), smooth=True))
    return [bake(join(parts, "bed"), 1024)]


def plot():
    """The block of earth the garden is cut from, on a wooden tray. The lawn on top is the game's own."""
    half, deep = 5.0, 0.62
    n = 60
    parts = []
    ring = []
    for a, b in (((-1, -1), (1, -1)), ((1, -1), (1, 1)), ((1, 1), (-1, 1)), ((-1, 1), (-1, -1))):
        ring += [((a[0] + (b[0] - a[0]) * i / n) * half, (a[1] + (b[1] - a[1]) * i / n) * half) for i in range(n)]
    layers = 7
    v = []
    for k in range(layers):
        z = -deep * k / (layers - 1)
        for x, y in ring:
            r = 0 if k == 0 else random.uniform(-0.035, 0.035) - 0.02
            corner = max(abs(x), abs(y))
            v.append((x * (1 + r / corner), y * (1 + r / corner), z))
    m = len(ring)
    f = [((k + 1) * m + i, (k + 1) * m + (i + 1) % m, k * m + (i + 1) % m, k * m + i) for k in range(layers - 1) for i in range(m)]
    parts.append(solid(v, f, earth(), smooth=True))
    dark = wood("#7A5233", "#3F2817", "X", 0.0, "tray")
    dark2 = wood("#7A5233", "#3F2817", "Y", 0.0, "tray2")
    parts.append(box((10.6, 10.6, 0.16), (0, 0, -deep - 0.08), dark, 0.04))
    for s in (-1, 1):
        parts.append(box((10.6, 0.2, 0.3), (0, s * 5.2, -deep + 0.02), dark, 0.04))
        parts.append(box((0.2, 10.2, 0.3), (s * 5.2, 0, -deep + 0.02), dark2, 0.04))
    return [bake(join(parts, "plot"), 2048, reach=0.5)]
