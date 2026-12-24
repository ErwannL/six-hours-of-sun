"""Small helpers to model, paint and bake with Blender's Python module. One unit is one garden metre."""
import math
import os
import random

import bpy
import numpy as np
from mathutils import Matrix, Vector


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

    def done(self, colour, rough=0.85, bump=None, depth=0.01, metal=0.0):
        self.put(self.out.inputs["Base Color"], linear(colour) if isinstance(colour, str) else colour)
        self.put(self.out.inputs["Roughness"], rough)
        self.put(self.out.inputs["Metallic"], metal)
        if bump is not None:
            n = self.node("ShaderNodeBump")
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


def wood(light="#B98A58", dark="#6F4A2A", along="Z", worn=0.3, name="wood"):
    p = Paint(name)
    scale = {"X": (0.5, 9, 9), "Y": (9, 0.5, 9), "Z": (9, 9, 0.5)}[along]
    at = p.stretch(scale)
    grain = p.noise(2.4, 9, 0.68, at, 0.6)
    base = p.ramp(grain, (0.3, dark), (0.68, light))
    base = p.mix(0.55, base, p.ramp(p.piece, (0.0, "#A08A78"), (1.0, "#FFFFFF")), "MULTIPLY")
    grey = p.ramp(p.noise(1.3, 4), (0.4, "#000000"), (0.75, "#%02X%02X%02X" % ((int(255 * worn),) * 3)))
    base = p.mix(grey, base, "#9A938A")
    return p.done(base, 0.8, grain, 0.012)


def painted(colour, chips="#8E7A62"):
    p = Paint("painted")
    grain = p.noise(2.0, 8, 0.7, p.stretch((14, 14, 0.8)))
    base = p.mix(p.ramp(grain, (0.70, "#000000"), (0.76, "#FFFFFF")), colour, chips)
    base = p.mix(0.4, base, p.ramp(p.noise(3), (0.3, "#A8A8A8"), (0.65, "#FFFFFF")), "MULTIPLY")
    return p.done(base, 0.55, grain, 0.004)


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


def tin():
    p = Paint("tin")
    rust = p.noise(2.5, 9, 0.75, p.stretch((1, 1, 1)))
    base = p.mix(p.ramp(rust, (0.56, "#000000"), (0.68, "#FFFFFF")), "#7E3B2C", "#5B3222")
    base = p.mix(0.3, base, p.ramp(p.noise(5), (0.3, "#909090"), (0.7, "#FFFFFF")), "MULTIPLY")
    return p.done(base, 0.5)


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
        (0.05, "#9C7A50"), (0.42, "#8A6540"), (0.55, "#4A3220"), (0.9, "#38261A"), (0.965, "#3C4A22"),
    )
    grit = p.noise(16, 9, 0.75)
    base = p.mix(0.6, base, p.ramp(grit, (0.3, "#6E6E6E"), (0.62, "#FFFFFF")), "MULTIPLY")
    pebble = p.cells(5.5)
    is_stone = p.ramp(pebble.outputs[0], (0.20, "#FFFFFF"), (0.25, "#000000"))
    base = p.mix(is_stone, base, "#A2978A")
    return p.done(base, 0.95, p.math("ADD", grit, is_stone), 0.05)


def plain(colour, rough=0.5, metal=0.0, name="plain"):
    return Paint(name).done(colour, rough, metal=metal)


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
    verts, faces = [], []
    for i, (p, r) in enumerate(zip(points, radii)):
        ahead = (Vector(points[min(i + 1, len(points) - 1)]) - Vector(points[max(i - 1, 0)])).normalized()
        a = ahead.orthogonal().normalized() if abs(ahead.z) < 0.99 else Vector((1, 0, 0))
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


def apply(ob):
    bpy.context.view_layer.objects.active = ob
    for m in list(ob.modifiers):
        with bpy.context.temp_override(object=ob, active_object=ob):
            bpy.ops.object.modifier_apply(modifier=m.name)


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


# ---------------------------------------------------------------- bake


def bake(ob, pixels, samples=48, shade=0.85, reach=1.2):
    """Unwraps [ob] and turns all its paints into one texture set, with soft shade in the corners."""
    scene = bpy.context.scene
    bpy.ops.object.select_all(action="DESELECT")
    ob.select_set(True)
    bpy.context.view_layer.objects.active = ob
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=0.002)
    bpy.ops.object.mode_set(mode="OBJECT")
    world = bpy.data.worlds.new("w")
    scene.world = world
    world.light_settings.distance = reach
    scene.render.bake.margin = 6
    scene.render.bake.use_pass_direct = scene.render.bake.use_pass_indirect = False
    scene.render.bake.use_pass_color = True

    def take(kind, count, plain_data):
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
    around = take("AO", samples, True)[:, :, :1]
    normal = take("NORMAL", 4, True)
    rough = take("ROUGHNESS", 1, True)[:, :, :1]
    # Metal has no diffuse colour to bake: the game's metal parts are painted in code instead.
    lit = colour * (1 - shade + shade * around)
    size = (pixels, pixels)
    maps = {
        "colour": picture(ob.name + "_colour", lit, size, False),
        "normal": picture(ob.name + "_normal", normal, size, True),
        "rough": picture(ob.name + "_rough", np.concatenate([around, rough, rough * 0], 2), size, True),
    }
    finish(ob, maps)
    return ob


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


def export(obs, path):
    bpy.ops.object.select_all(action="DESELECT")
    for ob in obs:
        ob.select_set(True)
    bpy.ops.export_scene.gltf(
        filepath=path,
        use_selection=True,
        export_format="GLB",
        export_image_format="JPEG",
        export_image_quality=88,
        export_tangents=any("Normal Map" in m.node_tree.nodes for ob in obs for m in ob.data.materials if m.node_tree),
        export_animations=False,
        export_yup=True,
    )
    tris = sum(len(p.vertices) - 2 for ob in obs for p in ob.data.polygons)
    print(f"{os.path.basename(path)}: {tris} triangles, {os.path.getsize(path) // 1024} KB", flush=True)
