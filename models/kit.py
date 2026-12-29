"""Small helpers to model, paint and bake with Blender's Python module. One unit is one garden metre."""
import json
import math
import os
import random
import struct

import bpy
import bmesh  # Only known once bpy is there.
import numpy as np
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree


def clear():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "CYCLES"
    scene.cycles.device = "CPU"
    scene.cycles.use_denoising = False


# ---------------------------------------------------------------- paint


class Paint:
    """A material made of nodes, so that every texture in the game comes out of this folder."""

    def __init__(self, name):
        self.mat = bpy.data.materials.new(name)
        self.mat.use_nodes = True
        self.nodes = self.mat.node_tree.nodes
        self.links = self.mat.node_tree.links
        self.out = next(n for n in self.nodes if n.type == "BSDF_PRINCIPLED")
        self.at = self.node("ShaderNodeTexCoord").outputs["Object"]
        self.piece = self.node("ShaderNodeNewGeometry").outputs["Random Per Island"]

    def node(self, kind, **settings):
        n = self.nodes.new(kind)
        for key, value in settings.items():
            setattr(n, key, value)
        return n

    def put(self, socket, value):
        if isinstance(value, bpy.types.NodeSocket):
            self.links.new(value, socket)
        else:
            socket.default_value = value

    def stretch(self, scale):
        n = self.node("ShaderNodeMapping")
        self.put(n.inputs["Vector"], self.at)
        n.inputs["Scale"].default_value = scale
        # Every plank and tile is cut from another place in the wood or clay.
        shift = self.node("ShaderNodeCombineXYZ")
        for axis in "XYZ":
            self.put(shift.inputs[axis], self.math("MULTIPLY", self.piece, 37.0))
        self.put(n.inputs["Location"], shift.outputs[0])
        return n.outputs[0]

    def noise(self, scale, detail=6.0, rough=0.6, at=None, distortion=0.0):
        n = self.node("ShaderNodeTexNoise")
        self.put(n.inputs["Vector"], at or self.at)
        n.inputs["Scale"].default_value = scale
        n.inputs["Detail"].default_value = detail
        n.inputs["Roughness"].default_value = rough
        n.inputs["Distortion"].default_value = distortion
        return n.outputs[0]

    def cells(self, scale, feature="F1", at=None):
        n = self.node("ShaderNodeTexVoronoi", feature=feature)
        self.put(n.inputs["Vector"], at or self.at)
        n.inputs["Scale"].default_value = scale
        return n

    def math(self, op, a, b=0.0):
        n = self.node("ShaderNodeMath", operation=op)
        self.put(n.inputs[0], a)
        self.put(n.inputs[1], b)
        return n.outputs[0]

    def ramp(self, value, *stops):
        """[stops]: (position, "#hex")."""
        n = self.node("ShaderNodeValToRGB")
        self.put(n.inputs[0], value)
        e = n.color_ramp.elements
        while len(e) < len(stops):
            e.new(0.5)
        for el, (pos, col) in zip(e, stops):
            el.position = pos
            el.color = linear(col)
        return n.outputs[0]

    def mix(self, factor, a, b, how="MIX"):
        n = self.node("ShaderNodeMix", data_type="RGBA", blend_type=how)
        self.put(n.inputs[0], factor)
        self.put(n.inputs[6], linear(a) if isinstance(a, str) else a)
        self.put(n.inputs[7], linear(b) if isinstance(b, str) else b)
        return n.outputs[2]

    def height(self):
        n = self.node("ShaderNodeSeparateXYZ")
        self.put(n.inputs[0], self.at)
        return n.outputs[2]

    def rounded(self, radius):
        """The surface as if every edge had been sanded: round corners that cost no triangles."""
        n = self.node("ShaderNodeBevel", samples=4)
        n.inputs["Radius"].default_value = radius
        return n.outputs[0]

    def edges(self, radius):
        """White where hands and weather wear a thing out: on its edges."""
        bent = self.node("ShaderNodeVectorMath", operation="DOT_PRODUCT")
        self.put(bent.inputs[0], self.rounded(radius))
        self.put(bent.inputs[1], self.node("ShaderNodeNewGeometry").outputs["True Normal"])
        return self.ramp(bent.outputs["Value"], (0.80, "#FFFFFF"), (0.97, "#000000"))

    def done(self, colour, rough=0.85, bump=None, depth=0.01, metal=0.0, edge=0.0, worn=None):
        """[edge] rounds the corners by so many metres, and [worn] is the colour that shows there."""
        if worn:
            colour = self.mix(self.math("MULTIPLY", self.edges(edge * 1.5), 0.7), colour, worn)
        self.put(self.out.inputs["Base Color"], linear(colour) if isinstance(colour, str) else colour)
        self.put(self.out.inputs["Roughness"], rough)
        self.put(self.out.inputs["Metallic"], metal)
        smooth = self.rounded(edge) if edge else None
        if bump is None and smooth:
            self.put(self.out.inputs["Normal"], smooth)
        if bump is not None:
            n = self.node("ShaderNodeBump")
            if smooth:
                self.put(n.inputs["Normal"], smooth)
            n.inputs["Distance"].default_value = depth
            self.put(n.inputs["Height"], bump)
            self.put(self.out.inputs["Normal"], n.outputs[0])
        return self.mat


def linear(hexa):
    c = [int(hexa[i : i + 2], 16) / 255 for i in (1, 3, 5)]
    return (*[x / 12.92 if x <= 0.04045 else ((x + 0.055) / 1.055) ** 2.4 for x in c], 1.0)


def plaster(light="#EBDCBD", dark="#C9AE84"):
    p = Paint("plaster")
    big = p.noise(0.9, 5)
    fine = p.noise(22, 8, 0.7)
    base = p.ramp(big, (0.3, dark), (0.62, light))
    base = p.mix(0.35, base, p.ramp(fine, (0.35, "#8F7A5C"), (0.6, "#FFFFFF")), "MULTIPLY")
    # Rain splashes the foot of a wall.
    foot = p.math("ADD", p.height(), p.math("MULTIPLY", p.noise(3), 0.7))
    base = p.mix(p.ramp(foot, (0.3, "#BBBBBB"), (0.95, "#000000")), base, "#8B7A5E")
    return p.done(base, 0.92, fine, 0.02)


def stone(tones=("#6E6A62", "#A39B8C", "#8A7C68", "#B9AF9C"), joint="#B5AA97"):
    p = Paint("stone")
    m = p.node("ShaderNodeMapping")
    p.put(m.inputs["Vector"], p.at)
    m.inputs["Scale"].default_value = (1, 1, 1.7)
    wobble = p.node("ShaderNodeVectorMath", operation="ADD")
    p.put(wobble.inputs[0], m.outputs[0])
    n = p.node("ShaderNodeTexNoise")
    p.put(n.inputs["Vector"], p.at)
    n.inputs["Scale"].default_value = 4
    small = p.node("ShaderNodeVectorMath", operation="SCALE")
    p.put(small.inputs[0], n.outputs[1])
    small.inputs[3].default_value = 0.12
    p.put(wobble.inputs[1], small.outputs[0])
    at = wobble.outputs[0]
    edge = p.cells(2.6, "DISTANCE_TO_EDGE", at).outputs[0]
    which = p.node("ShaderNodeSeparateColor")
    p.put(which.inputs[0], p.cells(2.6, "F1", at).outputs["Color"])
    tone = p.ramp(which.outputs[0], *[(i / 3, t) for i, t in enumerate(tones)])
    grain = p.noise(14, 9, 0.7)
    tone = p.mix(0.6, tone, p.ramp(grain, (0.3, "#5A5A5A"), (0.65, "#FFFFFF")), "MULTIPLY")
    wall = p.ramp(edge, (0.02, "#000000"), (0.055, "#FFFFFF"))
    relief = p.math("ADD", p.ramp(edge, (0.0, "#000000"), (0.12, "#FFFFFF")), p.math("MULTIPLY", grain, 0.35))
    return p.done(p.mix(wall, joint, tone), 0.93, relief, 0.04)


def wood(light="#C79A66", dark="#7A5432", along="Z", worn=0.3, name="wood", edge=0.008):
    """No two planks of a tree are alike: some are honey, some are red, some have gone grey."""
    p = Paint(name)
    scale = {"X": (0.5, 9, 9), "Y": (9, 0.5, 9), "Z": (9, 9, 0.5)}[along]
    at = p.stretch(scale)
    grain = p.noise(2.4, 9, 0.68, at, 0.6)
    base = p.ramp(grain, (0.3, dark), (0.68, light))
    plank = p.ramp(p.piece, (0.0, "#8F7663"), (0.25, "#E9DCCB"), (0.5, "#B98F6E"), (0.75, "#FFFFFF"), (1.0, "#A39A90"))
    base = p.mix(0.8, base, plank, "MULTIPLY")
    knot = p.cells(1.1, at=p.stretch({"X": (1.2, 5, 5), "Y": (5, 1.2, 5), "Z": (5, 5, 1.2)}[along])).outputs[0]
    base = p.mix(p.ramp(knot, (0.05, "#C0C0C0"), (0.13, "#000000")), base, "#3E2817")
    grey = p.ramp(p.noise(1.3, 4), (0.4, "#000000"), (0.75, "#%02X%02X%02X" % ((int(255 * worn),) * 3)))
    base = p.mix(grey, base, "#A8A299")
    return p.done(base, 0.8, grain, 0.012, edge=edge, worn=light)


def painted(colour, chips="#8E7A62"):
    p = Paint("painted")
    grain = p.noise(2.0, 8, 0.7, p.stretch((14, 14, 0.8)))
    base = p.mix(p.ramp(grain, (0.70, "#000000"), (0.76, "#FFFFFF")), colour, chips)
    base = p.mix(0.4, base, p.ramp(p.noise(3), (0.3, "#A8A8A8"), (0.65, "#FFFFFF")), "MULTIPLY")
    return p.done(base, 0.55, grain, 0.004, edge=0.01, worn=chips)


def clay():
    p = Paint("clay")
    base = p.ramp(p.piece, (0.0, "#8E4328"), (0.35, "#B9613A"), (0.7, "#CC7C4E"), (1.0, "#D9A276"))
    spots = p.noise(6, 8, 0.7)
    base = p.mix(p.ramp(spots, (0.55, "#000000"), (0.72, "#8C8C8C")), base, "#7C7359")
    base = p.mix(0.5, base, p.ramp(p.noise(24, 6), (0.3, "#8A8A8A"), (0.6, "#FFFFFF")), "MULTIPLY")
    return p.done(base, 0.88, spots, 0.01)


def slate():
    p = Paint("slate")
    base = p.ramp(p.piece, (0.0, "#2F353C"), (0.5, "#4A525A"), (0.85, "#5C5F60"), (1.0, "#6E655A"))
    spots = p.noise(7, 8, 0.7)
    base = p.mix(p.ramp(spots, (0.6, "#000000"), (0.75, "#A0A0A0")), base, "#8B9070")
    return p.done(base, 0.62, p.noise(12, 8), 0.012)


def bark():
    p = Paint("bark")
    grain = p.noise(3.4, 10, 0.72, p.stretch((5, 5, 1.0)), 0.8)
    base = p.ramp(grain, (0.32, "#2E231A"), (0.52, "#6B5642"), (0.72, "#94836B"))
    return p.done(base, 0.95, grain, 0.05)


def soil():
    p = Paint("soil")
    lumps = p.noise(9, 10, 0.75)
    base = p.ramp(lumps, (0.3, "#1C120B"), (0.55, "#3E2A1B"), (0.75, "#5F4630"))
    return p.done(base, 0.97, lumps, 0.06)


def earth():
    """The cut side of the plot: turf, topsoil, then clay with stones."""
    p = Paint("earth")
    level = p.math("ADD", p.height(), p.math("MULTIPLY", p.math("SUBTRACT", p.noise(2.0, 6), 0.5), 0.22))
    base = p.ramp(
        p.math("ADD", p.math("MULTIPLY", level, 1.4), 1.0),
        (0.05, "#D9AE74"), (0.42, "#C08F5A"), (0.56, "#8A6240"), (0.86, "#6B4A30"), (0.93, "#6E7A3A"),
    )
    grit = p.noise(16, 9, 0.75)
    base = p.mix(0.6, base, p.ramp(grit, (0.3, "#8E8E8E"), (0.62, "#FFFFFF")), "MULTIPLY")
    pebble = p.cells(5.5)
    is_stone = p.ramp(pebble.outputs[0], (0.20, "#FFFFFF"), (0.25, "#000000"))
    base = p.mix(is_stone, base, "#CFC2AE")
    return p.done(base, 0.95, p.math("ADD", grit, is_stone), 0.05)


def plain(colour, rough=0.5, metal=0.0, name="plain", edge=0.0):
    return Paint(name).done(colour, rough, metal=metal, edge=edge)


# ---------------------------------------------------------------- shapes


def solid(verts, faces, mat, smooth=False):
    mesh = bpy.data.meshes.new("part")
    mesh.from_pydata([tuple(v) for v in verts], [], faces)
    mesh.materials.append(mat)
    ob = bpy.data.objects.new("part", mesh)
    bpy.context.collection.objects.link(ob)
    if smooth:
        mesh.shade_smooth()
    return ob


def box(size, at, mat, bevel=0.0, turn=None):
    """A box of [size] (x, y, z) standing with its middle at [at]."""
    w, d, h = (s / 2 for s in size)
    v = [(x, y, z) for z in (-h, h) for x, y in ((-w, -d), (w, -d), (w, d), (-w, d))]
    f = [(3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]
    ob = solid(v, f, mat)
    if bevel:
        m = ob.modifiers.new("b", "BEVEL")
        m.width, m.segments = bevel, 1
        apply(ob)
    ob.matrix_world = Matrix.Translation(at) @ (turn.to_4x4() if turn else Matrix())
    return ob


def tube(points, radii, mat, sides=8):
    """A branch through [points]."""
    verts, faces, a = [], [], None
    for i, (p, r) in enumerate(zip(points, radii)):
        ahead = (Vector(points[min(i + 1, len(points) - 1)]) - Vector(points[max(i - 1, 0)])).normalized()
        # Each ring keeps the direction of the last one, or the branch would wring itself.
        a = a or (ahead.orthogonal() if abs(ahead.z) < 0.99 else Vector((1, 0, 0)))
        b = ahead.cross(a).normalized()
        a = b.cross(ahead)
        for s in range(sides):
            t = 2 * math.pi * s / sides
            verts.append(Vector(p) + (a * math.cos(t) + b * math.sin(t)) * r)
    for i in range(len(points) - 1):
        for s in range(sides):
            n = (s + 1) % sides
            faces.append((i * sides + s, i * sides + n, (i + 1) * sides + n, (i + 1) * sides + s))
    top = (len(points) - 1) * sides
    faces += [tuple(range(top, top + sides)), tuple(reversed(range(sides)))]
    return solid(verts, faces, mat, smooth=True)


def lathe(profile, at, mat, sides=16, turn=None):
    """A pot, a barrel, a lamp: [profile] is a list of (radius, height) from the bottom to the top."""
    v = [(r * math.cos(2 * math.pi * s / sides), r * math.sin(2 * math.pi * s / sides), z) for r, z in profile for s in range(sides)]
    f = [
        (i * sides + s, i * sides + (s + 1) % sides, (i + 1) * sides + (s + 1) % sides, (i + 1) * sides + s)
        for i in range(len(profile) - 1)
        for s in range(sides)
    ]
    top = (len(profile) - 1) * sides
    ob = solid(v, f + [tuple(range(top, top + sides)), tuple(reversed(range(sides)))], mat, smooth=True)
    ob.data.set_sharp_from_angle(angle=math.radians(50))
    ob.matrix_world = Matrix.Translation(at) @ (turn.to_4x4() if turn else Matrix())
    return ob


def melt(balls, mat, faces, fine=0.02, smooth=6, name="body"):
    """Animals: [balls] of (place, sizes, turn) melted into one skin of about [faces] triangles."""
    parts = []
    for at, size, turn in balls:
        bpy.ops.mesh.primitive_uv_sphere_add(segments=24, ring_count=14)
        b = bpy.context.object
        b.matrix_world = Matrix.Translation(at) @ (turn.to_4x4() if turn else Matrix()) @ Matrix.Diagonal((*size, 1))
        b.data.materials.append(mat)
        parts.append(b)
    ob = join(parts, name)
    m = ob.modifiers.new("skin", "REMESH")
    m.mode, m.voxel_size = "VOXEL", fine
    m = ob.modifiers.new("soft", "SMOOTH")
    m.factor, m.iterations = 0.5, smooth
    apply(ob)
    m = ob.modifiers.new("less", "DECIMATE")
    m.ratio = min(1, faces / (2 * len(ob.data.polygons)))
    apply(ob)
    ob.data.materials.clear()
    ob.data.materials.append(mat)
    ob.data.shade_smooth()
    return ob


def apply(ob):
    bpy.context.view_layer.objects.active = ob
    for m in list(ob.modifiers):
        with bpy.context.temp_override(object=ob, active_object=ob):
            bpy.ops.object.modifier_apply(modifier=m.name)


def twin(ob, kind):
    """Marks [ob] as one of many alike, such as a roof tile: all those of one [kind] share a place in the picture."""
    m = ob.modifiers.new("t", "TRIANGULATE")
    apply(ob)
    n = len(ob.data.polygons)
    ob.data.attributes.new("twin", "INT", "FACE").data.foreach_set("value", [1 + kind * 100 + i for i in range(n)])
    twin.count += 1
    ob.data.attributes.new("piece", "INT", "FACE").data.foreach_set("value", [twin.count] * n)
    return ob


twin.count = 0
UNSEEN = -1


def unseen(ob):
    """Something dark behind the cracks, which needs next to no room in the picture."""
    ob.data.attributes.new("twin", "INT", "FACE").data.foreach_set("value", [UNSEEN] * len(ob.data.polygons))
    return ob


def cut(ob, size, at):
    tool = box(size, at, ob.data.materials[0])
    m = ob.modifiers.new("cut", "BOOLEAN")
    m.operation, m.object, m.solver = "DIFFERENCE", tool, "EXACT"
    apply(ob)
    bpy.data.objects.remove(tool)


def join(parts, name):
    bpy.ops.object.select_all(action="DESELECT")
    for p in parts:
        p.select_set(True)
    bpy.context.view_layer.objects.active = parts[0]
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    if len(parts) > 1:
        bpy.ops.object.join()
    m = parts[0].modifiers.new("t", "TRIANGULATE")
    m.keep_custom_normals = True
    apply(parts[0])
    parts[0].name = parts[0].data.name = name
    return parts[0]


def bury(ob, others=(), ground=True):
    """Takes away every triangle that nobody can ever see. Boxes may then be piled up freely."""
    v, f = [], []
    for o in (ob, *others):
        start = len(v)
        v += [o.matrix_world @ p.co for p in o.data.vertices]
        f += [tuple(start + i for i in p.vertices) for p in o.data.polygons]
    if ground:
        # Only the ground right under it: somebody who stands two steps away sees the underside of an eave.
        start = len(v)
        x1, x2 = min(p.x for p in v) - 0.25, max(p.x for p in v) + 0.25
        y1, y2 = min(p.y for p in v) - 0.25, max(p.y for p in v) + 0.25
        v += [Vector((x, y, -0.06)) for x, y in ((x1, y1), (x2, y1), (x2, y2), (x1, y2))]
        f.append(tuple(range(start, start + 4)))
    tree = BVHTree.FromPolygons(v, f)
    rays = []
    for i in range(40):
        z = 1 - 2 * (i + 0.5) / 40
        r = math.sqrt(1 - z * z)
        rays.append(Vector((r * math.cos(i * 2.4), r * math.sin(i * 2.4), z)))
    gone = []
    for p in ob.data.polygons:
        if ground and p.normal.z < -0.9 and p.center.z < 0.003:
            gone.append(p.index)
            continue
        a, b, c = (ob.data.vertices[i].co for i in p.vertices)
        # Tried every few centimetres: a long wall may show only between two shutters.
        n = min(max(3, math.ceil(max((a - b).length, (b - c).length, (c - a).length) / 0.09)), 24)
        spots = []
        for i in range(n):
            for j in range(n - i):
                u, w = (i + 0.33) / n, (j + 0.33) / n
                spots.append(a + (b - a) * u + (c - a) * w)
        spots += [q.lerp((a + b + c) / 3, 0.04) for q in (a, b, c)]
        for _ in range(int(p.area * 600) if p.area > 0.1 else 0):
            u, w = sorted((random.random(), random.random()))
            spots.append(a * u + b * (w - u) + c * (1 - w))
        out = [(p.normal * 0.35 + r).normalized() for r in rays if r.dot(p.normal) > 0.02] + [p.normal]
        # And straight along the face, out of the slit between two boards.
        for r in (Vector(q) for q in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1), (0, -1, 1), (0, 1, 1), (1, 0, 1), (-1, 0, 1))):
            along = r - p.normal * r.dot(p.normal)
            if along.length > 0.5:
                out += [(along.normalized() + p.normal * w).normalized() for w in (0.03, 0.12, 0.3)]
        if all(tree.ray_cast(q + p.normal * 0.0015, r)[0] for q in spots for r in out):
            gone.append(p.index)
    bm = bmesh.new()
    bm.from_mesh(ob.data)
    bm.faces.ensure_lookup_table()
    bmesh.ops.delete(bm, geom=[bm.faces[i] for i in gone], context="FACES")
    bm.to_mesh(ob.data)
    bm.free()
    return ob


# ---------------------------------------------------------------- bake


def originals(ob):
    """For every face the one it copies, corner by corner: {face: [(its loop, the loop it copies)]}.

    A house is the same to the north and to the south, to the left and to the right. Its picture holds one
    window, and that one can then be four times as sharp."""
    mesh = ob.data
    kinds, pieces = (mesh.attributes.get(k) for k in ("twin", "piece"))
    kinds = [d.value for d in kinds.data] if kinds else [0] * len(mesh.polygons)
    pieces = [d.value for d in pieces.data] if pieces else [0] * len(mesh.polygons)
    copies, first = {}, {}
    whole = {}
    for f, k in enumerate(kinds):
        if k > 0:
            whole[pieces[f]] = whole.get(pieces[f], 0) + 1
    # The tile that shows most of itself is the one to paint.
    for f in sorted((f for f, k in enumerate(kinds) if k > 0), key=lambda f: (-whole[pieces[f]], pieces[f], f)):
        if kinds[f] in first:
            copies[f] = list(zip(mesh.polygons[f].loop_indices, mesh.polygons[first[kinds[f]]].loop_indices))
        else:
            first[kinds[f]] = f

    def spot(v):
        return tuple(round(c * 500) for c in v)

    # Which loose part each corner belongs to: a copy takes all of its paint from one part.
    root = list(range(len(mesh.vertices)))

    def top(i):
        while root[i] != i:
            root[i] = root[root[i]]
            i = root[i]
        return i

    for p in mesh.polygons:
        for v in p.vertices[1:]:
            root[top(v)] = top(p.vertices[0])

    def way(n, sx=1, sy=1):
        return tuple(round(c * 20) for c in (n.x * sx, n.y * sy, n.z))

    painted = {}
    for p in sorted((p for p in mesh.polygons if not kinds[p.index]), key=lambda p: (p.center.y > 0, p.center.x > 0)):
        corners = [mesh.vertices[v].co for v in p.vertices]
        # The other half of a part that lies across the middle stays as it is.
        for sx, sy in ((1, -1), (-1, 1), (-1, -1)):
            there = [painted.get((way(p.normal, sx, sy), spot((c.x * sx, c.y * sy, c.z))), {}) for c in corners]
            part = next((k for k in there[0] if k != top(p.vertices[0]) and all(k in t for t in there)), None)
            if part is not None:
                copies[p.index] = [(i, t[part]) for i, t in zip(p.loop_indices, there)]
                break
        else:
            for i, c in zip(p.loop_indices, corners):
                painted.setdefault((way(p.normal), spot(c)), {})[top(p.vertices[0])] = i
    return copies


def unwrap(ob, pixels, share, room):
    """Gives every face its place in the picture. [room]: how large a piece may be, by its middle and its normal."""
    mesh = ob.data
    copies = originals(ob) if share else {}
    bpy.ops.object.select_all(action="DESELECT")
    ob.select_set(True)
    bpy.context.view_layer.objects.active = ob
    bpy.context.scene.tool_settings.use_uv_select_sync = True
    bpy.context.scene.tool_settings.mesh_select_mode = (False, False, True)
    mesh.polygons.foreach_set("select", [p.index not in copies for p in mesh.polygons])
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=2.5 / pixels)
    bpy.ops.object.mode_set(mode="OBJECT")
    if room:
        uv = mesh.uv_layers.active.data
        kinds = mesh.attributes.get("twin")
        root = list(range(len(mesh.polygons)))

        def top(i):
            while root[i] != i:
                root[i] = root[root[i]]
                i = root[i]
            return i

        seen = {}
        mine = [p for p in mesh.polygons if p.index not in copies]
        for p in mine:
            for i in p.loop_indices:
                key = (mesh.loops[i].vertex_index, round(uv[i].uv.x, 5), round(uv[i].uv.y, 5))
                root[top(p.index)] = top(seen.setdefault(key, p.index))
        islands = {}
        for p in mine:
            islands.setdefault(top(p.index), []).append(p)
        pieces = []
        for island in islands.values():
            area = sum(p.area for p in island) or 1
            middle = sum((p.center * p.area for p in island), Vector()) / area
            normal = sum((p.normal * p.area for p in island), Vector()) / area
            size = 0.03 if kinds and kinds.data[island[0].index].value == UNSEEN else room(middle, normal)
            loops = [i for p in island for i in p.loop_indices]
            at = np.array([uv[i].uv for i in loops])
            # Straight in its box, long side up.
            edges = np.concatenate([at[k::3] - at[(k + 1) % 3 :: 3] for k in range(3)])
            turns = [at @ np.array([[y, x], [-x, y]]) / math.hypot(x, y) for x, y in edges[np.argsort(-(edges**2).sum(1))][:24] if x or y]
            at = min(turns or [at], key=lambda t: np.prod(np.ptp(t, 0)))
            at = at if np.ptp(at[:, 1]) >= np.ptp(at[:, 0]) else at @ np.array([[0, 1], [-1, 0]])
            # As many dots to the metre in every piece, times what it is worth.
            ink = sum(abs((uv[b].uv - uv[a].uv).cross(uv[c].uv - uv[a].uv)) / 2 for a, b, c in (p.loop_indices for p in island))
            at = (at - at.min(0)) * math.sqrt(area / max(ink, 1e-12))
            # A ledge as long as the house would set the scale for all the rest.
            at = at * min(size, 3.6 / max(at[:, 1].max(), 1e-6))
            pieces.append((loops, at))
        shelve(uv, pieces, 3.0 / pixels)
    # The copies wait outside the picture while it is painted. There the picture would repeat anyway.
    uv = mesh.uv_layers.active.data
    for pairs in copies.values():
        for i, j in pairs:
            uv[i].uv = uv[j].uv + Vector((1, 0))
    return [i for pairs in copies.values() for i, _ in pairs]


def shelve(uv, pieces, gap):
    """Packs the pieces, the tallest first, each where the pile is lowest, as large as they will go."""
    pieces.sort(key=lambda p: -p[1][:, 1].max())
    sizes = [p[1].max(0) for p in pieces]

    def places(scale):
        # The outline of the pile: (left, right, height).
        pile, found = [(gap, 1.0, gap)], []
        for w, h in sizes:
            w, h = w * scale + gap, h * scale + gap
            best = None
            for k, (x, _, _) in enumerate(pile):
                if x + w > 1:
                    break
                y, j = 0, k
                while j < len(pile) and pile[j][0] < x + w - 1e-9:
                    y, j = max(y, pile[j][2]), j + 1
                if y + h <= 1 and (best is None or y < best[1] - 1e-9):
                    best = (x, y)
            if best is None:
                return None
            x, y = best
            found.append(best)
            rest = []
            for l, r, top in pile:
                if l < x:
                    rest.append((l, min(r, x), top))
                if r > x + w:
                    rest.append((max(l, x + w), r, top))
            pile = sorted([q for q in rest if q[1] - q[0] > 1e-9] + [(x, x + w, y + h)])
        return found

    low, high = 0.0, 1.0
    for _ in range(13):
        mid = (low + high) / 2
        low, high = (mid, high) if places(mid) else (low, mid)
    for (loops, at), place in zip(pieces, places(low)):
        for i, p in zip(loops, at * low + place):
            uv[i].uv = p


def bake(ob, pixels, samples=32, shade=0.85, reach=1.2, share=False, room=None, normal_pixels=None):
    """Unwraps [ob] and turns all its paints into one texture set, with soft shade in the corners."""
    normal_pixels = normal_pixels or pixels
    if os.environ.get("DRAFT"):
        pixels, normal_pixels = pixels // 4, normal_pixels // 4
    scene = bpy.context.scene
    away = unwrap(ob, pixels, share, room)
    world = bpy.data.worlds.new("w")
    scene.world = world
    world.light_settings.distance = reach
    scene.render.bake.margin = 3
    scene.render.bake.use_pass_direct = scene.render.bake.use_pass_indirect = False
    scene.render.bake.use_pass_color = True

    def take(kind, count, plain_data, pixels=pixels):
        image = bpy.data.images.new(kind, pixels, pixels, is_data=plain_data)
        for mat in ob.data.materials:
            n = mat.node_tree.nodes.new("ShaderNodeTexImage")
            n.image = image
            mat.node_tree.nodes.active = n
        scene.cycles.samples = count
        bpy.ops.object.bake(type=kind)
        px = np.empty(pixels * pixels * 4, np.float32)
        image.pixels.foreach_get(px)
        return px.reshape(pixels, pixels, 4)[:, :, :3]

    colour = take("DIFFUSE", 4, False)
    around = take("AO", samples, True, pixels // 2)[:, :, :1].repeat(2, 0).repeat(2, 1)
    normal = take("NORMAL", 6, True, normal_pixels)
    rough = take("ROUGHNESS", 1, True)[:, :, :1]
    # Metal has no diffuse colour to bake: the game's metal parts are painted in code instead.
    lit = colour * (1 - shade + shade * around)
    size = (pixels, pixels)
    maps = {
        "colour": picture(ob.name + "_colour", lit, size, False),
        "normal": picture(ob.name + "_normal", normal, (normal_pixels,) * 2, True),
        "rough": picture(ob.name + "_rough", np.concatenate([around, rough, rough * 0], 2)[::2, ::2], (pixels // 2,) * 2, True),
    }
    uv = ob.data.uv_layers.active.data
    for i in away:
        uv[i].uv.x -= 1
    finish(ob, maps)
    return ob


def lay(ob, name, pictures, unit):
    """Covers [ob] with a picture that repeats every [unit] metres, straight up and round the corners."""
    layer = ob.data.uv_layers.active or ob.data.uv_layers.new(name="UVMap")
    for p in ob.data.polygons:
        n = p.normal
        for i in p.loop_indices:
            c = ob.data.vertices[ob.data.loops[i].vertex_index].co
            if abs(n.z) > 0.7:
                at = (c.x, c.y)
            elif abs(n.y) > abs(n.x):
                at = (c.x * (1 if n.y < 0 else -1), c.z)
            else:
                at = (c.y * (1 if n.x > 0 else -1), c.z)
            layer.data[i].uv = (at[0] / unit, at[1] / unit)
    return finish(ob, pictures)


def plank(ob, lane, lanes, wide, unit):
    """Lays a board of the picture on a board of the wall: [lane] is which one."""
    layer = ob.data.uv_layers.new(name="UVMap")
    v = ob.data.vertices
    middle = sum((p.co for p in v), Vector()) / len(v)
    for p in ob.data.polygons:
        for i in p.loop_indices:
            c = v[ob.data.loops[i].vertex_index].co
            across = c.x - middle.x if abs(p.normal.y) > 0.5 else c.y - middle.y
            along = c.z + (0 if abs(p.normal.z) < 0.7 else c.y - middle.y)
            layer.data[i].uv = ((lane % lanes + 0.5 + 0.98 * min(max(across / wide, -0.5), 0.5)) / lanes, along / unit + lane * 0.37)
    return ob


def part_off(ob, wanted, name):
    """Takes the faces that [wanted] picks out of [ob], and makes them an object of their own."""
    twin_ = ob.copy()
    twin_.data = ob.data.copy()
    twin_.name = twin_.data.name = name
    bpy.context.collection.objects.link(twin_)
    for o, keep in ((ob, False), (twin_, True)):
        bm = bmesh.new()
        bm.from_mesh(o.data)
        bmesh.ops.delete(bm, geom=[f for f in bm.faces if wanted(f, o.data.materials) != keep], context="FACES")
        bm.to_mesh(o.data)
        bm.free()
    return twin_


def picture(name, px, size, data):
    image = bpy.data.images.new(name, *size, is_data=data)
    full = np.ones((size[1], size[0], 4), np.float32)
    full[:, :, :3] = np.clip(px, 0, 1)
    image.pixels.foreach_set(full.ravel())
    image.update()
    image.pack()
    return image


def finish(ob, maps, double=False):
    """Gives [ob] one plain material that glTF can carry."""
    mat = bpy.data.materials.new(ob.name)
    mat.use_nodes = True
    mat.use_backface_culling = not double
    nodes, links = mat.node_tree.nodes, mat.node_tree.links
    out = next(n for n in nodes if n.type == "BSDF_PRINCIPLED")

    def tex(image):
        n = nodes.new("ShaderNodeTexImage")
        n.image = image
        return n.outputs[0]

    links.new(tex(maps["colour"]), out.inputs["Base Color"])
    if "rough" in maps:
        split = nodes.new("ShaderNodeSeparateColor")
        links.new(tex(maps["rough"]), split.inputs[0])
        links.new(split.outputs[1], out.inputs["Roughness"])
    else:
        out.inputs["Roughness"].default_value = maps.get("roughness", 0.75)
    if "normal" in maps:
        n = nodes.new("ShaderNodeNormalMap")
        links.new(tex(maps["normal"]), n.inputs["Color"])
        links.new(n.outputs[0], out.inputs["Normal"])
    index = [0] * len(ob.data.polygons)
    ob.data.materials.clear()
    ob.data.materials.append(mat)
    ob.data.polygons.foreach_set("material_index", index)
    return ob


def export(obs, path, coarse=False):
    """[coarse]: for what nobody comes close to. Its numbers are rounded, so that it packs into two thirds of the room."""
    bpy.ops.object.select_all(action="DESELECT")
    for ob in obs:
        ob.select_set(True)
    bpy.ops.export_scene.gltf(
        filepath=path,
        use_selection=True,
        export_format="GLB",
        export_image_format="JPEG",
        export_image_quality=88,
        export_tangents=any("Normal Map" in m.node_tree.nodes for ob in obs if ob.data for m in ob.data.materials if m.node_tree),
        export_animations=False,
        export_yup=True,
    )
    squeeze(path, coarse)
    tris = sum(len(p.vertices) - 2 for ob in obs if ob.data for p in ob.data.polygons)
    print(f"{os.path.basename(path)}: {tris} triangles, {os.path.getsize(path) // 1024} KB", flush=True)


WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}
KIND = {5121: np.uint8, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}


def squeeze(path, coarse=False):
    """Writes the file again with every corner once: the two sides of a leaf share theirs."""
    raw = open(path, "rb").read()
    length = struct.unpack_from("<I", raw, 12)[0]
    tree, data = json.loads(raw[20 : 20 + length]), raw[28 + length :]
    old, views, heap = tree["accessors"], tree["bufferViews"], bytearray()
    new_views, accessors = [], []

    def keep(chunk, **more):
        while len(heap) % 4:
            heap.append(0)
        new_views.append({"buffer": 0, "byteOffset": len(heap), "byteLength": len(chunk), **more})
        heap.extend(chunk)
        return len(new_views) - 1

    def read(i):
        a = old[i]
        at = views[a["bufferView"]].get("byteOffset", 0) + a.get("byteOffset", 0)
        n = WIDTH[a["type"]]
        return np.frombuffer(data, KIND[a["componentType"]], a["count"] * n, at).reshape(-1, n)

    for mesh in tree.get("meshes", []):
        for part in mesh["primitives"]:
            names = list(part["attributes"])
            columns = [read(part["attributes"][k]) for k in names]
            index = read(part["indices"]).ravel()
            if coarse:
                steps = {"POSITION": 512, "NORMAL": 32, "TEXCOORD_0": 1024}
                columns = [np.round(c * steps[k]) / np.float32(steps[k]) for k, c in zip(names, columns)]
            rows = np.concatenate([np.round(c.astype(np.float32), 5 if k == "POSITION" else 3) for k, c in zip(names, columns)], 1) + 0.0
            _, first, same = np.unique(rows, axis=0, return_index=True, return_inverse=True)
            index = same.ravel()[index]
            # In the order in which they are drawn, so that the headset finds them in its cache.
            used, seen = np.unique(index, return_index=True)
            order = used[np.argsort(seen)]
            place = np.zeros(len(first), np.int64)
            place[order] = np.arange(len(order))
            index = place[index]
            for k, c in zip(names, columns):
                a = {q: w for q, w in old[part["attributes"][k]].items() if q not in ("byteOffset", "min", "max")}
                c = c[first[order]]
                a.update(bufferView=keep(c.tobytes(), target=34962), count=len(c))
                if k == "POSITION":
                    a.update(min=c.min(0).tolist(), max=c.max(0).tolist())
                part["attributes"][k] = len(accessors)
                accessors.append(a)
            small = len(order) < 65535
            view = keep(index.astype(np.uint16 if small else np.uint32).tobytes(), target=34963)
            part["indices"] = len(accessors)
            accessors.append({"bufferView": view, "componentType": 5123 if small else 5125, "count": len(index), "type": "SCALAR"})
    for image in tree.get("images", []):
        view = views[image["bufferView"]]
        image["bufferView"] = keep(data[view.get("byteOffset", 0) :][: view["byteLength"]])
    while len(heap) % 4:
        heap.append(0)
    tree.update(accessors=accessors, bufferViews=new_views, buffers=[{"byteLength": len(heap)}])
    text = json.dumps(tree, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(path, "wb") as out:
        out.write(struct.pack("<4sIIII", b"glTF", 2, 28 + len(text) + len(heap), len(text), 0x4E4F534A) + text)
        out.write(struct.pack("<II", len(heap), 0x004E4942) + bytes(heap))
