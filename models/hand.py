"""The hand that shows how the garden is played. True size, in metres of the room: it is not part of any garden.

It comes from the lower left, where neither the house nor the shed of the first garden hides it, and points to the origin, where it takes things between thumb and
finger. The player is at -y. The game shows it as painted, without any light: the `u` of each corner says how light it
is, so that it needs no picture, only a row of colours from dark to light."""
import math

import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

from kit import *

# Each finger as (x, y, z, radius), from the knuckle to the tip.
REST = [
    [(0.052, 0.000, 0.000, 0.0115), (0.060, 0.000, 0.034, 0.0105), (0.056, 0.004, 0.062, 0.0092), (0.049, 0.009, 0.076, 0.0080)],
    [(0.072, 0.002, -0.006, 0.0112), (0.085, 0.003, 0.025, 0.0100), (0.085, 0.008, 0.050, 0.0088), (0.080, 0.014, 0.063, 0.0077)],
    [(0.089, 0.004, -0.020, 0.0102), (0.107, 0.006, 0.003, 0.0088), (0.111, 0.011, 0.023, 0.0078), (0.108, 0.016, 0.034, 0.0068)],
]
OPEN = [
    [(0.033, -0.002, -0.006, 0.0118), (0.024, -0.006, 0.028, 0.0104), (0.012, -0.004, 0.051, 0.0091), (0.001, 0.000, 0.063, 0.0079)],
    [(0.042, -0.006, -0.066, 0.0165), (0.017, -0.012, -0.044, 0.0128), (-0.006, -0.012, -0.029, 0.0108), (-0.022, -0.010, -0.017, 0.0088)],
]
PINCH = [
    [(0.033, -0.002, -0.006, 0.0118), (0.027, -0.010, 0.027, 0.0104), (0.008, -0.013, 0.027, 0.0092), (-0.001, -0.009, 0.0075, 0.0078)],
    [(0.042, -0.006, -0.066, 0.0165), (0.015, -0.015, -0.046, 0.0128), (0.002, -0.013, -0.026, 0.0106), (-0.001, -0.009, -0.0075, 0.0086)],
]
PALM = [(0.066, 0.000, -0.044, 0.0185), (0.050, -0.001, -0.026, 0.0165), (0.078, 0.003, -0.034, 0.0165), (0.062, 0.000, -0.068, 0.0190), (0.078, 0.001, -0.066, 0.0160)]
WRIST = [(0.070, 0.000, -0.070, 0.0215), (0.079, -0.002, -0.096, 0.0180), (0.0835, -0.0038, -0.108, 0.0180)]
# The rolled edge of a glove: the middle of the ring, how wide and how thick.
CUFF = ((0.087, -0.005, -0.118), 0.0165, 0.0085)


def balls(line, close=0.18, plump=1.0):
    """The balls that make a smooth limb along [line]: a curve through its points."""
    p = np.array(line)
    p = np.vstack([2 * p[0] - p[1], p, 2 * p[-1] - p[-2]])
    made = []
    for a, b, c, d in zip(p, p[1:], p[2:], p[3:]):
        n = max(2, math.ceil(np.linalg.norm(c[:3] - b[:3]) / (close * b[3])))
        for t in np.arange(n) / n:
            made.append(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t**2 + (3 * b - a - 3 * c + d) * t**3))
    return [b * (1, 1, 1, plump) for b in made + [p[-2]]]


def ring(at, wide, thick, around=40):
    way = (Vector(WRIST[-1][:3]) - Vector(WRIST[0][:3])).normalized()
    a = way.orthogonal().normalized()
    b = way.cross(a)
    turns = (2 * math.pi * i / around for i in range(around))
    return [(*(Vector(at) + (a * math.cos(t) + b * math.sin(t)) * wide), thick) for t in turns]


def skin(fingers, name, faces):
    mat = bpy.data.materials.new(name)
    spots = [b for line in (*fingers, *REST) for b in balls(line, plump=1.13)] + balls(WRIST) + ring(*CUFF)
    # The palm is what lies between its corners.
    spots += [b for i, a in enumerate(PALM) for c in PALM[i + 1 :] for b in balls([a, c], 0.3)]
    spots += [b for k in (REST[0][0], REST[1][0], REST[2][0], fingers[0][0]) for c in PALM[:3] for b in balls([k, c], 0.3)]
    v, f = [], []
    # The numbers above are a right hand.
    for x, y, z, r in ((-x, y, z, r) for x, y, z, r in spots):
        start, rings, around = len(v), 8, 14
        for i in range(rings + 1):
            for j in range(around):
                a, b = math.pi * i / rings, 2 * math.pi * j / around
                v.append((x + r * math.sin(a) * math.cos(b), y + r * math.sin(a) * math.sin(b), z + r * math.cos(a)))
        f += [(start + i * around + j, start + (i + 1) * around + j, start + (i + 1) * around + (j + 1) % around, start + i * around + (j + 1) % around) for i in range(rings) for j in range(around)]
    ob = solid(v, f, mat)
    ob.name = ob.data.name = name
    m = ob.modifiers.new("skin", "REMESH")
    m.mode, m.voxel_size = "VOXEL", 0.0011
    m = ob.modifiers.new("soft", "SMOOTH")
    m.factor, m.iterations = 0.5, 7
    apply(ob)
    m = ob.modifiers.new("less", "DECIMATE")
    m.ratio = faces / (2 * len(ob.data.polygons))
    apply(ob)
    m = ob.modifiers.new("t", "TRIANGULATE")
    apply(ob)
    ob.data.shade_smooth()
    return ob


def paint(ob):
    """Light from the upper left, soft shade between the fingers, and a bright rim, as on frosted glass with a lamp in it."""
    mesh = ob.data
    tree = BVHTree.FromPolygons([v.co for v in mesh.vertices], [p.vertices for p in mesh.polygons])
    sky = [Vector((math.sqrt(1 - z * z) * math.cos(i * 2.4), math.sqrt(1 - z * z) * math.sin(i * 2.4), z)) for i in range(60) for z in [1 - 2 * (i + 0.5) / 60]]
    lamp, eye = Vector((-0.45, -0.62, 0.65)).normalized(), Vector((-0.1, -1, 0.12)).normalized()
    tone = []
    for v in mesh.vertices:
        n = v.normal
        rays = [r for r in sky if r.dot(n) > 0.05]
        free = sum(1 if tree.ray_cast(v.co + n * 0.0008, r, 0.03)[0] is None else 0 for r in rays) / len(rays)
        rim = (1 - max(n.dot(eye), 0)) ** 2.5
        light = 0.04 + 0.82 * (0.5 + 0.5 * n.dot(lamp)) ** 1.8 * (0.25 + 0.75 * free)
        tone.append(min(light + 0.55 * rim * free, 1))
    # What stands beside each corner evens it out: a corner is all the picture there is.
    for _ in range(2):
        total, count = np.array(tone), np.ones(len(tone))
        for a, b in (e.vertices for e in mesh.edges):
            total[a] += tone[b]
            total[b] += tone[a]
            count[a] += 1
            count[b] += 1
        tone = list(total / count)
    layer = mesh.uv_layers.new(name="UVMap")
    for loop in mesh.loops:
        # A little away from the ends of the row, where it would begin again.
        layer.data[loop.index].uv = (0.03 + 0.94 * tone[loop.vertex_index], 0.5)
    return ob


def hand():
    """Node `open` before it takes something, and `pinch` while it holds it."""
    return [paint(skin(OPEN, "open", 3600)), paint(skin(PINCH, "pinch", 3600))]
