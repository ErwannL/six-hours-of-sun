"""The father's seed box, in which the garden on the table stands: drawers with a picture for each crop, brass on its corners,
a lantern on each of them, and the lid that opens over the first garden.

It turns with the table, so all four sides are the same but for the pictures. The garden lies in it like in a tray:
its wood ends a hand below the lawn, and shades no bed. The enamel on its sides is blank: the game writes the name of the garden there.
It is narrow at its foot, or its far corner would stick out of the volume: TRAY_OUTLINE in core/Table.kt."""
import math
import random

import bpy
import numpy as np
from mathutils import Matrix, Vector
from PIL import Image, ImageDraw

from kit import *

TOP, FACE, BACK, LOW = -0.10, 5.60, 5.50, -1.36
DRAWER = (1.62, 0.70)
MIDDLE = -0.76
PLATE = (2.86, 0.62)
CARDS = ("tomato", "sunflower", "fern", "strawberry", "lettuce", "sun", "mint", "robin")
CARD = 256


def card(what):
    """A label painted by hand: one crop on old paper. Drawn four times too large, then made small."""
    n = CARD * 4
    w, h = n, n // 2
    im = Image.new("RGB", (w, h), "#F3E6C6")
    d = ImageDraw.Draw(im)
    ink = "#5A3B22"
    cx, cy = w / 2, h / 2

    def dot(x, y, r, colour, ry=None):
        ry = ry or r
        d.ellipse([x - r, y - ry, x + r, y + ry], fill=colour)

    def leaf(x, y, long, wide, turn, colour, vein=None):
        pts = []
        for i in range(25):
            t = i / 12
            s = 1 if t <= 1 else -1
            u = t if t <= 1 else 2 - t
            pts.append((u * long, s * wide / 2 * math.sin(math.pi * u ** 0.8)))
        c, s_ = math.cos(turn), math.sin(turn)
        d.polygon([(x + a * c - b * s_, y + a * s_ + b * c) for a, b in pts], fill=colour)
        if vein:
            d.line([(x, y), (x + long * 0.85 * c, y + long * 0.85 * s_)], fill=vein, width=5)

    green, deep, pale = "#5E8F3A", "#2F6135", "#9CBF55"
    if what == "tomato":
        for x, y, r in ((cx - 130, cy + 30, 120), (cx + 130, cy + 40, 110), (cx, cy + 60, 135)):
            dot(x, y, r, "#A92A1C", r * 0.88)
            dot(x - 8, y - 8, r * 0.9, "#D8432A", r * 0.78)
            dot(x - r * 0.4, y - r * 0.35, r * 0.2, "#F39A78")
            for k in range(5):
                leaf(x, y - r * 0.72, r * 0.55, r * 0.2, -math.pi / 2 + (k - 2) * 0.75, deep)
        leaf(cx + 20, cy - 80, 250, 90, -0.35, green, pale)
        leaf(cx - 20, cy - 80, 250, 90, math.pi + 0.35, green, pale)
    elif what == "sunflower":
        d.line([(cx, cy), (cx, h - 40)], fill=deep, width=26)
        leaf(cx, h - 60, 260, 110, -0.4, green, pale)
        leaf(cx, h - 60, 260, 110, math.pi + 0.4, green, pale)
        for ring, colour in ((0, "#D98A12"), (0.5, "#F6BE2C")):
            for k in range(16):
                a = (k + ring) * math.pi / 8
                leaf(cx + 60 * math.cos(a), cy - 30 + 60 * math.sin(a), 150, 62, a, colour)
        dot(cx, cy - 30, 92, "#4A2A14")
        dot(cx, cy - 30, 60, "#7A4A20")
    elif what == "fern":
        # Three fronds that lean over, each with many small leaves, and a young one still rolled up.
        for lean, long in ((-1.0, 470), (0.95, 450), (0.12, 440)):
            x, y, a, n_ = cx - 20 + lean * 30, h - 30, -math.pi / 2 + lean * 0.35, 17
            for k in range(n_):
                t = k / n_
                a += lean * 0.075
                x2, y2 = x + math.cos(a) * long / n_, y + math.sin(a) * long / n_
                d.line([(x, y), (x2, y2)], fill=deep, width=10)
                for s in (-1, 1):
                    leaf(x2, y2, 118 * math.sin(math.pi * min(0.25 + t * 0.8, 1)) + 14, 25, a + s * 1.25, green if s < 0 else "#7FAE4C")
                x, y = x2, y2
        for k in range(30):
            a = k * 0.33
            dot(cx + 190 + math.cos(a) * (58 - 1.7 * k), h - 170 + math.sin(a) * (58 - 1.7 * k), 11, "#8FBC55")
        d.line([(cx + 60, h - 20), (cx + 190, h - 60), (cx + 248, h - 165)], fill="#8FBC55", width=20)
    elif what == "strawberry":
        for x, y, r in ((cx - 125, cy + 30, 105), (cx + 125, cy + 45, 100)):
            d.polygon([(x - r, y - r * 0.5), (x + r, y - r * 0.5), (x + r * 0.62, y + r * 0.6), (x, y + r * 1.35), (x - r * 0.62, y + r * 0.6)], fill="#D23131")
            dot(x, y - r * 0.32, r, "#D23131", r * 0.62)
            for i in range(9):
                dot(x + (i % 3 - 1) * r * 0.5, y - r * 0.2 + (i // 3) * r * 0.42, 9, "#F8D98A", 13)
            for k in range(5):
                leaf(x, y - r * 0.8, r * 0.75, 42, math.pi / 2 + (k - 2) * 0.8, green)
        for k in range(5):
            dot(cx + 48 * math.cos(k * 1.257), 110 + 48 * math.sin(k * 1.257), 38, "#FFFFFF")
        dot(cx, 110, 30, "#F2B233")
    elif what == "lettuce":
        for r, colour in ((215, deep), (180, green), (140, pale), (95, "#C6DB86"), (50, "#E6EDB6")):
            for k in range(11):
                a = k * 2 * math.pi / 11 + r
                dot(cx + r * 0.75 * math.cos(a) * 1.25, cy + 15 + r * 0.75 * math.sin(a), r * 0.36, colour)
            dot(cx, cy + 15, r * 0.85, colour)
    elif what == "sun":
        for k in range(24):
            a = math.pi + k * math.pi / 23
            long = 330 if k % 2 else 250
            leaf(cx + 120 * math.cos(a), h - 60 + 120 * math.sin(a), long - 120, 34, a, "#E08A1E" if k % 2 else "#F4B93A")
        dot(cx, h - 60, 145, "#F4B93A")
        dot(cx, h - 60, 112, "#FBD763")
        d.rectangle([44, h - 62, w - 45, h - 40], fill="#4F8A9A")
    elif what == "mint":
        d.line([(cx, h - 40), (cx, 100)], fill=deep, width=16)
        for k in range(4):
            y, long = h - 70 - k * 90, 250 - k * 40
            for s in (0, math.pi):
                leaf(cx, y, long, long * 0.45, (-0.35 if s == 0 else math.pi + 0.35), green if k % 2 else "#74A84B", pale)
        for i in range(6):
            dot(cx + (i % 3 - 1) * 20, 66 + (i // 3) * 28, 17, "#B58AC8")
    else:
        d.line([(120, h - 90), (w - 120, h - 60)], fill=ink, width=22)
        dot(cx, cy + 20, 165, "#7A5B3E", 140)
        dot(cx + 85, cy - 80, 98, "#7A5B3E")
        dot(cx + 65, cy + 35, 118, "#E2662C", 105)
        dot(cx + 105, cy - 62, 72, "#E2662C")
        dot(cx + 105, cy - 108, 15, "#1E1510")
        d.polygon([(cx + 172, cy - 92), (cx + 235, cy - 72), (cx + 172, cy - 54)], fill="#C99A3A")
        d.polygon([(cx - 130, cy - 40), (cx - 330, cy - 90), (cx - 310, cy - 10), (cx - 120, cy + 70)], fill="#5C432C")
        for x in (cx - 10, cx + 50):
            d.line([(x, cy + 145), (x, h - 78)], fill=ink, width=12)
    d.rectangle([14, 14, w - 15, h - 15], outline="#B8602C", width=12)
    d.rectangle([38, 38, w - 39, h - 39], outline="#B8602C", width=4)
    return im.resize((CARD, CARD // 2), Image.LANCZOS)


def paper(what):
    """The paint of a card: its picture, laid on by its corners."""
    im = card(what)
    px = np.asarray(im, np.float32)[::-1] / 255
    image = bpy.data.images.new("card " + what, im.width, im.height)
    image.pixels.foreach_set(np.concatenate([px, np.ones((*px.shape[:2], 1), np.float32)], 2).ravel())
    p = Paint("card " + what)
    t = p.node("ShaderNodeTexImage", image=image, extension="EXTEND")
    p.put(t.inputs[0], p.node("ShaderNodeUVMap", uv_map="card").outputs[0])
    age = p.ramp(p.noise(5, 6), (0.3, "#E4D2AC"), (0.65, "#FFFFFF"))
    return p.done(p.mix(0.55, t.outputs[0], age, "MULTIPLY"), 0.85)


def timber(along, tones, edge, worn, name):
    """Oiled wood that hands have carried for forty years: dark in its grain, pale on its edges, a few old knocks."""
    p = Paint(name)
    scale = {"X": (0.30, 6, 6), "Y": (6, 0.30, 6), "Z": (6, 6, 0.30)}[along]
    grain = p.noise(2.2, 10, 0.66, p.stretch(scale), 1.4)
    fine = p.noise(9, 6, 0.6, p.stretch(scale))
    base = p.ramp(grain, (0.27, tones[0]), (0.5, tones[1]), (0.74, tones[2]))
    base = p.mix(0.35, base, p.ramp(fine, (0.35, "#9A8A7C"), (0.6, "#FFFFFF")), "MULTIPLY")
    base = p.mix(0.5, base, p.ramp(p.noise(0.8, 4), (0.3, "#C8AE98"), (0.7, "#FFFFFF")), "MULTIPLY")
    rough = p.ramp(grain, (0.3, "#FFFFFF"), (0.7, "#E8E8E8"))
    return p.done(base, rough, grain, 0.006, edge=edge, worn=worn)


def milk_paint(colour, light, wood_, name):
    """Paint that he mixed himself, brushed on thick, and gone where fingers pull."""
    p = Paint(name)
    stroke = p.noise(3.0, 8, 0.7, p.stretch((0.5, 12, 12)))
    base = p.mix(p.ramp(stroke, (0.35, "#000000"), (0.7, "#B0B0B0")), colour, light)
    chips = p.noise(7, 9, 0.72)
    base = p.mix(p.ramp(chips, (0.70, "#000000"), (0.73, "#FFFFFF")), base, wood_)
    return p.done(base, 0.62, stroke, 0.005, edge=0.03, worn=wood_)


def side(q):
    """Turns what was made for the south side to side [q]."""
    return Matrix.Rotation(q * math.pi / 2, 4, "Z")


def alike(ob, kind):
    """One of many: all of a [kind] share their place in the picture."""
    return twin(ob, kind)


def carcass():
    honey = ("#4E2411", "#9A5426", "#CF8A45")
    wood_ = {k: timber(k, honey, 0.02, "#E9B878", "cherry " + k) for k in "XYZ"}
    paint = milk_paint("#2E6E70", "#4E9490", "#C58A50", "milk paint")
    dark = plain("#1B0F08", 0.95, name="dark")
    enamel = plain("#17406F", 0.25, name="enamel", edge=0.01)
    papers = {c: paper(c) for c in CARDS}
    outline = [
        (5.105, -0.62), (5.105, -0.17), (5.12, -0.125), (5.165, TOP), (5.60, TOP), (5.665, -0.115), (5.705, -0.155), (5.715, -0.205), (5.70, -0.25),
        (5.655, -0.285), (5.64, -0.32), (5.61, -0.345), (FACE, -0.36), (FACE, -0.385), (BACK, -0.385), (BACK, -1.135), (FACE, -1.135), (5.59, -1.145), (5.565, -1.17), (5.50, -1.17), (5.50, LOW),
    ]
    parts = []
    for q in range(4):
        spin = side(q)
        for i, ((r1, z1), (r2, z2)) in enumerate(zip(outline, outline[1:])):
            # In two halves: what is long and thin would set the scale for the whole picture.
            for half in (-1, 1):
                ends = [(-r1, 0), (-r2, 0)] if half < 0 else [(0, r1), (0, r2)]
                v = [(ends[0][0], -r1, z1), (ends[0][1], -r1, z1), (ends[1][1], -r2, z2), (ends[1][0], -r2, z2)]
                ob = solid(v, [(3, 2, 1, 0)], dark if r1 == r2 == BACK else wood_["X"])
                parts.append(alike(ob, i * 2 + (half > 0)))
                parts[-1].matrix_world = spin

        def add(size, at, mat, kind, bevel=0.0):
            ob = box(size, at, mat, bevel)
            ob.matrix_world = spin @ ob.matrix_world
            parts.append(alike(ob, kind))

        high = 0.75
        thick = FACE - BACK
        for n, s in enumerate((-1, 1)):
            add((0.54, thick + 0.01, high), (s * 5.325, -BACK - thick / 2 + 0.005, MIDDLE), wood_["Z"], 60 + n)
            add((0.09, thick, high), (s * 3.33, -BACK - thick / 2, MIDDLE), wood_["Z"], 62 + n)
            add((0.09, thick, high), (s * 1.62, -BACK - thick / 2, MIDDLE), wood_["Z"], 64 + n)
        for n, x in enumerate((-4.18, -2.475, 2.475, 4.18)):
            add((DRAWER[0], 0.13, DRAWER[1]), (x, -BACK - 0.065, MIDDLE), paint, 70 + n, 0.035)
            ob = solid([(x + a * 0.40, -BACK - 0.142, MIDDLE + 0.10 + b * 0.20) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))], [(0, 1, 2, 3)], papers[CARDS[n + 4 * (q % 2)]])
            uv = ob.data.uv_layers.new(name="card")
            for i, c in enumerate(((0, 0), (1, 0), (1, 1), (0, 1))):
                uv.data[i].uv = c
            ob.matrix_world = spin
            parts.append(alike(ob, 80 + n + 4 * (q % 2)))
        add((3.0, 0.05, 0.72), (0, -BACK - 0.025, MIDDLE), wood_["X"], 66)
        add((PLATE[0], 0.05, PLATE[1]), (0, -BACK - 0.07, MIDDLE), enamel, 67, 0.02)

    # The gap between the lawn and the wood is full of thyme and moss, in cushions. The flowers in it come with the lawn: hem in plants.py.
    moss = Paint("moss")
    lumps, leaves = moss.noise(5, 5, 0.6), moss.cells(17)
    green = moss.ramp(leaves.outputs[0], (0.0, "#B4C76A"), (0.32, "#7E9E40"), (0.62, "#46602A"))
    green = moss.mix(moss.ramp(lumps, (0.52, "#000000"), (0.66, "#9A9A9A")), green, "#8C7A4A")
    moss = moss.done(green, 0.95, leaves.outputs[0], -0.03)
    n = 44
    for q in range(4):
        v = []
        for i in range(n + 1):
            for r, z in ((4.96, -0.02), (5.045, 0.012), (5.14, -0.13)):
                x = (2 * i / n - 1) * r
                swell = 0.035 * math.sin(i * 1.9 + q) * math.sin(i * 0.83) + random.uniform(-0.012, 0.012)
                v.append(side(q) @ Vector((x, -r + (random.uniform(-0.01, 0.01) if 0 < i < n else 0), z + (swell if r == 5.045 and 0 < i < n else 0))))
        parts.append(solid(v, [(3 * i + k, 3 * i + k + 1, 3 * i + k + 4, 3 * i + k + 3) for i in range(n) for k in range(2)], moss, smooth=True))
    ob = join(parts, "plot")
    # The cards know their own place in their pictures. The picture of the box gets another one.
    ob.data.uv_layers.active = ob.data.uv_layers.new(name="UVMap")

    def room(middle, normal):
        r = max(abs(middle.x), abs(middle.y))
        if r < 5.11 or normal.z < -0.6:
            return 0.55
        return 2.6 if r > BACK + 0.14 and abs(middle.z - MIDDLE - 0.1) < 0.02 else 1.0

    bake(ob, 1024, shade=0.7, reach=0.3, share=True, room=room, normal_pixels=512)
    ob.data.uv_layers.remove(ob.data.uv_layers["card"])
    return ob


def screw(spin, x, y, z, r, mat, out=True):
    """[out]: in an upright face, or else in one that looks up."""
    turn = Matrix.Rotation(math.pi / 2, 3, "X") if out else Matrix()
    ob = lathe([(r, 0), (r * 0.8, r * 0.45), (0.001, r * 0.6)], (0, 0, 0), mat, 7, None)
    ob.matrix_world = spin @ Matrix.Translation((x, y, z)) @ turn.to_4x4()
    return ob


def fittings():
    """All that is of brass, and the glass of the lanterns."""
    p = Paint("brass")
    tone = p.ramp(p.noise(2.5, 6), (0.3, "#B07A2A"), (0.6, "#E2AE4C"))
    brass = p.done(tone, 0.3, edge=0.01, worn="#FFE09A")
    parts, glass = [], []
    for q in range(4):
        spin = side(q)

        def add(size, at, bevel=0.0, turn=None):
            ob = box(size, at, brass, bevel, turn)
            ob.matrix_world = spin @ ob.matrix_world
            parts.append(ob)

        # A line of brass let into the wood, all around.
        v = [(-5.27, -5.27, TOP + 0.004), (5.27, -5.27, TOP + 0.004), (5.305, -5.305, TOP + 0.004), (-5.305, -5.305, TOP + 0.004)]
        ob = solid(v, [(3, 2, 1, 0)], brass)
        ob.matrix_world = spin
        parts.append(ob)
        # On the corner: a square on top, and a strap down each side.
        add((0.44, 0.44, 0.02), (5.42, -5.42, TOP + 0.008), 0.008)
        for s in (-1, 1):
            add((0.24, 0.02, 0.64), (s * 5.475, -FACE - 0.006, MIDDLE + 0.03), 0.007)
            for z in (-0.23, 0.29):
                parts.append(screw(spin, s * 5.46, -FACE - 0.014, MIDDLE + z, 0.032, brass))
            add((0.4, 0.02, 0.12), (s * 5.296, -5.496, -1.30), 0.006)
        for x in (-4.18, -2.475, 2.475, 4.18):
            y, z = -BACK - 0.13, MIDDLE + 0.10
            # A frame for the card, with a cup below it to pull at.
            for s in (-1, 1):
                add((0.035, 0.03, 0.47), (x + s * 0.42, y - 0.01, z))
                add((0.805, 0.03, 0.035), (x, y - 0.01, z + s * 0.217))
            n, rows, v = 8, 4, []
            for j in range(rows + 1):
                b = j / rows * math.pi / 2
                for i in range(n + 1):
                    a = i / n * math.pi
                    v.append((x - math.cos(a) * (0.23 - 0.03 * math.sin(b)), y - 0.095 * math.sin(a) ** 0.7 * math.cos(b * 0.72), MIDDLE - 0.265 + 0.125 * math.sin(b)))
            w = n + 1
            ob = solid(v, [(j * w + i, j * w + i + 1, (j + 1) * w + i + 1, (j + 1) * w + i) for j in range(rows) for i in range(n)], brass, smooth=True)
            ob.matrix_world = spin
            parts.append(ob)
        # A hinge of the lid in the middle, where the two boards of the edge meet.
        add((0.62, 0.36, 0.02), (0, -5.415, TOP + 0.008), 0.007)
        for x in (-0.24, 0.24):
            for y in (-5.32, -5.51):
                parts.append(screw(spin, x, y, TOP + 0.018, 0.026, brass, out=False))
        # The frame of the enamel.
        w, h = PLATE[0] / 2 + 0.02, PLATE[1] / 2 + 0.01
        for s in (-1, 1):
            add((0.045, 0.05, 2 * h + 0.045), (s * w, -BACK - 0.085, MIDDLE), 0.012)
            add((2 * w - 0.045, 0.05, 0.045), (0, -BACK - 0.085, MIDDLE + s * h), 0.012)
            for z in (-1, 1):
                parts.append(screw(spin, s * (w - 0.1), -BACK - 0.095, MIDDLE + z * (h - 0.09), 0.028, brass))
        # The lantern: low enough to hide nothing of the lawn from a player who looks over its corner.
        at = spin @ Vector((5.42, -5.42, TOP + 0.018))
        spin3 = spin.to_3x3()

        def stand(size, x, y, z, bevel=0.0, mat=brass):
            ob = box(size, at + spin3 @ Vector((x, y, z)), mat, bevel, spin3)
            (parts if mat is brass else glass).append(ob)

        stand((0.26, 0.26, 0.03), 0, 0, 0.015, 0.01)
        for x in (-1, 1):
            for y in (-1, 1):
                stand((0.025, 0.025, 0.23), x * 0.095, y * 0.095, 0.145)
        stand((0.17, 0.17, 0.225), 0, 0, 0.145, 0, lamp)
        ob = lathe([(0.17, 0.0), (0.175, 0.018), (0.09, 0.075), (0.045, 0.09), (0.04, 0.12), (0.055, 0.128), (0.001, 0.15)], at + Vector((0, 0, 0.26)), brass, 8, Matrix.Rotation(math.pi / 8, 3, "Z"))
        parts.append(ob)
    ob = bake(join(parts, "brass"), 512, shade=0.7, reach=0.25, share=True)
    # The headset paints it as metal: glTF needs one number for that, and no picture.
    nodes, links = ob.data.materials[0].node_tree.nodes, ob.data.materials[0].node_tree.links
    out = next(n for n in nodes if n.type == "BSDF_PRINCIPLED")
    for name, value in (("Roughness", 0.34), ("Metallic", 0.6)):
        for link in list(out.inputs[name].links):
            links.remove(link)
        out.inputs[name].default_value = value
    for link in list(out.inputs["Normal"].links):
        links.remove(link)
    return [ob, join(glass, "lamps")]


lamp = None


def seed_box():
    global lamp
    lamp = plain("#3A2A18", 0.1, name="lamp glass")
    lamp.use_backface_culling = True
    return [carcass(), *fittings()]


# ---------------------------------------------------------------- the lid

HALF_LID, LID_BOARDS, BOARD_THICK = 4.92, 4, 0.09
LID_DOTS = 512


def lid_picture():
    """A quarter of what he painted on the lid, from its middle to its corner: the sun, a ring with the hours, and a wreath.
    The other three are its mirror images."""
    n = LID_DOTS * 4
    im = Image.new("RGB", (n, n), "#245F63")
    d = ImageDraw.Draw(im)
    unit = n / HALF_LID

    def polar(r, a):
        # The middle of the lid is the lower left corner of the picture.
        return r * math.cos(a) * unit, n - r * math.sin(a) * unit

    def disc(r, colour, at=(0, 0)):
        x, y = polar(math.hypot(*at), math.atan2(at[1], at[0])) if at != (0, 0) else (0, n)
        d.ellipse([x - r * unit, y - r * unit, x + r * unit, y + r * unit], fill=colour)

    def ray(a, r1, r2, wide, colour):
        d.polygon([polar(r1, a - wide), polar(r1 + (r2 - r1) * 0.55, a - wide * 0.45), polar(r2, a), polar(r1 + (r2 - r1) * 0.55, a + wide * 0.45), polar(r1, a + wide)], fill=colour)

    def leaf(x, y, long, wide, turn, colour, vein):
        side_ = [(t / 12, wide / 2 * math.sin(math.pi * (t / 12) ** 0.8)) for t in range(13)]
        pts = [(u * long, w) for u, w in side_] + [(u * long, -w) for u, w in side_[::-1]]
        c, s = math.cos(turn), math.sin(turn)
        d.polygon([((x + a * c - b * s) * unit, n - (y + a * s + b * c) * unit) for a, b in pts], fill=colour)
        d.line([(x * unit, n - y * unit), ((x + long * 0.8 * c) * unit, n - (y + long * 0.8 * s) * unit)], fill=vein, width=5)

    disc(3.72, "#E9B44A")
    disc(3.64, "#F4E7C8")
    disc(3.02, "#E9B44A")
    disc(2.95, "#F7D98C")
    for k in range(13):
        a = k * math.pi / 24
        ray(a, 1.0, 2.86 if k % 2 == 0 else 2.2, 0.085, "#D9622B" if k % 2 == 0 else "#EE9A2E")
        # The hours of a day, on the ring.
        x, y = 3.33 * math.cos(a * 1.0), 3.33 * math.sin(a * 1.0)
        if k % 2 == 0:
            disc(0.10 if k % 6 else 0.16, "#245F63" if k % 6 else "#C4452A", (x, y))
    disc(1.22, "#D9622B")
    disc(1.12, "#F2A92F")
    disc(0.86, "#F9C850")
    # A wreath in the corner, and a flower in it.
    for along in (False, True):
        for k in range(9):
            t = 0.35 + k * 0.5
            x, y, a = t, 4.27 + 0.05 * math.sin(k * 2.1), 0.0
            if t > 4.1:
                continue
            for s in (-1, 1):
                turn = a + s * 0.75
                p, q = (x, y) if along else (y, x)
                leaf(p, q, 0.44, 0.19, turn if along else math.pi / 2 - turn, "#8DB65A" if s > 0 else "#5E9A4E", "#D7E3A4")
        for k in range(5):
            x = 0.1 + k * 1.0
            if x < 4.0:
                disc(0.10, "#D8432A", (x, 4.27) if along else (4.27, x))
                disc(0.035, "#F7C9A8", (x - 0.03, 4.30) if along else (4.24, x + 0.03))
    for k in range(12):
        a = k * math.pi / 6
        for r, w, colour in ((0.52, 0.25, "#F6BE2C"),):
            leaf(4.18 + 0.12 * math.cos(a), 4.18 + 0.12 * math.sin(a), r - 0.08, w, a, colour, "#D98A12")
    disc(0.19, "#4A2A14", (4.18, 4.18))
    disc(0.11, "#7A4A20", (4.18, 4.18))
    for r, colour, w in ((4.62, "#F4E7C8", 0.035), (4.74, "#E9B44A", 0.05)):
        for pts in (((0, r), (r, r)), ((r, 0), (r, r))):
            d.line([(x * unit, n - y * unit) for x, y in pts], fill=colour, width=int(w * unit))
    px = np.asarray(im.resize((LID_DOTS,) * 2, Image.LANCZOS), np.float32)[::-1] / 255
    # Brushed on by hand along the boards, and worn through to the wood where they rub.
    y, x = (np.mgrid[0:LID_DOTS, 0:LID_DOTS] + 0.5) / LID_DOTS * HALF_LID
    rng = np.random.default_rng(3)

    def grain(across, along):
        small = rng.normal(size=(LID_DOTS // along + 2, LID_DOTS // across + 2))
        wide = np.asarray(Image.fromarray(small.astype(np.float32)).resize((LID_DOTS, LID_DOTS), Image.BICUBIC))
        return wide / wide.std()

    stroke, spots = grain(3, 90), grain(7, 22) + 0.6 * grain(3, 9)
    px = px * (1 + 0.05 * stroke + 0.03 * grain(40, 60))[..., None]
    edge = np.minimum(x % (HALF_LID / LID_BOARDS), HALF_LID / LID_BOARDS - x % (HALF_LID / LID_BOARDS))
    worn = np.clip((spots + 1.4 * np.exp(-edge / 0.05) - 1.9) * 3, 0, 1)[..., None]
    wood_ = np.array((0.80, 0.55, 0.32)) * (1 + 0.12 * stroke)[..., None]
    px = px + (wood_ - px) * worn
    px = px * (1 - 0.45 * np.exp(-edge / 0.018))[..., None]
    return picture("lid_colour", np.clip(px, 0, 1), (LID_DOTS,) * 2, False)


def lid():
    """Eight boards. Each hangs by its middle, and the game moves it: BoxLid.kt."""
    image, boards = lid_picture(), []
    long = HALF_LID / LID_BOARDS
    for s, name in ((1, "east"), (-1, "west")):
        for i in range(LID_BOARDS):
            middle = s * long * (i + 0.5)
            halves = [box((long - 0.012, HALF_LID, BOARD_THICK), (0, y * HALF_LID / 2, 0), plain("#245F63"), 0.018) for y in (-1, 1)]
            ob = join(halves, f"{name}_{i}")
            layer = ob.data.uv_layers.new(name="UVMap")
            for p in ob.data.polygons:
                for j in p.loop_indices:
                    c = ob.data.vertices[ob.data.loops[j].vertex_index].co
                    layer.data[j].uv = (min(abs(c.x + middle) / HALF_LID, 0.998), min(abs(c.y) / HALF_LID, 0.998))
            finish(ob, {"colour": image, "roughness": 0.7})
            ob.location.x = middle
            ob.location.z = 0.18
            boards.append(ob)
    paint = boards[0].data.materials[0]
    for ob in boards:
        ob.data.materials[0] = paint
    return boards
