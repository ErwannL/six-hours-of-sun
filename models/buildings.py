"""The houses, each in the shape of its own town, the shed, the fence, the bed, and the tray they all stand on.

The rules count a house as a block of 6 x 2.5 x 4.5 m, a shed as 2 x 1.5 x 2.4 and a fence as a wall 1.8 high.
The models fill those blocks, because the shadow that the player sees must be the one the rules know."""
import math
import os
import random

import bpy
import bmesh  # Only known once bpy is there.
from mathutils import Matrix, Vector

from kit import *
from plants import Plant, climb, flat, foliage_picture, posy
from surfaces import FOOT, LANES, surface

HOUSE = (6.0, 2.5, 4.5)
WALL = HOUSE[1] / 2


# ---------------------------------------------------------------- paints of these buildings


def courses(long, high, tones, joint, name, band=None, edge=0.006):
    """Bricks or dressed stone, running round the corners. [band]: a colour for a course now and then."""
    p = Paint(name)
    split = p.node("ShaderNodeSeparateXYZ")
    p.put(split.inputs[0], p.at)
    at = p.node("ShaderNodeCombineXYZ")
    p.put(at.inputs[0], p.math("ADD", split.outputs[0], split.outputs[1]))
    p.put(at.inputs[1], split.outputs[2])
    b = p.node("ShaderNodeTexBrick")
    p.put(b.inputs["Vector"], at.outputs[0])
    for key, value in {"Scale": 1, "Mortar Size": high * 0.06, "Mortar Smooth": 0.3, "Brick Width": long, "Row Height": high}.items():
        b.inputs[key].default_value = value
    b.inputs["Color1"].default_value, b.inputs["Color2"].default_value = (0, 0, 0, 1), (1, 1, 1, 1)
    b.inputs["Mortar"].default_value = (0.5, 0.5, 0.5, 1)
    tone = p.ramp(b.outputs["Color"], *[(i / (len(tones) - 1), t) for i, t in enumerate(tones)])
    if band:
        stripe = p.math("FRACT", p.math("DIVIDE", split.outputs[2], high * 9))
        tone = p.mix(p.math("LESS_THAN", stripe, 1 / 9), tone, band)
    grain = p.noise(13, 9, 0.7)
    tone = p.mix(0.55, tone, p.ramp(grain, (0.3, "#6A6A6A"), (0.65, "#FFFFFF")), "MULTIPLY")
    tone = p.mix(0.35, tone, p.ramp(p.noise(0.8, 6), (0.35, "#8C8374"), (0.65, "#FFFFFF")), "MULTIPLY")
    foot = p.math("ADD", split.outputs[2], p.math("MULTIPLY", p.noise(3), 0.6))
    tone = p.mix(p.ramp(foot, (0.3, "#909090"), (0.8, "#000000")), tone, "#5F5B48")
    relief = p.math("ADD", p.math("SUBTRACT", 1.0, b.outputs["Fac"]), p.math("MULTIPLY", grain, 0.4))
    return p.done(p.mix(b.outputs["Fac"], tone, joint), 0.92, relief, 0.02, edge=edge)


def dressed(tone):
    p = Paint("dressed stone")
    grain = p.noise(9, 9, 0.7)
    base = p.mix(0.7, tone, p.ramp(grain, (0.3, "#D6CFC2"), (0.6, "#FFFFFF")), "MULTIPLY")
    base = p.mix(0.5, base, p.ramp(p.piece, (0, "#DAD5CB"), (1, "#FFFFFF")), "MULTIPLY")
    return p.done(base, 0.9, grain, 0.012, edge=0.012, worn="#EFE6D2")


def ribs(colour, count, dark, depth, name, axis=2, rough=0.6):
    """Louvres, boards or corrugated iron: [count] ridges to the metre."""
    p = Paint(name)
    split = p.node("ShaderNodeSeparateXYZ")
    p.put(split.inputs[0], p.at)
    wave = p.math("FRACT", p.math("MULTIPLY", split.outputs[axis], count))
    base = p.mix(p.ramp(wave, (0.0, "#FFFFFF"), (0.28, "#000000")), colour, dark)
    base = p.mix(0.45, base, p.ramp(p.noise(3.5, 8), (0.3, "#A0A0A0"), (0.65, "#FFFFFF")), "MULTIPLY")
    return p.done(base, rough, wave, depth)


def lace(colour="#F6F4EC", hole="#3A3F3C"):
    """Cast iron lace. The holes are painted: real ones would sparkle at the size of a toy."""
    p = Paint("lace")
    split = p.node("ShaderNodeSeparateXYZ")
    p.put(split.inputs[0], p.at)

    def wave(axis, count, shift=0.0):
        return p.math("SINE", p.math("ADD", p.math("MULTIPLY", split.outputs[axis], count * 2 * math.pi), shift))

    curl = p.math("ABSOLUTE", p.math("ADD", wave(0, 5), p.math("MULTIPLY", wave(2, 6), 0.9)))
    ring = p.math("ABSOLUTE", p.math("MULTIPLY", wave(0, 10, 1.6), wave(2, 12, 0.6)))
    bars = p.math("MINIMUM", curl, p.math("ADD", ring, 0.1))
    return p.done(p.mix(p.ramp(bars, (0.26, "#000000"), (0.38, "#FFFFFF")), colour, hole), 0.6)


# ---------------------------------------------------------------- parts of houses


class House:
    """Collects the parts of a house. What stands on a long wall is built twice, for north and for south:
    the table turns, and nobody should see a blind back."""

    def __init__(self, body, trim, sill, cloth):
        self.body, self.trim, self.sill, self.cloth = body, trim, sill, cloth
        self.parts, self.panes = [], []
        self.glass = plain("#20303A", 0.08, name="pane")
        self.metal = plain("#26282A", 0.4, name="iron", edge=0.004)
        self.lit = plain("#FFE2A0", 0.3, name="lamp glass")

    def add(self, *obs):
        self.parts += obs

    def block(self, side, x, out, z, size, mat, turn=None):
        """A box whose middle is [out] metres in front of the long wall on [side]."""
        self.add(box(size, (x, side * (WALL + out), z), mat, turn=turn))

    def window(self, side, x, z, w, h, bars=(1, 1), back=0.0, shut=None, frame=None, blossom=False):
        """[back] is how far the wall stands behind the line of the plot."""
        cut(self.body, (w, 0.34, h), (x, side * (WALL - back), z))
        deep = -back - 0.11
        for s in (-1, 1):
            self.block(side, x + s * (w / 2 - 0.035), deep, z, (0.07, 0.06, h), self.trim)
            self.block(side, x, deep, z + s * (h / 2 - 0.035), (w - 0.14, 0.055, 0.07), self.trim)
        for i in range(bars[0]):
            self.block(side, x + ((i + 1) / (bars[0] + 1) - 0.5) * (w - 0.07), deep - 0.005, z, (0.032, 0.035, h - 0.14), self.trim)
        for i in range(bars[1]):
            thick = 0.05 if i == bars[1] // 2 else 0.032
            self.block(side, x, deep, z + ((i + 1) / (bars[1] + 1) - 0.5) * (h - 0.07), (w - 0.14, 0.04, thick), self.trim)
        self.block(side, x, -back + 0.02, z - h / 2 - 0.027, (w + 0.2, 0.2, 0.07), self.sill)
        self.panes.append(box((w, 0.02, h), (x, side * (WALL + deep - 0.05), z), self.glass))
        # Curtains hang just in front of the dark glass, drawn to the sides.
        for s in (-1, 1):
            n, wide = 5, w * 0.24
            v = []
            for i in range(n + 1):
                a = x + s * (w / 2 - 0.05 - wide * i / n)
                y = side * (WALL + deep - 0.034 + 0.008 * (i % 2))
                v += [(a, y, z - h / 2 + 0.03), (a, y, z + h / 2 - 0.03)]
            f = [(2 * i, 2 * i + 2, 2 * i + 3, 2 * i + 1) for i in range(n)]
            self.add(solid(v, f if s * side > 0 else [q[::-1] for q in f], self.cloth))
        if frame:
            for s in (-1, 1):
                self.block(side, x + s * (w / 2 + 0.076), -back + 0.012, z, (0.14, 0.05, h + 0.02), frame)
            self.block(side, x, -back + 0.02, z + h / 2 + 0.072, (w + 0.34, 0.08, 0.15), frame)
        if shut:
            leafs, slats = shut
            for s in (-1, 1):
                wide = w / 2 - 0.01
                cx = x + s * (w / 2 + wide / 2 + 0.02)
                self.block(side, cx, -back + 0.028, z, (wide - 0.04, 0.03, h - 0.04), slats)
                for dx in (-1, 1):
                    self.block(side, cx + dx * (wide / 2 - 0.03), -back + 0.032, z, (0.06, 0.05, h), leafs)
                for dz in (-1, 1):
                    self.block(side, cx, -back + 0.032, z + dz * (h / 2 - 0.035), (wide - 0.12, 0.05, 0.07), leafs)
        if blossom:
            self.block(side, x, -back + 0.1, z - h / 2 + 0.06, (w * 0.86, 0.15, 0.13), blossom)

    def door(self, side, x, mat, back=0.0, w=1.0, h=2.05, step=True, light=0.0):
        """A panelled door, a lamp beside it and pots before it. [light]: the height of a window over it."""
        cut(self.body, (w, 0.34, h + light), (x, side * (WALL - back), (h + light) / 2))
        deep = -back - 0.12
        for s in (-1, 1):
            self.block(side, x + s * (w / 2 - 0.035), deep + 0.02, (h + light) / 2, (0.07, 0.08, h + light), self.trim)
        self.block(side, x, deep + 0.02, h - 0.03, (w - 0.14, 0.08, 0.07), self.trim)
        wide = w - 0.14
        self.block(side, x, deep - 0.012, h / 2 - 0.03, (wide, 0.05, h - 0.06), mat)
        for s in (-1, 1):
            for z, tall in ((0.5, 0.62), (1.38, 0.9)):
                self.block(side, x + s * wide * 0.23, deep + 0.016, z, (wide * 0.36, 0.02, tall), mat)
        self.block(side, x + wide * 0.4, deep + 0.05, 1.02, (0.045, 0.08, 0.045), plain("#D8A84C", 0.3, name="brass"))
        self.block(side, x, deep + 0.02, 0.93, (0.26, 0.015, 0.05), plain("#D8A84C", 0.3, name="brass"))
        if light:
            self.panes.append(box((w - 0.14, 0.02, light), (x, side * (WALL + deep), h + light / 2), self.glass))
            for a in (-0.7, 0, 0.7):
                turn = Matrix.Rotation(a * side, 3, "Y")
                self.block(side, x + math.sin(a) * light * -side * 0.5, deep + 0.03, h + light * 0.45, (0.025, 0.02, light * 1.1), self.trim, turn)
        if step:
            self.block(side, x, 0.09, 0.07, (w + 0.46, 0.22, 0.14), self.sill)

    def lamp(self, side, x, z, back=0.0):
        y = side * (WALL - back + 0.11)
        self.block(side, x, -back + 0.03, z + 0.13, (0.05, 0.1, 0.03), self.metal)
        self.add(lathe([(0.03, 0), (0.05, 0.015), (0.05, 0.03)], (x, y, z - 0.05), self.metal, 6))
        self.add(lathe([(0.04, 0), (0.058, 0.13)], (x, y, z - 0.02), self.lit, 6))
        self.add(lathe([(0.08, 0), (0.055, 0.05), (0.012, 0.09)], (x, y, z + 0.11), self.metal, 6))

    def pot(self, side, x, out=0.1, r=0.1, z=0.0, mat=None):
        self.add(lathe([(r * 0.68, 0), (r * 0.9, r * 1.5), (r, r * 1.5), (r, r * 1.85), (r * 0.8, r * 1.85), (r * 0.8, r * 1.6)], (x, side * (WALL + out), z), mat or clay(), 8))

    def done(self, green, core, wall):
        """[core]: how deep the dark inside is, which closes every crack. [wall]: the surface the walls wear."""
        glass = join(self.panes, "glass")
        paint = self.body.data.materials[0]
        ob = bury(join([self.body, *self.parts], "house"), [glass])
        walls = part_off(ob, lambda f, paints: paints[f.material_index] == paint, "wall")
        ob = join([ob, unseen(box((HOUSE[0] - 0.5, core, 4.1), (0, 0, 2.06), plain("#17110C", 0.95, name="inside")))], "house")
        # What climbs over the wall would leave its shade as a stain.
        green.hide_render = True
        bake(ob, 2048, shade=0.6, reach=0.7, share=True, room=near_the_eyes, normal_pixels=1024)
        shade = weathering(walls, [glass])
        return [ob, *cover(walls, wall), shade, glass, green]


def near_the_eyes(middle, normal):
    """What a player on the lawn can walk up to gets most of the picture."""
    if normal.z < -0.7:
        return 0.12 if middle.z > 4 else 0.35
    return 1.0 if middle.z < 2.5 else 0.5 if middle.z < 4.1 else 0.3


# The picture of the shade on the walls: the north side over the south side, and beside them one end of the house for both.
# So many dots each way, and to the metre. It reaches this high.
SHADE, SHADE_DOTS, SHADE_HIGH = 512, 58, 4.3


def weathering(walls, others):
    """What keeps the sky from a wall: eaves, shutters, sills, whatever hangs on it. A wall wears a picture that repeats, so
    this shade cannot be in it. It lies on a skin of its own, a few millimetres before the wall, which the game paints
    with the picture `[house]_shade.png`. Without it a house looks like a stage set."""
    skin = walls.copy()
    skin.data = walls.data.copy()
    skin.name = skin.data.name = "wall_shade"
    bpy.context.collection.objects.link(skin)
    # Not every wall stands at the very edge of its block: the largest faces that look a way tell where it does.
    ends = tuple(abs(max((p for p in skin.data.polygons if abs(p.normal[k]) > 0.99), key=lambda p: p.area).center[k]) for k in (0, 1))

    def lies_flat(f):
        c, n = f.calc_center_median(), f.normal
        flat = abs(n.y) > 0.99 and abs(abs(c.y) - ends[1]) < 0.02 or abs(n.x) > 0.99 and abs(abs(c.x) - ends[0]) < 0.02
        return flat and max(v.co.z for v in f.verts) <= SHADE_HIGH + 0.01

    bm = bmesh.new()
    bm.from_mesh(skin.data)
    bm.normal_update()
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if not lies_flat(f)], context="FACES")
    bmesh.ops.triangulate(bm, faces=bm.faces)
    bm.to_mesh(skin.data)
    bm.free()
    # Without this the picture would be laid out for the corners of the last mesh.
    while skin.data.uv_layers:
        skin.data.uv_layers.remove(skin.data.uv_layers[0])
    layer = skin.data.uv_layers.new(name="UVMap")
    front = round((2 * ends[0] + 0.06) * SHADE_DOTS)
    for p in skin.data.polygons:
        n = p.normal
        for i in p.loop_indices:
            c = skin.data.vertices[skin.data.loops[i].vertex_index].co
            if abs(n.y) > 0.5:
                at = ((c.x + ends[0] + 0.03) * SHADE_DOTS, c.z * SHADE_DOTS + (SHADE / 2 if n.y > 0 else 0) + 2)
            else:
                at = (front + 4 + (c.y + ends[1]) * SHADE_DOTS, c.z * SHADE_DOTS + 2)
            layer.data[i].uv = (at[0] / SHADE, at[1] / SHADE)
    scene = bpy.context.scene
    mat = bpy.data.materials.new("wall_shade")
    mat.use_nodes = True
    mat.use_backface_culling = True
    image = bpy.data.images.new("wall_shade", SHADE, SHADE, is_data=True, float_buffer=True)
    node = mat.node_tree.nodes.new("ShaderNodeTexImage")
    node.image = image
    mat.node_tree.nodes.active = node
    skin.data.materials.clear()
    skin.data.materials.append(mat)
    skin.data.polygons.foreach_set("material_index", [0] * len(skin.data.polygons))
    # The ground takes light from a wall too, but nearly all of that is in the strip along its foot already.
    walls.hide_render = True
    scene.world.light_settings.distance = 0.6
    scene.cycles.samples = 32 if os.environ.get("DRAFT") else 256
    scene.render.bake.margin = 3
    bpy.ops.object.select_all(action="DESELECT")
    skin.select_set(True)
    bpy.context.view_layer.objects.active = skin
    bpy.ops.object.bake(type="AO")
    walls.hide_render = False
    px = np.empty(SHADE * SHADE * 4, np.float32)
    image.pixels.foreach_get(px)
    skin["shade"] = shade_picture(px.reshape(SHADE, SHADE, 4)[::-1, :, 0], front).tobytes()
    skin.data.materials.clear()
    skin.data.materials.append(plain("#1A120C", 0.95, name="wall_shade"))
    for v in skin.data.vertices:
        v.co += Vector((math.copysign(0.004, v.co.x) if abs(abs(v.co.x) - ends[0]) < 0.02 else 0, math.copysign(0.004, v.co.y) if abs(abs(v.co.y) - ends[1]) < 0.02 else 0, 0))
    return skin


def softened(px, down, across):
    """[px] blurred by so many dots, as if it went on beyond its edges."""
    for axis, wide in ((0, down), (1, across)):
        reach = int(wide * 3)
        near = np.exp(-0.5 * (np.arange(-reach, reach + 1) / wide) ** 2)
        padded = np.pad(px, [(reach, reach) if a == axis else (0, 0) for a in (0, 1)], "edge")
        px = np.apply_along_axis(np.convolve, axis, padded, near / near.sum(), "valid")
    return px


def shade_picture(sky, front):
    """How dark the skin of a wall is, as the alpha of a warm brown, from how much of the [sky] each spot sees. A true shade is a
    line beside a shutter 4 cm thick. An old wall has more: it is grey where the rain never washes it, streaked under its sills, and
    splashed from the ground. North is above south, from 0 to [front]."""
    rng = np.random.default_rng(3)
    dark = np.zeros_like(sky)
    half = SHADE // 2
    for rows, columns in ((slice(0, half), slice(0, front - 2)), (slice(half, SHADE), slice(0, front - 2)), (slice(half, SHADE), slice(front + 5, front + 3 + round(2 * WALL * SHADE_DOTS)))):
        part = sky[rows, columns]
        high, wide = part.shape
        hidden = softened((part < 0.04).astype(np.float32), 0.8, 0.8)
        # The light comes from above, so whatever stands out darkens the wall below it most.
        below = np.roll(softened(hidden, 9, 7), 7, 0)
        below[:7] = below[7]
        strands = softened(rng.random((high, wide)), 30, 0.8)
        strands = np.clip((strands - strands.mean()) / strands.std() * 0.5 + 0.5, 0, 1)
        long = np.roll(softened(hidden, 16, 2), 18, 0) * strands
        long[:18] = long[18]
        up = np.arange(high)[::-1, None] / SHADE_DOTS
        cloud = softened(rng.random((high, wide)), 9, 14)
        cloud = np.clip((cloud - cloud.mean()) / cloud.std() * 0.5 + 0.5, 0, 1)
        splash = np.clip(1 - up / (0.5 + 0.5 * cloud), 0, 1) ** 1.5
        eaves = np.clip(1 - (4.07 - up) / 1.1, 0, 1) ** 2
        dark[rows, columns] = 0.56 * (1 - part) ** 0.8 * (1 - hidden) + 0.27 * below + 0.13 * long + 0.17 * splash + 0.13 * eaves + 0.04 * cloud
    out = np.zeros((SHADE, SHADE, 4), np.uint8)
    out[..., :3] = (58, 38, 20)
    out[..., 3] = np.clip(dark, 0, 0.55) * 255
    return out


def cover(walls, name):
    """The walls, and the darker strip along their foot."""
    colour, foot, ridges, normal, unit = surface(name)
    bm = bmesh.new()
    bm.from_mesh(walls.data)
    bmesh.ops.bisect_plane(bm, geom=[*bm.verts, *bm.edges, *bm.faces], plane_co=(0, 0, FOOT), plane_no=(0, 0, 1), dist=1e-4)
    # Nobody sees what a wall stands on.
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if all(v.co.z < 0.001 for v in f.verts)], context="FACES")
    bmesh.ops.triangulate(bm, faces=bm.faces)
    bm.to_mesh(walls.data)
    bm.free()
    low = part_off(walls, lambda f, _: f.calc_center_median().z < FOOT, "foot")
    lay(walls, "wall", {"colour": colour, "normal": normal, "roughness": 0.92}, unit)
    lay(low, "foot", {"colour": foot, "normal": ridges, "roughness": 0.92}, unit)
    for loop in low.data.uv_layers.active.data:
        loop.uv.y = 0.01 + 0.98 * loop.uv.y * unit / FOOT
    return [walls, low]


# ---------------------------------------------------------------- three towns


def clay_roof(house, eaves, rise):
    """A low roof with four slopes under round tiles, laid one by one."""
    out = 0.09
    long, deep = HOUSE[0] / 2 + out, WALL + out
    ridge = long - deep
    under = wood("#A88560", "#6B4C30", "X", 0.2)
    red = clay()
    v = [(-long, -deep, eaves), (long, -deep, eaves), (long, deep, eaves), (-long, deep, eaves), (-ridge, 0, eaves + rise), (ridge, 0, eaves + rise)]
    house.add(unseen(solid(v, [(0, 1, 5, 4), (1, 2, 5), (2, 3, 4, 5), (3, 0, 4)], red)))
    v = [(x, y, z) for z in (eaves - 0.05, eaves - 0.001) for x, y in ((-long, -deep), (long, -deep), (long, deep), (-long, deep))]
    house.add(solid(v, [(3, 2, 1, 0), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], under))

    def tile(at, turn, r=0.108, length=0.42, kind=0):
        arc = [math.pi * i / 4 for i in range(5)]
        v = [(q * math.cos(a), y, q * math.sin(a) * 0.75) for y, q in ((-length / 2, r), (length / 2, r * 0.84)) for a in arc]
        ob = solid(v, [(i + 1, i, 5 + i, 6 + i) for i in range(4)] + [(0, 1, 2, 3, 4)], red)
        ob.data.polygons.foreach_set("use_smooth", [True] * 4 + [False])
        house.add(twin(ob, kind + random.randrange(12)))
        ob.matrix_world = Matrix.Translation(at) @ turn

    pitch = math.atan2(rise, deep)
    slope = math.hypot(rise, deep)
    rows = 4
    for quarter in range(4):
        half = long if quarter % 2 == 0 else deep
        far = deep if quarter % 2 == 0 else long
        spin = Matrix.Rotation(quarter * math.pi / 2, 4, "Z")
        count = round(half * 2 / 0.21)
        for row in range(rows):
            up = row * (slope - 0.4) / (rows - 1) + 0.18
            plan = up * math.cos(pitch)
            for c in range(count):
                x = (c - (count - 1) / 2) * half * 2 / count
                if abs(x) > half - plan - 0.04:
                    continue
                at = Vector((x, plan - far, eaves + up * math.sin(pitch) + 0.012 + row * 0.009 + random.uniform(-0.006, 0.006)))
                tile(spin @ at, spin @ Matrix.Rotation(pitch + 0.035 + random.uniform(-0.015, 0.015), 4, "X"))
    for sx in (-1, 1):
        for sy in (-1, 1):
            low, high = Vector((sx * long, sy * deep, eaves + 0.04)), Vector((sx * ridge, 0, eaves + rise + 0.05))
            way = (high - low).normalized()
            turn = way.to_track_quat("Y", "Z").to_matrix().to_4x4()
            for i in range(5):
                tile(low.lerp(high, (i + 0.56) / 5.1), turn, 0.13, kind=20)
    n = round(ridge * 2 / 0.36)
    for i in range(n + 1):
        tile((-ridge + i * ridge * 2 / n, 0, eaves + rise + 0.05 + 0.006 * (i % 2)), Matrix.Rotation(-math.pi / 2, 4, "Z"), 0.135, kind=40)


def sundial(house, z):
    """Painted on many a wall in Provence, and the whole game in one picture."""
    y = -WALL
    cream, ink, gold = plain("#F3E3BC", 0.9, name="fresco"), plain("#3F5E78", 0.9, name="ink"), plain("#E0A02E", 0.7, name="ochre")
    flat = Matrix.Rotation(math.pi / 2, 3, "X")
    house.add(lathe([(0.56, 0), (0.56, 0.02)], (0, y, z), ink, 28, flat))
    house.add(lathe([(0.52, 0.0), (0.52, 0.03)], (0, y, z), cream, 28, flat))
    house.add(lathe([(0.13, 0.0), (0.13, 0.04), (0.09, 0.055)], (0, y, z + 0.16), gold, 14, flat))
    for i in range(9):
        a = math.radians(-80 + 20 * i)
        turn = Matrix.Rotation(-a, 3, "Y")
        mid = Vector((0, y - 0.034, z + 0.16)) + turn @ Vector((0, 0, -0.36 + 0.04 * abs(math.sin(a))))
        house.add(box((0.022, 0.01, 0.3 if i % 2 == 0 else 0.2), mid, ink if i % 2 else gold, turn=turn))
    house.add(tube([(0, y - 0.03, z + 0.2), (0, y - 0.2, z + 0.02)], [0.012, 0.008], house.metal, 5))


# How far the middle of the kitchen window is from the middle of the house.
KITCHEN = -0.5


def toulon():
    """Provence: rough plaster, blue shutters, a low roof of clay tiles and a sundial on the south wall."""
    wall, stone_ = plaster("#F2DFB6", "#D6B27C"), dressed("#EAD9B2")
    eaves = 4.27
    h = House(box((HOUSE[0], HOUSE[1], eaves), (0, 0, eaves / 2), wall), wood("#8A6A48", "#4E3622", "Z", 0), stone_, plain("#F4EBDB", 0.9, name="linen"))
    blue = painted("#6F9BA6")
    shut = (blue, ribs("#6F9BA6", 15, "#35525A", 0.02, "louvres"))
    for side in (-1, 1):
        # The street has the door, and behind the house is the kitchen. Its window is made for sixhours.KITCHEN in LastScene.kt.
        south = side < 0
        for x in (-1.95, 1.95):
            if south or x > 0:
                h.window(side, x, 1.55, 0.95, 1.25, (1, 2), shut=shut)
            h.window(side, x if south or x > 0 else -2.1, 3.3, 0.85, 1.05, (1, 1), shut=shut, blossom=clay())
        for x, r in ((-0.86, 0.1), (0.86, 0.08), (1.06, 0.095)):
            h.pot(side, x if south else {-0.86: 0.42, 0.86: 0.66, 1.06: 0.87}[x], r=r)
        if south:
            h.door(side, 0, painted("#4F7F8C"))
            for s in (-1, 1):
                h.block(side, s * 0.607, 0.02, 1.06, (0.2, 0.08, 2.12), stone_)
            h.block(side, 0, 0.025, 2.2, (1.44, 0.1, 0.22), stone_)
            h.lamp(side, 0.92, 2.05)
        else:
            h.window(side, KITCHEN, 3.3, 0.7, 1.05, (1, 1), shut=shut, blossom=clay())
            h.window(side, KITCHEN, 1.5, 1.3, 1.3, (1, 2), shut=shut)
            h.block(side, KITCHEN, 0.02, 2.235, (1.62, 0.08, 0.17), stone_)
        # Two rows of tile ends carry the eaves, as they do all over the south.
        h.block(side, 0, 0.03, eaves - 0.15, (6.06, 0.08, 0.1), clay())
        h.block(side, 0, 0.055, eaves - 0.07, (6.1, 0.13, 0.055), stone_)
        # A stone bench in the sun.
        h.block(side, -1.95, 0.1, 0.4, (1.3, 0.2, 0.07), stone_)
        for x in (-2.4, -1.5):
            h.block(side, x, 0.08, 0.18, (0.14, 0.15, 0.37), stone_)
    sundial(h, 3.28)
    clay_roof(h, eaves, 0.37)
    h.add(box((0.5, 0.42, 0.6), (1.75, 0.35, 4.52), wall), box((0.6, 0.52, 0.05), (1.75, 0.35, 4.84), clay()))
    p = climb(Plant(), "bloom", leaves=145, inwards=1.7)
    for side in (-1, 1):
        for x in (-1.95, 1.95) if side < 0 else (-2.1, KITCHEN, 1.95):
            posy(p, (x, side * (WALL + 0.1), 2.9), 0.3 if x == KITCHEN else 0.36, "fruit", 22, 0.14)
        for x in (-0.86, 0.86, 1.06) if side < 0 else (0.42, 0.66, 0.87):
            posy(p, (x, side * (WALL + 0.1), 0.22), 0.07, "lilac" if x < 0 else "sun", 14)
    return h.done(p.done("vine", foliage_picture(), 0.85), 2.06, "render")


def edinburgh():
    """The New Town: grey ashlar, tall sashes, stepped gables with a chimney on each, wet slates."""
    ashlar = courses(0.62, 0.3, ("#A8A194", "#CBC2AE", "#B5AC9B", "#D9CFB9"), "#857E70", "ashlar")
    stone_ = dressed("#C9BFAC")
    eaves, rise = 4.2, 0.4
    h = House(box((HOUSE[0], HOUSE[1], eaves), (0, 0, eaves / 2), ashlar), painted("#F1EEE4"), stone_, plain("#EFE9DC", 0.9, name="linen"))
    for side in (-1, 1):
        for x in (-1.85, 1.85):
            h.window(side, x, 1.5, 0.95, 1.6, (2, 3), frame=stone_)
            h.window(side, x, 3.35, 0.95, 1.2, (2, 3), frame=stone_)
        h.window(side, 0, 3.35, 0.95, 1.2, (2, 3), frame=stone_)
        h.door(side, 0, painted("#8C1F2C"), h=2.0, light=0.32)
        for s in (-1, 1):
            h.block(side, s * 0.62, 0.05, 1.2, (0.17, 0.12, 2.4), stone_)
            h.block(side, s * 0.62, 0.06, 0.08, (0.23, 0.16, 0.16), stone_)
            h.block(side, s * 0.62, 0.06, 2.34, (0.22, 0.16, 0.08), stone_)
        h.block(side, 0, 0.06, 2.47, (1.5, 0.18, 0.16), stone_)
        h.block(side, 0, 0.08, 2.57, (1.66, 0.24, 0.05), stone_)
        h.lamp(side, -0.98, 2.05)
        h.block(side, 0, 0.012, 2.7, (5.98, 0.05, 0.1), stone_)
        h.block(side, 0, 0.02, 0.13, (6.02, 0.06, 0.26), stone_)
        h.block(side, 0, 0.05, eaves - 0.055, (5.34, 0.14, 0.13), stone_)
        # The railings every Edinburgh doorstep has.
        for x in (-2.75, -1.1, 1.1, 2.75):
            h.add(lathe([(0.018, 0), (0.018, 0.78), (0.032, 0.8), (0.004, 0.9)], (x, side * (WALL + 0.16), 0), h.metal, 4))
        for s in (-1, 1):
            for z in (0.2, 0.7):
                h.block(side, s * 1.92, 0.16, z, (1.66, 0.02, 0.025), h.metal)
            for i in range(9):
                h.block(side, s * (1.27 + i * 0.163), 0.16, 0.42, (0.018, 0.018, 0.7), h.metal)
            h.pot(side, s * 0.95, mat=slate())
    # Slates, in courses that overlap.
    dark = slate()
    half = WALL + 0.1
    pitch, slope = math.atan2(rise, half), math.hypot(rise, half)
    for side in (-1, 1):
        rows, n = 7, 22
        for row in range(rows):
            for c in range(n + row % 2):
                x = (c - (n - 1 + row % 2) / 2) * 5.36 / n
                if abs(x) > 2.68:
                    continue
                up = (row + 0.5) * slope / rows
                at = Vector((x, side * (half - up * math.cos(pitch)), eaves - 0.01 + up * math.sin(pitch) + random.uniform(0, 0.006)))
                turn = Matrix.Rotation(0 if side < 0 else math.pi, 3, "Z") @ Matrix.Rotation(pitch + 0.06, 3, "X")
                h.add(twin(box((5.36 / n - 0.012, slope / rows * 1.25, 0.03), at + Vector((0, 0, 0.03)), dark, turn=turn), random.randrange(24)))
        for x in (-1.2, 1.2):
            up = slope * 0.55
            at = Vector((x, side * (half - up * math.cos(pitch)), eaves + up * math.sin(pitch) + 0.07))
            turn = Matrix.Rotation(-side * pitch, 3, "X")
            h.add(box((0.52, 0.62, 0.06), at, h.metal, turn=turn))
            h.panes.append(box((0.42, 0.52, 0.02), at + Vector((0, 0, 0.032)), h.glass, turn=turn))
    v = [(x, y, z) for x in (-2.9, 2.9) for y, z in ((-half, eaves - 0.03), (half, eaves - 0.03), (0, eaves + rise - 0.03))]
    h.add(unseen(solid(v, [(0, 2, 1), (3, 4, 5), (0, 3, 5, 2), (1, 2, 5, 4), (0, 1, 4, 3)], dark)))
    h.add(box((5.4, 0.2, 0.06), (0, 0, eaves + rise + 0.06), plain("#5E666D", 0.5, name="lead", edge=0.01)))
    for x in (-2.84, 2.84):
        for i in range(4):
            deep, top = WALL * 2 + 0.06 - i * 0.56, eaves + 0.14 + i * 0.13
            h.add(box((0.34, deep, 0.13), (x, 0, top - 0.065), ashlar))
            for s in (-1, 1):
                h.add(box((0.4, 0.32, 0.035), (x, s * (deep / 2 - 0.13), top + 0.017), stone_))
        h.add(box((0.36, 0.72, 0.3), (x, 0, 4.72), ashlar), box((0.44, 0.8, 0.06), (x, 0, 4.88), stone_))
        for y in (-0.22, 0, 0.22):
            h.add(lathe([(0.075, 0), (0.06, 0.13), (0.075, 0.14), (0.075, 0.16)], (x, y, 4.9), clay(), 8))
    p = climb(Plant(), None, kind="hedge", leaves=215, inwards=1.0, height=3.9)
    for side in (-1, 1):
        for s in (-1, 1):
            posy(p, (s * 0.95, side * (WALL + 0.1), 0.24), 0.09, "flower", 16, 0.16)
    return h.done(p.done("vine", foliage_picture(), 0.85), 2.06, "ashlar")


def melbourne():
    """A Victorian terrace: banded brick, two floors of verandah in iron lace, a parapet with an arch."""
    brick = courses(0.3, 0.1, ("#8A3B2A", "#A9503A", "#7C3426", "#BC6547"), "#C9B79C", "brick", band="#E6D3A6")
    cream = dressed("#F0E4C8")
    white, iron = painted("#F6F4EC", "#B9B5A6"), lace()
    back = 0.52
    core = HOUSE[1] - 2 * back
    h = House(box((HOUSE[0] - 0.1, core, 4.3), (0, 0, 2.15), brick), white, cream, plain("#F4EBDB", 0.9, name="linen"))
    green = painted("#2F5D50")
    for x in (-2.92, 2.92):
        h.add(box((0.16, HOUSE[1], 4.44), (x, 0, 2.22), brick))
    tiles_ = Paint("floor tiles")
    check = tiles_.node("ShaderNodeTexChecker")
    tiles_.put(check.inputs["Vector"], tiles_.at)
    check.inputs["Scale"].default_value = 5.0
    check.inputs[1].default_value, check.inputs[2].default_value = linear("#E9DDC4"), linear("#8C4A3A")
    floor = tiles_.done(check.outputs[0], 0.5)
    for side in (-1, 1):
        mid = -back / 2
        h.block(side, 0, mid + 0.02, 0.05, (5.68, back + 0.04, 0.1), floor)
        h.block(side, 0, mid + 0.02, 2.2, (5.68, back + 0.05, 0.14), white)
        for x in (-1.9, 1.9):
            h.window(side, x, 1.35, 1.0, 1.45, (1, 1), back, frame=cream)
            h.window(side, x, 3.15, 0.95, 1.4, (1, 1), back, frame=cream, shut=None)
        h.window(side, 0, 3.15, 0.95, 1.4, (1, 1), back, frame=cream)
        h.door(side, 0, green, back, h=1.9, step=False)
        h.block(side, 0, -back + 0.03, 1.98, (1.3, 0.08, 0.14), cream)
        h.block(side, 0, 0.1, 0.03, (1.5, 0.18, 0.06), cream)
        h.lamp(side, 0.78, 1.72, back)
        for low, high in ((0.1, 2.13), (2.27, 3.98)):
            for x in (-2.72, -0.92, 0.92, 2.72):
                h.add(lathe([(0.06, 0), (0.06, 0.1), (0.034, 0.14), (0.03, high - low - 0.3), (0.05, high - low - 0.26), (0.034, high - low)], (x, side * (WALL - 0.04), low), white, 6))
            # The lace under each floor, cut in scallops.
            n, wide = 60, 2.72
            for face in (-1, 1):
                y = side * (WALL - 0.04) + face * 0.008
                v = []
                for i in range(n + 1):
                    x = -wide + 2 * wide * i / n
                    drop = 0.2 + 0.06 * abs(math.sin(i * math.pi / 5)) + 0.12 * max(0, 1 - min(abs(x - q) for q in (-2.72, -0.92, 0.92, 2.72)) / 0.3)
                    v += [(x, y, high - drop), (x, y, high)]
                f = [(2 * i, 2 * i + 2, 2 * i + 3, 2 * i + 1) for i in range(n)]
                h.add(solid(v, f if face < 0 else [q[::-1] for q in f], iron))
        h.block(side, 0, -0.04, 2.56, (5.44, 0.02, 0.5), iron)
        h.block(side, 0, -0.04, 2.84, (5.44, 0.06, 0.05), white)
        # The boards over the upper floor: without them the sky would show through the iron roof.
        h.block(side, 0, mid + 0.05, 4.13, (5.7, back - 0.06, 0.04), white)
        # The parapet, with the arch that every terrace wears like a hat.
        h.block(side, 0, -0.06, 4.2, (6.03, 0.14, 0.44), cream)
        h.block(side, 0, 0.01, 4.0, (6.06, 0.24, 0.06), cream)
        h.block(side, 0, 0.01, 4.43, (6.1, 0.26, 0.07), cream)
        for x in (-2.1, -1.4, 1.4, 2.1):
            h.block(side, x, 0.02, 4.21, (0.5, 0.04, 0.22), brick)
        arc = [(0.72 * math.cos(math.pi * i / 12), 0.38 * math.sin(math.pi * i / 12)) for i in range(13)]
        for grow, thick, mat in ((1.0, 0.16, cream), (0.72, 0.2, brick)):
            v = [(x * grow, side * (WALL - 0.06) + s * thick / 2, 4.46 + z * grow) for s in (-1, 1) for x, z in arc]
            f = [tuple(range(13)), tuple(reversed(range(13, 26)))] + [(i + 13, i + 14, i + 1, i) for i in range(12)]
            h.add(solid(v, f, mat))
        h.add(lathe([(0.12, 0), (0.12, 0.03), (0.06, 0.06)], (0, side * (WALL + 0.03), 4.62), plain("#E0A02E", 0.6, name="gilt"), 12, Matrix.Rotation(-side * math.pi / 2, 3, "X")))
        for x in (-2.86, 2.86):
            h.add(lathe([(0.07, 0), (0.05, 0.05), (0.1, 0.15), (0.11, 0.2), (0.05, 0.23), (0.02, 0.29)], (x, side * (WALL - 0.06), 4.46), cream, 8))
        # Somebody sits here in the evening.
        slat = wood("#C08F5A", "#7A5230", "X", 0.1)
        for i in range(3):
            h.block(side, -1.9, -0.3 + i * 0.09, 0.48, (1.15, 0.075, 0.03), slat)
            h.block(side, -1.9, -0.36, 0.62 + i * 0.12, (1.15, 0.03, 0.09), slat)
        for x in (-2.4, -1.4):
            h.block(side, x, -0.22, 0.29, (0.05, 0.3, 0.38), h.metal)
        for x in (-0.66, 0.66, 2.45):
            h.pot(side, x, -0.2, 0.1, 0.1)
    tin = ribs("#A9B4B5", 8, "#6E797B", 0.05, "corrugated iron", 0, 0.45)
    v = [(x, y, z) for x in (-2.9, 2.9) for y, z in ((-WALL, 4.24), (0, 4.42), (WALL, 4.24))]
    h.add(solid(v, [(0, 3, 4, 1), (1, 4, 5, 2)], tin))
    for x in (-1.9, 1.9):
        h.add(box((0.62, 0.42, 0.5), (x, 0, 4.55), brick), box((0.72, 0.52, 0.07), (x, 0, 4.8), cream))
        for dx in (-0.16, 0.16):
            h.add(lathe([(0.075, 0), (0.06, 0.12), (0.075, 0.14)], (x + dx, 0, 4.83), clay(), 8))
    p = climb(Plant(), "lilac", leaves=250, inwards=2.6, height=3.9, start=2)
    for side in (-1, 1):
        for x in (-0.66, 0.66, 2.45):
            posy(p, (x, side * (WALL - 0.2), 0.32), 0.12, "bloom" if x > 1 else "flower", 16)
    return h.done(p.done("vine", foliage_picture(), 0.85), 1.02, "brick")


# ---------------------------------------------------------------- shed, fence, bed


def shed():
    w, d, h = 2.0, 1.5, 2.4
    boards = wood("#D0A673", "#83603D", "Z", 0.75)
    trim = wood("#A98058", "#5B3F28", "X", 0.4)
    iron = plain("#2A2A2A", 0.45, name="iron", edge=0.004)
    white, blue = painted("#EFEBDD"), painted("#5B8794")
    parts = []

    def top(y):
        return h - (y + d / 2) / d * 0.16

    for side in (-1, 1):
        for i in range(13):
            x, z = (i + 0.5) / 13 * w - w / 2, top(side * d / 2) - 0.03
            board = box((w / 13 - 0.012, 0.04, z), (x, side * (d / 2 - 0.02) + random.uniform(-0.007, 0.007), z / 2), boards)
            parts.append(nail(board, i * 3 + (side > 0)))
        for i in range(10):
            y = (i + 0.5) / 10 * d - d / 2
            z = top(y) - 0.03
            board = box((0.04, d / 10 - 0.012, z), (side * (w / 2 - 0.02) + random.uniform(-0.007, 0.007), y, z / 2), boards)
            parts.append(nail(board, i * 3 + 2 + (side > 0)))
    parts.append(box((w - 0.07, d - 0.07, h - 0.2), (0, 0, (h - 0.2) / 2), plain("#241A12", 0.95, name="dark")))
    for x in (-1, 1):
        for y in (-1, 1):
            z = top(y * d / 2) - 0.02
            parts.append(box((0.1, 0.1, z), (x * (w / 2 - 0.035), y * (d / 2 - 0.035), z / 2), white))
    pitch = math.atan2(-0.16, d)
    turn = Matrix.Rotation(pitch, 3, "X")
    parts.append(box((w + 0.14, d + 0.16, 0.06), (0, 0, h - 0.07), white, turn=turn))
    cedar = wood("#C9B199", "#7D6955", "Y", 0.9, "shingles")
    for row in range(6):
        y = -d / 2 + 0.03 + row * 0.262
        for c in range(11 + row % 2):
            x = (c - (10 + row % 2) / 2) * 0.197
            if abs(x) < 1.02:
                parts.append(box((0.185, 0.32, 0.025), (x, y, top(y) + 0.055 + random.uniform(0, 0.008)), cedar, turn=Matrix.Rotation(pitch + 0.05, 3, "X")))
    front = -d / 2
    for i in range(5):
        parts.append(box((0.154, 0.035, 1.88), (-0.45 - 0.33 + i * 0.165, front - 0.02, 0.98), blue))
    for z in (0.4, 1.0, 1.6):
        parts.append(box((0.8, 0.03, 0.12), (-0.45, front - 0.05, z), blue))
    for z in (0.4, 1.6):
        parts.append(box((0.42, 0.02, 0.05), (-0.63, front - 0.072, z), iron))
    parts.append(box((0.03, 0.05, 0.16), (-0.12, front - 0.08, 1.1), iron))
    parts.append(box((0.62, 0.03, 0.62), (0.5, front - 0.005, 1.5), plain("#2A3E48", 0.1, name="pane")))
    cloth = plain("#D9574A", 0.9, name="gingham")
    for s in (-1, 1):
        parts.append(box((0.16, 0.012, 0.56), (0.5 + s * 0.2, front - 0.024, 1.5), cloth))
    for s in (-1, 0, 1):
        parts.append(box((0.07 if s else 0.035, 0.05, 0.62), (0.5 + s * 0.33, front - 0.03, 1.5), white))
        parts.append(box((0.72, 0.056, 0.07 if s else 0.035), (0.5, front - 0.032, 1.5 + s * 0.33), white))
    parts.append(box((0.74, 0.15, 0.14), (0.5, front - 0.08, 1.05), blue))
    # Tools against the side wall and a lamp by the door, so that somebody lives here.
    right = w / 2
    handle = wood("#D9B27C", "#94683C", "Z", 0)
    # Each handle ends where the iron begins.
    for y, blade, foot in ((-0.3, "spade", 0.28), (0.05, "fork", 0.27), (0.38, "rake", 0.08)):
        parts.append(tube([(right + 0.14 - (foot - 0.05) * 0.085, y, foot), (right + 0.03, y, 1.35)], [0.016, 0.016], handle, 6))
        if blade == "spade":
            parts.append(box((0.02, 0.2, 0.28), (right + 0.13, y, 0.16), iron))
        else:
            parts.append(box((0.03, 0.22, 0.03), (right + 0.125, y, 0.28 if blade == "fork" else 0.08), iron))
            for i in range(4):
                parts.append(box((0.014, 0.014, 0.24 if blade == "fork" else 0.07), (right + 0.135, y - 0.09 + i * 0.06, 0.15 if blade == "fork" else 0.04), iron))
    parts.append(lathe([(0.055, 0), (0.06, 0.02), (0.045, 0.03), (0.05, 0.12), (0.075, 0.13), (0.02, 0.19)], (0.02, front - 0.1, 1.78), iron, 6))
    for x, r in ((0.16, 0.09), (0.95, 0.1)):
        parts.append(lathe([(r * 0.68, 0), (r * 0.9, r * 1.5), (r, r * 1.5), (r, r * 1.85), (r * 0.8, r * 1.85), (r * 0.8, r * 1.6)], (x, front - 0.1, 0), clay(), 10))
    ob, planks = panel(bury(join(parts, "shed")), boards)
    p = Plant()
    posy(p, (0.5, front - 0.08, 1.1), 0.33, "bloom", 60)
    posy(p, (0.16, front - 0.1, 0.18), 0.07, "sun", 18)
    posy(p, (0.95, front - 0.1, 0.2), 0.08, "flower", 20)
    return [ob, planks, p.done("plants", foliage_picture(), 0.85)]


def nail(board, lane):
    """A board out of the picture of boards. Its corners are in the garden already, not only its middle."""
    board.data.transform(board.matrix_world)
    board.matrix_world = Matrix()
    return plank(board, lane, LANES, 0.139, 1.23)


def panel(ob, paint):
    """Boards in the shared picture, all else in one of its own."""
    planks = part_off(ob, lambda f, paints: paints[f.material_index] == paint, "boards")
    colour, _, _, normal, _ = surface("boards")
    bake(ob, 1024, shade=0.7, normal_pixels=512)
    finish(planks, {"colour": colour, "normal": normal, "roughness": 0.85})
    return ob, planks


def fence():
    """Boards that overlap: the rules let no light through a fence, and neither does this one."""
    w, h = 4.0, 1.8
    boards = wood("#D2AA7A", "#8A6643", "Z", 0.8)
    rail = wood("#B58D62", "#6A4B30", "X", 0.5)
    parts, n = [], 27
    for i in range(n):
        a, b = i / n * w - w / 2, (i + 1) / n * w - w / 2
        jut = random.uniform(-0.004, 0.004)
        v = [(x, y, z) for z in (0.1, h - 0.07) for x, y in ((a, -0.062 + jut), (b, -0.036 + jut), (b, -0.01), (a, -0.01))]
        parts.append(nail(solid(v, [(3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)], boards), i * 3 + i // 8))
    parts.append(box((w, 0.05, 0.16), (0, -0.035, 0.08), rail))
    parts.append(box((w, 0.2, 0.05), (0, 0.0, h - 0.035), rail, turn=Matrix.Rotation(0.08, 3, "X")))
    for z in (0.4, 1.0, 1.55):
        parts.append(box((w, 0.05, 0.09), (0, 0.013, z), rail))
    for x in (-w / 2 + 0.06, -0.65, 0.65, w / 2 - 0.06):
        parts.append(box((0.11, 0.1, h), (x, 0.06, h / 2), rail))
        parts.append(box((0.16, 0.17, 0.035), (x, 0.045, h + 0.02), rail))
    ob, planks = panel(bury(join(parts, "fence")), boards)
    # A clematis has found it.
    p = Plant()
    for side in (-1, 1):
        for i in range(4):
            end = Vector((1.75 - i * 0.38, side * 0.09, 1.72 - i * 0.12))
            line = [Vector((1.8, side * 0.1, 0)), Vector((1.82 - i * 0.05, side * 0.1, 0.8)), end]
            p.stem(line, [0.012, 0.01, 0.004], "stem", 0.3, 4)
            for _ in range(75):
                t = random.uniform(0.2, 1) * 2
                j = min(int(t), 1)
                at = line[j].lerp(line[j + 1], t - j) + Vector((random.gauss(0, 0.12), side * random.uniform(-0.03, 0.0), random.gauss(0, 0.1)))
                at.x, at.z = min(at.x, 1.92), min(max(at.z, 0.1), 1.78)
                kind, long = ("lilac", 0.1) if random.random() < 0.35 else ("tree", 0.13)
                p.leaf(at, (random.uniform(-1, 1), side * 0.4, random.uniform(-0.8, 0.5)), (0, side, 0.4), long, long * 0.8, kind, random.uniform(0.4, 1), 0.1, 0.15, 1)
    return [ob, planks, p.done("vine", foliage_picture(), 0.85)]


def weathered(along):
    """The boards of a bed: grey and split on top where rain stands, dark and green at the foot where they touch the grass."""
    p = Paint("weathered")
    grain = p.noise(2.4, 9, 0.7, p.stretch((0.45, 9, 9) if along == "X" else (9, 0.45, 9)), 0.7)
    base = p.ramp(grain, (0.28, "#5E4129"), (0.5, "#8F6A46"), (0.7, "#C39C6E"))
    base = p.mix(0.85, base, p.ramp(p.piece, (0.0, "#A48C78"), (0.3, "#F4E6D4"), (0.6, "#C2A488"), (1.0, "#FFF6E8")), "MULTIPLY")
    blot = p.noise(3.1, 6, 0.65)
    high = p.math("ADD", p.height(), p.math("MULTIPLY", p.math("SUBTRACT", blot, 0.5), 0.16))
    # Silver from above, in the grain.
    grey = p.math("MULTIPLY", p.ramp(high, (0.13, "#1C1C1C"), (0.27, "#D8D8D8")), p.ramp(p.noise(5, 6), (0.32, "#404040"), (0.6, "#FFFFFF")))
    base = p.mix(grey, base, p.ramp(grain, (0.3, "#6F675C"), (0.68, "#BDB5A8")))
    split = p.ramp(grain, (0.24, "#FFFFFF"), (0.31, "#000000"))
    base = p.mix(split, base, "#2B1D12")
    # Damp climbs out of the ground, and moss goes where it is damp.
    damp = p.ramp(high, (0.03, "#FFFFFF"), (0.12, "#000000"))
    base = p.mix(p.math("MULTIPLY", damp, 0.72), base, "#33261A")
    moss = p.math("MULTIPLY", p.ramp(high, (0.05, "#FFFFFF"), (0.17, "#000000")), p.ramp(p.noise(13, 8, 0.7), (0.5, "#000000"), (0.6, "#FFFFFF")))
    base = p.mix(p.math("MULTIPLY", moss, 0.8), base, "#66753A")
    return p.done(base, 0.88, p.math("SUBTRACT", grain, split), 0.012, edge=0.009, worn="#B5A78F")


def bed():
    """Two boards on each side, screwed to posts, and the grass that no mower reaches along its foot."""
    w, d, h = 1.5, 1.0, 0.26
    boards = {"X": weathered("X"), "Y": weathered("Y")}
    iron = plain("#4B3A2E", 0.6, name="screw")
    parts = []
    for side in (-1, 1):
        for i in range(2):
            z = 0.065 + i * 0.13
            # No board is quite straight after two winters.
            tilt = random.uniform(0.004, 0.008) * random.choice((-1, 1)) * i
            parts.append(box((w, 0.045, 0.122), (0, side * (d / 2 - 0.0225 - 0.004 * i), z), boards["X"], turn=Matrix.Rotation(tilt, 3, "Y")))
            parts.append(box((0.045, d - 0.09, 0.122), (side * (w / 2 - 0.0265 + 0.004 * i), 0, z + 0.003 * i), boards["Y"], turn=Matrix.Rotation(-tilt * 1.5, 3, "X")))
            for x in (-w / 2 + 0.05, -w / 2 + 0.09, w / 2 - 0.09, w / 2 - 0.05):
                parts.append(lathe([(0.0065, 0), (0.0045, 0.003)], (x, side * (d / 2 - 0.0005 - 0.004 * i), z + random.uniform(-0.03, 0.03)), iron, 5, Matrix.Rotation(side * -math.pi / 2, 3, "X")))
        for x in (-w / 2 + 0.075, w / 2 - 0.075):
            parts.append(box((0.065, 0.065, h + 0.045), (x, side * (d / 2 - 0.077), (h + 0.045) / 2), boards["X"], 0.008))
    parts.append(box((w - 0.1, d - 0.1, 0.17), (0, 0, 0.085), plain("#1A110A", 0.95, name="dark")))
    # Earth that somebody has raked, in crumbs and clods, a little higher in the middle.
    nx, ny = 44, 30
    v = []
    for j in range(ny + 1):
        for i in range(nx + 1):
            x, y = (i / nx - 0.5) * (w - 0.08), (j / ny - 0.5) * (d - 0.08)
            rim = min(1, (0.5 * w - 0.04 - abs(x)) / 0.09, (0.5 * d - 0.04 - abs(y)) / 0.09)
            v.append((x, y, 0.193 + 0.02 * rim + 0.013 * math.sin(j * 1.1 + 0.5 * math.sin(i * 0.4)) + random.uniform(-0.012, 0.012)))
    f = [(j * (nx + 1) + i, j * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i + 1, (j + 1) * (nx + 1) + i) for j in range(ny) for i in range(nx)]
    earth_ = tilth()
    parts.append(solid(v, f, earth_, smooth=True))
    for _ in range(80):
        r = random.uniform(0.007, 0.02)
        at = Vector((random.uniform(-0.64, 0.64), random.uniform(-0.4, 0.4), 0.21))
        c = [at + Vector((q[0], q[1], q[2] * 0.75)) * r * random.uniform(0.7, 1.25) for q in ((1, 0, 0), (0, 1, 0), (-1, 0, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1))]
        parts.append(solid(c, [(0, 1, 4), (1, 2, 4), (2, 3, 4), (3, 0, 4), (1, 0, 5), (2, 1, 5), (3, 2, 5), (0, 3, 5)], earth_, smooth=True))
    ob = bake(bury(join(parts, "bed")), 1024)
    g = Plant()
    for _ in range(230):
        # In tufts, more of them at the corners, and some bare places.
        q, along = random.randrange(4), random.uniform(-1, 1)
        along = math.copysign(abs(along) ** 0.8, along)
        if math.sin(along * 7 + q * 2) < -0.35:
            continue
        half, off = (w / 2, d / 2) if q % 2 else (d / 2, w / 2)
        out = flat(q * math.pi / 2)
        side = flat(q * math.pi / 2 + math.pi / 2)
        foot = out * (off + random.uniform(0.002, 0.03)) + side * along * half
        tall = random.uniform(0.07, 0.16) * (1.15 if abs(along) > 0.8 else 0.9)
        for k in range(5):
            way = side * random.uniform(-0.5, 0.5) + out * random.uniform(-0.02, 0.5) + Vector((0, 0, 1))
            start = foot + side * random.uniform(-0.02, 0.02)
            g.blade(start, start + way.normalized() * tall * random.uniform(0.6, 1.1), random.uniform(0.008, 0.014), "grass", random.uniform(0.2, 0.95))
    # Daisies like it there too.
    for x, y in ((-0.5, -0.525), (-0.44, -0.54), (0.62, -0.53), (0.78, 0.2), (-0.78, 0.33), (0.3, 0.53)):
        g.stem([(x, y, 0), (x * 1.01, y * 1.02, 0.075)], [0.003, 0.002], "grass", 0.7, 3)
        r = 0.017
        for k in range(7):
            g.star(Vector((x * 1.01, y * 1.02, 0.076)), flat(k * 0.898), r, r * 0.6, "flower", 0.95, bend=0.1)
        g.star(Vector((x * 1.01 - 0.004, y * 1.02, 0.078)), (1, 0, 0), 0.009, 0.009, "sun", 0.95, bend=0)
    return [ob, g.done("tufts", foliage_picture(), 0.85)]


def tilth():
    """Garden earth after a dry morning: pale crust on what stands up, dark and moist between."""
    p = Paint("tilth")
    lumps, crumbs = p.noise(9, 10, 0.75), p.noise(46, 5, 0.7)
    base = p.ramp(lumps, (0.3, "#24180F"), (0.52, "#4A3423"), (0.72, "#7A5E43"))
    base = p.mix(0.6, base, p.ramp(crumbs, (0.34, "#6A6A6A"), (0.6, "#FFFFFF")), "MULTIPLY")
    dry = p.math("ADD", p.height(), p.math("MULTIPLY", p.math("SUBTRACT", p.noise(5, 5), 0.5), 0.05))
    base = p.mix(p.math("MULTIPLY", p.ramp(dry, (0.205, "#000000"), (0.232, "#FFFFFF")), 0.55), base, "#93775A")
    bits = p.cells(38)
    base = p.mix(p.ramp(bits.outputs[0], (0.13, "#FFFFFF"), (0.17, "#000000")), base, "#9A8B74")
    return p.done(base, 0.96, p.math("ADD", lumps, p.math("MULTIPLY", crumbs, 0.4)), 0.05)


# ---------------------------------------------------------------- the tray


def plot():
    """The block of earth the garden is cut from, in a frame like that of a good chessboard.
    The lawn on top is the game's own. The game screws a brass N to the north side, 5.4 m out and 0.43 m down."""
    half, deep = 5.0, 0.66
    n = 56
    ring = []
    for a, b in (((-1, -1), (1, -1)), ((1, -1), (1, 1)), ((1, 1), (-1, 1)), ((-1, 1), (-1, -1))):
        ring += [((a[0] + (b[0] - a[0]) * i / n) * half, (a[1] + (b[1] - a[1]) * i / n) * half) for i in range(n)]
    layers = 6
    v = []
    for k in range(layers):
        for x, y in ring:
            r = 0 if k == 0 else random.uniform(-0.035, 0.03) - 0.03
            corner = max(abs(x), abs(y))
            v.append((x * (1 + r / corner), y * (1 + r / corner), -deep * k / (layers - 1)))
    m = len(ring)
    f = [((k + 1) * m + i, (k + 1) * m + (i + 1) % m, k * m + (i + 1) % m, k * m + i) for k in range(layers - 1) for i in range(m)]
    parts = [solid(v, f, earth(), smooth=True)]

    def walnut(along):
        p = Paint("walnut")
        scale = (0.35, 7, 7) if along == "X" else (7, 0.35, 7)
        grain = p.noise(2.2, 10, 0.7, p.stretch(scale), 1.2)
        base = p.ramp(grain, (0.28, "#351E12"), (0.5, "#704427"), (0.72, "#966337"))
        return p.done(base, 1.0, grain, 0.004, edge=0.012)

    brass = plain("#B98A3C", 0.78, name="brass", edge=0.006)
    paints = {"X": walnut("X"), "Y": walnut("Y")}
    outline = [
        (4.84, -0.645, 0), (5.07, -0.47, 0), (5.1, -0.435, 0), (5.17, -0.43, 0), (5.2, -0.43, 1), (5.52, -0.43, 0), (5.55, -0.43, 1),
        (5.6, -0.43, 0), (5.655, -0.455, 0), (5.67, -0.5, 0), (5.65, -0.55, 0), (5.61, -0.575, 0), (5.61, -0.6, 0), (5.645, -0.66, 0), (5.7, -0.7, 0), (5.72, -0.75, 0), (5.72, -0.86, 0),
    ]
    for q in range(4):
        spin = Matrix.Rotation(q * math.pi / 2, 4, "Z")
        for (r1, z1, _), (r2, z2, inlay) in zip(outline, outline[1:]):
            # Four sides that meet in a mitre, each with its own grain.
            v = [spin @ Vector(c) for c in ((-r1, -r1, z1), (r1, -r1, z1), (r2, -r2, z2), (-r2, -r2, z2))]
            parts.append(solid(v, [(3, 2, 1, 0)], brass if inlay else paints["X" if q % 2 == 0 else "Y"]))
        # A brass shoe on every corner.
        turn = spin.to_3x3()
        for size, at in (((0.42, 0.13, 0.02), (5.36, -5.52, -0.428)), ((0.13, 0.29, 0.02), (5.505, -5.31, -0.428))):
            parts.append(box(size, turn @ Vector(at), brass, turn=turn))
        for at in ((5.2, -5.52), (5.52, -5.2), (5.52, -5.52)):
            parts.append(lathe([(0.03, 0), (0.024, 0.012)], turn @ Vector((*at, -0.419)), brass, 8))
    # The frame stands close to the soil, and with full shade its cut side is a black gap in the picture.
    return [bake(join(parts, "plot"), 1024, shade=0.6, reach=0.35)]
