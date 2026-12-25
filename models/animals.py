"""Those who come when a garden is well. Real sizes in garden metres, so on the table they are tiny: scale them up.
All look towards -y (south, +z in the game) and stand on the ground at the origin."""
import math
import random

import bpy
import bmesh  # Only known once bpy is there.
from mathutils import Matrix, Vector

from kit import *


def tilt(degrees, axis="X"):
    return Matrix.Rotation(math.radians(degrees), 3, axis)


def coat(base, *patches, name="coat", hair=0.18, scale=60, stretch=(1, 1, 1)):
    """Fur or feathers. [patches]: (centre, radius, colour, softness), painted one over the other."""
    p = Paint(name)
    grain = p.noise(scale, 6, 0.7, p.stretch(stretch))
    colour = linear(base)
    for centre, radius, tone, soft in patches:
        d = p.node("ShaderNodeVectorMath", operation="DISTANCE")
        p.put(d.inputs[0], p.at)
        d.inputs[1].default_value = centre
        far = p.math("DIVIDE", d.outputs["Value"], radius)
        far = p.math("ADD", far, p.math("MULTIPLY", p.math("SUBTRACT", grain, 0.5), soft))
        colour = p.mix(p.ramp(far, (0.92, "#FFFFFF"), (1.0, "#000000")), colour, tone)
    colour = p.mix(hair, colour, p.ramp(grain, (0.3, "#4A4038"), (0.7, "#FFFFFF")), "MULTIPLY")
    return p.done(colour, 0.9)


def mark(ob, number):
    """Remembers which part a face belongs to, through joining and baking."""
    layer = ob.data.attributes.new("part", "INT", "FACE")
    layer.data.foreach_set("value", [number] * len(ob.data.polygons))
    return ob


def split(ob, names):
    """Cuts a baked animal at its joints. [names]: (name, joint). All parts keep one shared picture."""
    ids = [d.value for d in ob.data.attributes["part"].data]
    made = []
    for number, (name, joint) in enumerate(names):
        part = ob.copy()
        part.data = ob.data.copy()
        bpy.context.collection.objects.link(part)
        bm = bmesh.new()
        bm.from_mesh(part.data)
        bm.faces.ensure_lookup_table()
        bmesh.ops.delete(bm, geom=[f for f in bm.faces if ids[f.index] != number], context="FACES")
        bm.to_mesh(part.data)
        bm.free()
        part.data.transform(Matrix.Translation(-Vector(joint)))
        part.location = joint
        part.name = part.data.name = name
        made.append(part)
    bpy.data.objects.remove(ob)
    return made


def eye(at, r, mat, shine):
    side = 1 if at[0] > 0 else -1
    return [
        lathe([(r * 0.5, -r * 0.8), (r, 0), (r * 0.7, r * 0.7), (0.0001, r)], at, mat, 8, Matrix.Rotation(side * math.pi / 2, 3, "Y")),
        box((r * 0.3, r * 0.5, r * 0.5), (at[0] + side * r * 0.85, at[1] - r * 0.25, at[2] + r * 0.35), shine),
    ]


def feather(points, thick, mat):
    """A flat wing or tail from its outline seen from the side: (y, z) pairs."""
    n = len(points)
    v = [(s * thick / 2, y, z) for s in (-1, 1) for y, z in points]
    f = [tuple(range(n)), tuple(reversed(range(n, 2 * n)))] + [(n + i, n + (i + 1) % n, (i + 1) % n, i) for i in range(n)]
    return solid(v, f, mat)


def robin():
    """0.14 m from beak to tail. Nodes: body, wing_left and wing_right (turn about y to open), head (turn as you like).
    In the game's axes the wings hinge about z, the line from tail to beak."""
    plumage = coat(
        "#7A6248",
        ((0, -0.052, 0.045), 0.052, "#F1ECE2", 0.25),
        ((0, -0.062, 0.088), 0.045, "#E8651C", 0.22),
        name="robin", scale=90,
    )
    face = coat("#7A6248", ((0, -0.078, 0.112), 0.029, "#E8651C", 0.2), name="robin head", scale=90)
    dark, shine, leg = plain("#120D0A", 0.1, name="eye"), plain("#FFFFFF", 0.2, name="shine"), plain("#6E4630", 0.6, name="leg")
    body = melt([((0, -0.012, 0.062), (0.034, 0.044, 0.036), tilt(-25)), ((0, 0.02, 0.05), (0.024, 0.04, 0.022), tilt(12)), ((0, -0.03, 0.09), (0.026, 0.024, 0.026), None)], plumage, 900, 0.005, 5)
    tail = box((0.022, 0.06, 0.005), (0, 0.078, 0.05), plumage, 0.002, tilt(8))
    legs = []
    for s in (-1, 1):
        legs.append(tube([(s * 0.013, -0.004, 0.035), (s * 0.015, 0.002, 0.016), (s * 0.015, -0.004, 0.003)], [0.004, 0.0022, 0.0022], leg, 5))
        for a in (-0.5, 0, 0.5, math.pi):
            legs.append(tube([(s * 0.015, -0.004, 0.003), (s * 0.015 + 0.016 * math.sin(a), -0.004 - 0.016 * math.cos(a), 0.0015)], [0.002, 0.001], leg, 4))
    head = melt([((0, -0.04, 0.112), (0.0255, 0.027, 0.0245), None), ((0, -0.032, 0.098), (0.02, 0.02, 0.02), None)], face, 480, 0.005, 3)
    beak = lathe([(0.0062, 0), (0.004, 0.009), (0.0004, 0.018)], (0, -0.063, 0.11), plain("#2B211B", 0.4, name="beak"), 6, tilt(95))
    heads = [head, beak] + eye((0.0192, -0.055, 0.117), 0.0046, dark, shine) + eye((-0.0192, -0.055, 0.117), 0.0046, dark, shine)
    quills = Paint("quills")
    split_ = quills.node("ShaderNodeSeparateXYZ")
    quills.put(split_.inputs[0], quills.at)
    line = quills.math("FRACT", quills.math("MULTIPLY", quills.math("ADD", split_.outputs[2], quills.math("MULTIPLY", split_.outputs[1], 0.35)), 170))
    quill = quills.done(quills.mix(quills.ramp(line, (0.0, "#FFFFFF"), (0.35, "#000000")), "#6B543D", "#3F3024"), 0.85)
    outline = [(-0.028, 0.078), (-0.012, 0.09), (0.012, 0.085), (0.04, 0.066), (0.07, 0.05), (0.045, 0.046), (0.012, 0.045), (-0.016, 0.055)]
    wings = []
    for s in (-1, 1):
        w = feather(outline, 0.006, quill)
        w.matrix_world = Matrix.Translation((s * 0.034, 0, 0)) @ Matrix.Rotation(-s * 0.16, 4, "Z")
        m = w.modifiers.new("b", "BEVEL")
        m.width, m.segments = 0.0022, 2
        apply(w)
        wings.append(w)
    whole = [mark(join([body, tail, *legs], "body"), 0), mark(wings[0], 1), mark(wings[1], 2), mark(join(heads, "head"), 3)]
    ob = bake(join(whole, "robin"), 512, reach=0.04, shade=0.6)
    return split(ob, [("body", (0, 0, 0)), ("wing_left", (-0.034, -0.01, 0.084)), ("wing_right", (0.034, -0.01, 0.084)), ("head", (0, -0.035, 0.096))])


def cat():
    """A ginger cat asleep in a ring, 0.45 m across."""
    p = Paint("ginger")
    # Stripes run across the back, all the way round the ring.
    split_ = p.node("ShaderNodeSeparateXYZ")
    p.put(split_.inputs[0], p.at)
    fur = p.noise(40, 7, 0.7)
    around = p.math("ARCTAN2", split_.outputs[1], split_.outputs[0])
    stripe = p.math("SINE", p.math("ADD", p.math("MULTIPLY", around, 15), p.math("MULTIPLY", p.noise(9), 7)))
    base = p.mix(p.ramp(stripe, (0.35, "#000000"), (0.75, "#D0D0D0")), "#E79A4B", "#B25A1E")
    white = p.node("ShaderNodeVectorMath", operation="DISTANCE")
    p.put(white.inputs[0], p.at)
    white.inputs[1].default_value = (0.02, -0.215, 0.055)
    base = p.mix(p.ramp(p.math("ADD", white.outputs["Value"], p.math("MULTIPLY", fur, 0.03)), (0.062, "#FFFFFF"), (0.078, "#000000")), base, "#FBF3E6")
    base = p.mix(0.35, base, p.ramp(fur, (0.3, "#8A6E58"), (0.65, "#FFFFFF")), "MULTIPLY")
    ginger = p.done(base, 0.95, fur, 0.004)
    balls = []
    # The back, from the shoulders round to the hips.
    for i in range(9):
        a = math.radians(-35 + i * 27)
        r, thick = 0.105, 0.075 + 0.02 * math.sin(math.pi * i / 8)
        balls.append(((r * math.cos(a), r * math.sin(a), thick * 0.92), (thick, thick, thick * 0.95), None))
    balls.append(((-0.13, -0.03, 0.075), (0.085, 0.1, 0.08), None))
    balls.append(((0, 0, 0.045), (0.09, 0.09, 0.045), None))
    # The head lies on the paws.
    balls += [((0.045, -0.135, 0.088), (0.062, 0.058, 0.052), None), ((0.03, -0.18, 0.07), (0.032, 0.03, 0.024), None), ((0.1, -0.1, 0.07), (0.05, 0.05, 0.05), None)]
    balls += [((0.03, -0.17, 0.025), (0.08, 0.03, 0.022), tilt(-12, "Z"))]
    # The tail comes round to the nose.
    for i in range(10):
        a = math.radians(195 + i * 9.5)
        balls.append(((0.2 * math.cos(a), 0.2 * math.sin(a), 0.026), (0.026, 0.026, 0.024), None))
    body = melt(balls, ginger, 2300, 0.009, 4)
    parts = [body]
    pink, dark = plain("#E58E86", 0.6, name="nose"), plain("#3A2216", 0.8, name="lid")
    for s in (-1, 1):
        ear = solid([(-0.022, 0, 0), (0.022, 0, 0), (0, 0.004, 0.044), (0, 0.016, 0.004)], [(0, 1, 2), (1, 3, 2), (3, 0, 2)], ginger)
        ear.matrix_world = Matrix.Translation((0.045 + s * 0.036, -0.122, 0.122)) @ Matrix.Rotation(s * 0.4, 4, "Y")
        inner = solid([(-0.014, -0.002, 0.003), (0.014, -0.002, 0.003), (0, 0.002, 0.034)], [(0, 1, 2)], pink)
        inner.matrix_world = ear.matrix_world.copy()
        # Shut eyes are two happy lines.
        arc = [(0.045 + s * 0.026 + 0.011 * math.cos(math.pi * k / 4), -0.187 + 0.004 * abs(k - 2), 0.092 - 0.004 * math.sin(math.pi * k / 4)) for k in range(5)]
        parts += [ear, inner, tube(arc, [0.0022] * 5, dark, 4)]
    parts.append(lathe([(0.007, 0), (0.0045, 0.004)], (0.03, -0.2085, 0.077), pink, 6, tilt(80)))
    return [bake(join(parts, "cat"), 512, reach=0.15)]


def hedgehog():
    """0.24 m long, all spikes and a wet nose."""
    skin = coat("#B08E68", ((0, -0.15, 0.03), 0.07, "#DCC19B", 0.05), name="hedgehog", scale=70)
    under = coat("#4E3B2C", name="under the spikes", scale=60)
    body = melt([((0, 0.02, 0.065), (0.075, 0.1, 0.066), None)], under, 500, 0.012, 3)
    face = melt([((0, -0.075, 0.05), (0.046, 0.045, 0.042), None), ((0, -0.112, 0.04), (0.022, 0.032, 0.02), tilt(10))], skin, 620, 0.005, 5)
    dark, shine = plain("#120D0A", 0.1, name="eye"), plain("#FFFFFF", 0.2, name="shine")
    parts = [body, face, lathe([(0.004, -0.004), (0.0095, 0.002), (0.006, 0.009), (0.0004, 0.011)], (0, -0.14, 0.043), dark, 8, tilt(90))]
    parts += eye((0.027, -0.103, 0.06), 0.0068, dark, shine) + eye((-0.027, -0.103, 0.06), 0.0068, dark, shine)
    for s in (-1, 1):
        parts.append(lathe([(0.006, -0.004), (0.014, 0), (0.012, 0.004), (0.003, 0.003)], (s * 0.036, -0.082, 0.082), skin, 7, Matrix.Rotation(s * 0.5, 3, "Z") @ tilt(75)))
        for y in (-0.045, 0.07):
            parts.append(lathe([(0.017, 0), (0.019, 0.008), (0.015, 0.03)], (s * 0.04, y, 0), skin, 8))
    tip = Paint("spikes")
    spike = tip.done(tip.ramp(tip.piece, (0, "#3B2A1E"), (0.35, "#8D6F50"), (0.7, "#CDB28C"), (1, "#F0E0C2")), 0.8)
    v, f = [], []
    count = 440
    for i in range(count):
        z = 1 - 1.25 * (i + 0.5) / count
        r = math.sqrt(max(0, 1 - z * z))
        a = i * 2.39996
        n = Vector((r * math.cos(a), r * math.sin(a), z))
        if n.y < -0.72 - 0.25 * max(z, 0):
            continue
        at = Vector((n.x * 0.073, 0.02 + n.y * 0.098, 0.065 + n.z * 0.064))
        # They lie back, away from the nose.
        way = (Vector((n.x / 0.073, n.y / 0.1, n.z / 0.066)).normalized() + Vector((0, 0.7, 0)) + Vector([random.uniform(-0.2, 0.2) for _ in range(3)])).normalized()
        side = way.orthogonal().normalized()
        other = way.cross(side)
        k = len(v)
        v += [at + (side * math.cos(q) + other * math.sin(q)) * 0.0055 for q in (0, 2.09, 4.19)] + [at + way * random.uniform(0.03, 0.042)]
        f += [(k, k + 1, k + 3), (k + 1, k + 2, k + 3), (k + 2, k, k + 3)]
    parts.append(solid(v, f, spike, smooth=True))
    return [bake(join(parts, "hedgehog"), 512, reach=0.05, shade=0.7)]


def bee():
    """0.05 m long: twice the size of a real one, or nobody would see it. Nodes: body, wing_left, wing_right."""
    p = Paint("bee")
    split_ = p.node("ShaderNodeSeparateXYZ")
    p.put(split_.inputs[0], p.at)
    fluff = p.noise(300, 4, 0.7)
    band = p.math("FRACT", p.math("ADD", p.math("MULTIPLY", split_.outputs[1], 85), p.math("MULTIPLY", fluff, 0.2)))
    stripes = p.mix(p.ramp(band, (0.44, "#000000"), (0.5, "#FFFFFF")), "#F6B21B", "#2A1A0E")
    chest = p.math("LESS_THAN", split_.outputs[1], -0.002)
    base = p.mix(chest, stripes, "#D98C1E")
    fur = p.done(p.mix(0.35, base, p.ramp(fluff, (0.3, "#6A5A48"), (0.65, "#FFFFFF")), "MULTIPLY"), 0.9)
    dark, shine = plain("#1A120C", 0.15, name="dark"), plain("#FFFFFF", 0.2, name="shine")
    film = plain("#DDEBF2", 0.15, name="film")
    body = melt([((0, 0.012, 0.018), (0.0105, 0.0155, 0.0105), tilt(-10)), ((0, -0.007, 0.0215), (0.0098, 0.0095, 0.0095), None)], fur, 700, 0.0018, 2)
    head = lathe([(0.003, -0.0065), (0.006, -0.003), (0.0068, 0.001), (0.0045, 0.0055), (0.0004, 0.007)], (0, -0.0192, 0.0205), dark, 10, tilt(90))
    parts = [body, head] + eye((0.005, -0.0212, 0.0225), 0.0026, dark, shine) + eye((-0.005, -0.0212, 0.0225), 0.0026, dark, shine)
    for s in (-1, 1):
        parts.append(tube([(s * 0.0025, -0.021, 0.0245), (s * 0.0045, -0.026, 0.0285), (s * 0.006, -0.031, 0.0275)], [0.0007, 0.0006, 0.0006], dark, 4))
        for y in (-0.01, -0.004, 0.004):
            parts.append(tube([(s * 0.006, y, 0.014), (s * 0.011, y, 0.01), (s * 0.0125, y + 0.002, 0.003)], [0.0009, 0.0008, 0.0005], dark, 4))
    whole = [mark(join(parts, "body"), 0)]
    for s in (-1, 1):
        outline = [(0, 0), (0.012, -0.0045), (0.023, -0.004), (0.028, 0.002), (0.024, 0.0085), (0.017, 0.009), (0.018, 0.0135), (0.011, 0.0155), (0.004, 0.009)]
        v = [(s * (0.004 + x), y - 0.004, 0.0305 + x * 0.35 + h) for h in (0, 0.0005) for x, y in outline]
        n = len(outline)
        f = [tuple(reversed(range(n))), tuple(range(n, 2 * n))]
        f += [(i, (i + 1) % n, n + (i + 1) % n, n + i) for i in range(n)]
        whole.append(mark(solid(v, f if s > 0 else [q[::-1] for q in f], film), 1 if s < 0 else 2))
    ob = bake(join(whole, "bee"), 256, reach=0.01, shade=0.5)
    return split(ob, [("body", (0, 0, 0)), ("wing_left", (-0.004, -0.004, 0.0305)), ("wing_right", (0.004, -0.004, 0.0305))])
