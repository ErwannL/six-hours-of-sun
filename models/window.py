"""The last scene: the lit window of the kitchen seen from the garden, the kitchen seen from her chair, and what grows
between the two. python3 window.py [curtain] [people] [air] [light] [kitchen] [plants] [pot], or nothing for all. DRAFT=1 for small pictures.

The kitchen lies behind the window that buildings.py cuts into the house of Toulon. Its middle is the foot of the wall
under that window, y goes out into the garden. What the light does in it is painted once and for all, in kitchen.jpg."""
import math
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bpy
import numpy as np
from mathutils import Matrix, Vector
from PIL import Image

import figures
import plants
from kit import *

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/assets/models")
DRAFT = bool(os.environ.get("DRAFT"))

# The window and the chair, as in core/LastScene.kt: half the width, the sill, the lintel, how thick the wall is, and her eyes.
HALF, SILL, TOP, WALL = 0.65, 0.85, 2.15, 0.26
EYES = Vector((0.06, -1.15, 1.2))
ROOM = (-1.95, 2.05, -2.35, 2.5)


def write(px, name, quality=90):
    Image.fromarray((np.clip(px, 0, 1) * 255 + 0.5).astype("uint8")).save(os.path.join(OUT, name), quality=quality)


def shown(px):
    """Light as the eye likes it: bright parts give way softly, as in a photograph."""
    x = np.maximum(px, 0)
    x = np.clip(x * (2.51 * x + 0.03) / (x * (2.43 * x + 0.59) + 0.14), 0, 1)
    return np.where(x <= 0.0031308, x * 12.92, 1.055 * x ** (1 / 2.4) - 0.055)


def lamp(kind, at, power, colour, size=0.1, to=None):
    light = bpy.data.lights.new("light", kind)
    light.energy, light.color = power, linear(colour)[:3]
    if kind == "AREA":
        light.size = size
    else:
        light.shadow_soft_size = size
    ob = bpy.data.objects.new("light", light)
    ob.location = at
    if to is not None:
        ob.rotation_euler = (Vector(to) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(ob)
    return ob


def linen(colour, through=0.6, weave=260):
    """Cloth that lets light through, with its threads."""
    p = Paint("linen")
    split = p.node("ShaderNodeSeparateXYZ")
    p.put(split.inputs[0], p.at)
    thread = p.math("ADD", p.math("SINE", p.math("MULTIPLY", split.outputs[0], weave * 6.28)), p.math("SINE", p.math("MULTIPLY", split.outputs[2], weave * 6.28)))
    slub = p.noise(9, 5, 0.6, p.stretch((1, 1, 14)))
    tone = p.mix(p.ramp(slub, (0.35, "#000000"), (0.7, "#8C8C8C")), colour, "#D8CBB0")
    p.done(tone, 0.95, thread, 0.0006)
    cloth = p.node("ShaderNodeBsdfTranslucent")
    p.put(cloth.inputs[0], tone)
    both = p.node("ShaderNodeMixShader")
    both.inputs[0].default_value = through
    p.links.new(p.out.outputs[0], both.inputs[1])
    p.links.new(cloth.outputs[0], both.inputs[2])
    end = next(n for n in p.nodes if n.type == "OUTPUT_MATERIAL")
    p.links.new(both.outputs[0], end.inputs[0])
    return p.mat


def drape(left, right, low, high, y, mat, folds, deep=0.02, hem=0.0, seed=1, thick=0.0):
    """A curtain in folds, which are deeper and wider at the bottom. [hem]: how far its lower corner swings to the side."""
    r = random.Random(seed)
    across, down = folds * 8, 14
    shift = [r.uniform(-0.5, 0.5) for _ in range(folds + 1)]
    v = []
    for j in range(down + 1):
        t = j / down
        for i in range(across + 1):
            u = i / across
            fold = u * folds + 0.35 * shift[min(int(u * folds), folds)] * math.sin(3 * u)
            wave = math.sin(2 * math.pi * fold) + 0.3 * math.sin(4 * math.pi * fold + 1)
            v.append((left + (right - left) * u + hem * t * t, y + deep * wave * (0.45 + 0.55 * t) + 0.25 * abs(hem) * t * t, high + (low - high) * t))
    f = [(j * (across + 1) + i, (j + 1) * (across + 1) + i, (j + 1) * (across + 1) + i + 1, j * (across + 1) + i + 1) for j in range(down) for i in range(across)]
    ob = solid(v, f, mat, smooth=True)
    if thick:
        m = ob.modifiers.new("s", "SOLIDIFY")
        m.thickness, m.offset = thick, 0
        apply(ob)
    return ob


# ---------------------------------------------------------------- the window from the garden


def curtain():
    """What the garden sees of the kitchen: a lamp, and a curtain before it. Who is between the two, the game lays over it."""
    name = "window_nobody"
    clear()
    scene = bpy.context.scene
    wide, high = 2 * HALF, TOP - SILL
    # Two halves that nearly meet, held a little aside at the bottom of one of them.
    cloth = linen("#F7EEDC", 0.8)
    drape(-HALF - 0.08, 0.015, SILL - 0.05, TOP + 0.05, -0.17, cloth, 7, 0.017, seed=4)
    drape(-0.03, HALF + 0.08, SILL - 0.05, TOP + 0.05, -0.185, cloth, 7, 0.017, hem=0.03, seed=9)
    # The room behind: what light comes back from it keeps the shadow from being black.
    wall = plaster("#E6C99A", "#CFAA74")
    box((3.4, 0.05, 2.6), (0, -2.3, 1.3), wall)
    box((0.05, 2.2, 2.6), (-1.7, -1.2, 1.3), wall)
    box((0.05, 2.2, 2.6), (1.7, -1.2, 1.3), wall)
    box((3.4, 2.2, 0.05), (0, -1.2, 2.55), wall)
    lamp("POINT", (0.10, -1.75, 1.32), 38, "#FFB866", 0.07)
    lamp("POINT", (0.45, -1.3, 2.15), 3, "#FFD3A0", 0.14)
    # Evening outside.
    lamp("AREA", (0, 4, 3.5), 26, "#A9B6E0", 4, (0, 0, 1.5))
    # The dark of the frame around it, and dust on the panes.
    trim = plain("#3A2416", 0.8)
    for s in (-1, 1):
        box((0.07, 0.03, high), (s * (HALF - 0.035), -0.13, SILL + high / 2), trim)
        box((wide, 0.03, 0.07), (0, -0.13, SILL + high / 2 + s * (high / 2 - 0.035)), trim)
    camera = bpy.data.objects.new("c", bpy.data.cameras.new("c"))
    bpy.context.collection.objects.link(camera)
    camera.data.type, camera.data.ortho_scale = "ORTHO", max(wide, high)
    camera.location = (0, 3, SILL + high / 2)
    camera.rotation_euler = (math.pi / 2, 0, math.pi)
    scene.camera = camera
    scene.world = bpy.data.worlds.new("w")
    scene.world.use_nodes = True
    next(n for n in scene.world.node_tree.nodes if n.type == "BACKGROUND").inputs[1].default_value = 0
    side = 256 if DRAFT else 640
    scene.render.resolution_x = scene.render.resolution_y = side
    scene.cycles.samples = 48 if DRAFT else 110
    scene.cycles.use_denoising = True
    scene.view_settings.view_transform = "Raw"
    scene.render.image_settings.file_format = "OPEN_EXR"
    path = os.path.join(bpy.app.tempdir, name + ".exr")
    scene.render.filepath = path
    bpy.ops.render.render(write_still=True)
    image = bpy.data.images.load(path)
    px = np.empty(side * side * 4, np.float32)
    image.pixels.foreach_get(px)
    write(shown(px.reshape(side, side, 4)[::-1, :, :3] * 1.25), name + ".jpg", 92)
    print(name, flush=True)


def shape_only(alpha, name):
    """White, with the shape in what cannot be seen through: the game gives it the colour of the shade."""
    px = np.dstack([np.full((*alpha.shape, 3), 255, np.uint8), (alpha * 255 + 0.5).astype("uint8")])
    Image.fromarray(px, "RGBA").save(os.path.join(OUT, name), optimize=True)


def people():
    shape_only(figures.father(), "father.png")
    shape_only(figures.curtain(2 * HALF, TOP - SILL), "window_who.png")


def air():
    """What moves over her table: on the left the evening sun as it comes through the bars and the leaves, on the right the
    steam of her cup. Both are light on black, to be added to what is there."""
    side = 256
    y, x = np.mgrid[0:side, 0 : side // 2] / side
    x = x * 2
    r = random.Random(8)
    sun = np.ones_like(x)
    # Bars, drawn out and soft, for the sun comes in low and from the side.
    lean = x + 0.13 * (y - 0.5)
    for at in (0.36, 0.67):
        sun *= 1 - 0.75 * np.exp(-(((lean - at) / 0.022) ** 2))
    sun *= 1 - 0.75 * np.exp(-(((y - 0.5) / 0.018) ** 2))
    for _ in range(60):
        cx, cy, turn, long = r.uniform(0, 1), r.uniform(0, 1), r.uniform(0, 3.1), r.uniform(0.06, 0.13)
        u = (x - cx) * math.cos(turn) + (y - cy) * math.sin(turn)
        v = (y - cy) * math.cos(turn) - (x - cx) * math.sin(turn)
        sun *= 1 - 0.42 * np.clip(1.5 - np.hypot(u / long, v / (long * 0.42)) * 1.5, 0, 1)
    edge = np.clip(np.minimum.reduce([lean - 0.08, 0.92 - lean, y - 0.04, 0.96 - y]) / 0.11, 0, 1)
    sun *= edge * edge * (3 - 2 * edge)
    # Two threads that wind about each other, and get wider and thinner as they rise.
    high = 1 - y
    steam = np.zeros_like(x)
    for turn, off, much in ((0.0, 0.03, 1.0), (2.3, -0.05, 0.8), (4.1, 0.0, 0.5)):
        middle = 0.5 + off + (0.04 + 0.15 * high) * np.sin(5.2 * high + turn) * high**0.5
        wide = 0.030 + 0.10 * high
        steam += much * np.exp(-(((x - middle) / wide) ** 2)) * (0.05 / wide) ** 0.7
    steam *= np.clip(high / 0.10, 0, 1) * np.clip((0.97 - high) / 0.65, 0, 1) ** 1.3 * np.clip(np.minimum(x, 1 - x) / 0.12, 0, 1)
    px = np.concatenate([sun[..., None] * np.array((0.50, 0.27, 0.09)), np.clip(steam, 0, 1)[..., None] * np.array((0.27, 0.25, 0.22))], 1)
    write(px, "kitchen_air.jpg", 92)


def light():
    """The light of the window on the grass in the evening, seen from above with the north at the top: WINDOW_LIGHT in
    core/LastScene.kt. The lamp in the kitchen, the bars of the window, and what stands in the way outside."""
    left, top, wide, deep = -5.5, -4.5, 8.0, 5.5
    dots = 96
    x = left + (np.arange(int(wide * dots)) + 0.5) / dots
    z = top + (np.arange(int(deep * dots)) + 0.5) / dots
    x, z = np.meshgrid(x, z)
    total = np.zeros_like(x)
    r = random.Random(3)
    lamps = 48
    for _ in range(lamps):
        # A shade as large as a hat, not a point: far away every edge is soft.
        a = (r.gauss(-1.42, 0.09), r.gauss(1.72, 0.06), r.gauss(2.0, 0.09))
        t = (a[2] - 1.0) / (a[2] - z)
        wx, wy = a[0] + (x - a[0]) * t + 1.5, a[1] * (1 - t)
        open_ = (abs(wx) < HALF - 0.07) & (wy > SILL + 0.07) & (wy < TOP - 0.07) & (abs(wx) > 0.018)
        for bar in (1 / 3, 2 / 3):
            open_ &= abs(wy - (SILL + (TOP - SILL) * bar)) > 0.02
        # The shed, and the trunk of the tree.
        for cx, cz, hx, hz, high in ((-3.5, 0.0, 0.75, 1.0, 2.4), (0.5, -3.5, 0.13, 0.13, 3.0), (-1.5, 0.5, 0.75, 0.5, 0.2)):
            near, far = np.zeros_like(x), np.ones_like(x)
            for o, d, lo, hi in ((a[0], x - a[0], cx - hx, cx + hx), (a[1], np.full_like(x, -a[1]), 0, high), (a[2], z - a[2], cz - hz, cz + hz)):
                d = np.where(abs(d) < 1e-9, 1e-9, d)
                p, q = (lo - o) / d, (hi - o) / d
                near, far = np.maximum(near, np.minimum(p, q)), np.minimum(far, np.maximum(p, q))
            open_ &= near > far - 1e-6
        way2 = (x - a[0]) ** 2 + a[1] ** 2 + (z - a[2]) ** 2
        total += open_ * a[1] / way2**1.5
    total = total / lamps / 0.055
    edge = np.minimum.reduce([x - left, left + wide - x, z - top]) / 1.2
    total *= np.clip(edge, 0, 1)
    px = np.clip(total, 0, 1)[..., None] ** 0.62 * np.array((0.62, 0.40, 0.15))
    write(px, "window_light.jpg", 90)


# ---------------------------------------------------------------- the kitchen


def cup(at, glaze, size=1.0, saucer=True):
    parts = []
    outer = [(0.020, 0), (0.023, 0.004), (0.034, 0.022), (0.041, 0.048), (0.043, 0.066)]
    inner = [(0.040, 0.066), (0.037, 0.046), (0.029, 0.018), (0.004, 0.010)]
    lift = 0.012 if saucer else 0.0
    parts.append(lathe([(r * size, z * size) for r, z in outer + inner], Vector(at) + Vector((0, 0, lift)), glaze, 28))
    c = Vector(at) + Vector((0, 0, lift))
    ring = [c + Vector((0.040 + 0.024 * math.sin(a), 0, 0.036 + 0.021 * math.cos(a))) * size for a in np.linspace(0.25, 2.9, 9)]
    parts.append(tube(ring, [0.0045 * size] * 9, glaze, 7))
    if saucer:
        parts.append(lathe([(0.03, 0), (0.045, 0.002), (0.072, 0.011), (0.073, 0.014), (0.046, 0.007), (0.004, 0.005)], at, glaze, 32))
    return parts


def kitchen_parts():
    x0, x1, back, high = ROOM
    wall, dado = plaster("#E9D3A2", "#D2AF74"), plaster("#8FA7A0", "#75908C")
    white, blue = plain("#ECE6D6", 0.35, name="enamel", edge=0.004), painted("#5E8894")
    glaze, rimmed = plain("#F2EEE2", 0.25, name="glaze"), plain("#3F6E8C", 0.3, name="blue glaze")
    oak, pale = wood("#C9AE88", "#8E6E4C", "X", 0.35, edge=0.006), wood("#C8B08C", "#94795A", "Z", 0.35, edge=0.005)
    brass, iron = plain("#B98A3E", 0.35, name="brass"), plain("#2A2A2C", 0.5, name="iron")
    parts = []

    def put(*size_at_mat, **more):
        parts.append(box(*size_at_mat, **more))

    # The wall with the window: four pieces around a hole that is a little wider on the inside.
    y = -WALL / 2
    put((x1 - HALF, WALL, high), ((x1 + HALF) / 2, y, high / 2), wall)
    put((-HALF - x0, WALL, high), ((x0 - HALF) / 2, y, high / 2), wall)
    put((2 * HALF, WALL, SILL), (0, y, SILL / 2), wall)
    put((2 * HALF, WALL, high - TOP), (0, y, (high + TOP) / 2), wall)
    # Paint to the height of a hand, as in every kitchen of that age, and a line above it.
    for left, right in ((x0, -HALF - 0.09), (HALF + 0.09, x1)):
        put((right - left, 0.008, 1.0), ((left + right) / 2, -WALL - 0.004, 0.5), dado)
        put((right - left, 0.012, 0.018), ((left + right) / 2, -WALL - 0.006, 1.005), oak)
    put((2 * HALF + 0.18, 0.008, SILL - 0.05), (0, -WALL - 0.004, (SILL - 0.05) / 2), dado)
    for x, turn in ((x0, 1), (x1, -1)):
        put((0.04, -back, high), (x - turn * 0.02, back / 2, high / 2), wall)
        put((0.008, -back - WALL, 1.0), (x + turn * 0.004, (back - WALL) / 2, 0.5), dado)
        put((0.012, -back - WALL, 0.018), (x + turn * 0.006, (back - WALL) / 2, 1.005), oak)
    put((x1 - x0, 0.04, high), ((x0 + x1) / 2, back - 0.02, high / 2), wall)
    put((x1 - x0, 0.008, 1.0), ((x0 + x1) / 2, back + 0.004, 0.5), dado)
    put((x1 - x0, -back, 0.03), ((x0 + x1) / 2, back / 2, high + 0.015), plaster("#EFE3C8", "#DCC79C"))
    for i in range(6):
        put((0.13, -back, 0.15), (x0 + 0.35 + i * 0.68, back / 2, high - 0.07), wood("#7A5636", "#432C1A", "Y", 0, edge=0.01))
    # Tiles on the floor.
    red = clay()
    side = 0.2
    for i in range(int((x1 - x0) / side) + 1):
        for j in range(int(-back / side) + 1):
            put((side - 0.007, side - 0.007, 0.02), (x0 + (i + 0.5) * side, -(j + 0.5) * side, -0.01 + random.uniform(-0.0015, 0.0015)), red)
    put((x1 - x0, -back, 0.01), ((x0 + x1) / 2, back / 2, -0.02), plain("#8E8474", 0.95))

    # The window: its board, its frame, and the two wings that stand open.
    put((2 * HALF + 0.22, 0.34, 0.035), (0, -WALL - 0.015 + 0.03, SILL - 0.0175 + 0.004), oak, bevel=0.006)
    for s in (-1, 1):
        put((0.045, 0.06, TOP - SILL), (s * (HALF - 0.022), -0.13, (SILL + TOP) / 2), pale)
        hinge = Vector((s * (HALF - 0.05), -0.17, 0))
        swing = Matrix.Rotation(s * math.radians(-97 if s > 0 else -101), 3, "Z")

        def wing(size, at):
            local = Vector((-s * at[0], at[1], 0))
            put(size, hinge + swing @ local + Vector((0, 0, at[2])), pale, turn=swing)

        w, tall, mid = 0.56, TOP - SILL - 0.08, (SILL + TOP) / 2
        wing((0.05, 0.036, tall), (0.025, 0, mid))
        wing((0.05, 0.036, tall), (w - 0.025, 0, mid))
        for z in (-0.5, 0.5):
            wing((w - 0.1, 0.036, 0.055), (w / 2, 0, mid + z * (tall - 0.055)))
        for z in (-1 / 6, 1 / 6):
            wing((w - 0.1, 0.022, 0.026), (w / 2, 0, mid + z * tall))
        wing((0.02, 0.05, 0.02), (w - 0.03, 0.03, mid - 0.02))
    put((2 * HALF, 0.06, 0.045), (0, -0.13, TOP - 0.022), pale)
    parts.append(tube([(-HALF - 0.32, -WALL - 0.07, TOP + 0.09), (HALF + 0.32, -WALL - 0.07, TOP + 0.09)], [0.009, 0.009], brass, 8))
    for s in (-1, 1):
        parts.append(lathe([(0.004, -0.018), (0.017, -0.006), (0.017, 0.006), (0.004, 0.018)], (s * (HALF + 0.33), -WALL - 0.07, TOP + 0.09), brass, 12, Matrix.Rotation(math.pi / 2, 3, "Y")))
        put((0.012, 0.075, 0.02), (s * (HALF + 0.25), -WALL - 0.035, TOP + 0.09), brass)

    # Her table, drawn up to the window.
    for i in range(5):
        put((1.24, 0.116, 0.028), (0.08, -0.36 - 0.118 * i, 0.726 + 0.0008 * (i % 2)), oak, bevel=0.003)
    for sx in (-0.47, 0.63):
        for sy in (-0.35, -0.80):
            put((0.05, 0.05, 0.71), (sx, sy, 0.355), pale)
    put((1.1, 0.02, 0.09), (0.08, -0.82, 0.665), pale)
    parts += cup((0.40, -0.57, 0.741), glaze)
    parts.append(lathe([(0.0375, 0.0), (0.0375, 0.001)], (0.40, -0.57, 0.741 + 0.062), plain("#3B2314", 0.2, name="coffee"), 24))
    put((0.03, 0.005, 0.002), (0.335, -0.605, 0.753), brass)
    # Her glasses, folded on a book.
    parts.append(box((0.15, 0.215, 0.026), (-0.31, -0.60, 0.755), plain("#7C3B32", 0.8, name="cover", edge=0.002), turn=Matrix.Rotation(0.28, 3, "Z")))
    parts.append(box((0.143, 0.208, 0.019), (-0.309, -0.603, 0.756), plain("#E8DCC0", 0.9, name="pages"), turn=Matrix.Rotation(0.28, 3, "Z")))
    rest = Matrix.Translation((-0.31, -0.585, 0.771)) @ Matrix.Rotation(0.05, 4, "Z")
    for s in (-1, 1):
        ring = [rest @ Vector((s * 0.034 + 0.026 * math.cos(a), 0.003 * s, 0.021 + 0.020 * math.sin(a))) for a in np.linspace(0, 2 * math.pi, 17)]
        parts.append(tube(ring, [0.0017] * 17, brass, 5))
        parts.append(tube([rest @ Vector((s * 0.06, 0, 0.026)), rest @ Vector((s * 0.052, -0.05, 0.012)), rest @ Vector((-s * 0.03, -0.062 - 0.006 * s, 0.004))], [0.0015] * 3, brass, 5))
    parts.append(tube([rest @ Vector((-0.009, 0, 0.026)), rest @ Vector((0, 0, 0.031)), rest @ Vector((0.009, 0, 0.026))], [0.0015] * 3, brass, 5))
    # On the board of the window: a jug, to the side, where it hides nothing.
    parts.append(lathe([(0.035, 0), (0.052, 0.02), (0.056, 0.06), (0.043, 0.105), (0.034, 0.125), (0.041, 0.15), (0.036, 0.15), (0.029, 0.125), (0.037, 0.1), (0.045, 0.05)], (0.44, -WALL - 0.02, SILL + 0.004), rimmed, 24))

    # The sink beside the window, with what was washed up this morning.
    grey = plain("#B7AE9C", 0.75, name="stone", edge=0.01)
    sx = 1.38
    put((1.1, 0.06, 0.2), (sx, -WALL - 0.03, 0.80), grey)
    put((1.1, 0.07, 0.2), (sx, -WALL - 0.50, 0.80), grey)
    for x in (sx - 0.52, sx + 0.52):
        put((0.07, 0.45, 0.2), (x, -WALL - 0.26, 0.80), grey)
    put((1.0, 0.45, 0.04), (sx, -WALL - 0.26, 0.72), grey)
    put((1.06, 0.03, 0.66), (sx, -WALL - 0.47, 0.35), blue)
    for x in (-0.26, 0.26):
        put((0.46, 0.012, 0.56), (sx + x, -WALL - 0.49, 0.36), blue, bevel=0.004)
    parts.append(tube([(sx, -WALL, 1.10), (sx, -WALL - 0.10, 1.12), (sx, -WALL - 0.19, 1.12), (sx, -WALL - 0.21, 1.06)], [0.013, 0.013, 0.012, 0.011], brass, 10))
    parts.append(tube([(sx - 0.035, -WALL - 0.06, 1.16), (sx + 0.035, -WALL - 0.06, 1.16)], [0.007, 0.007], brass, 8))
    parts.append(tube([(sx, -WALL - 0.06, 1.11), (sx, -WALL - 0.06, 1.16)], [0.008, 0.008], brass, 8))
    for i in range(7):
        for j in range(3):
            put((0.148, 0.008, 0.148), (0.83 + 0.15 * i, -WALL - 0.012, 1.09 + 0.15 * j), plain(random.choice(["#EFE9DA", "#E9E1CC", "#F2EDE0"]), 0.3, name="tile", edge=0.003))
    for z, mat in ((1.72, oak), (2.02, oak)):
        put((1.12, 0.17, 0.022), (sx, -WALL - 0.085, z), mat, bevel=0.003)
    for i in range(4):
        r = (0.032, 0.04, 0.036, 0.03)[i]
        tall = (0.12, 0.09, 0.14, 0.1)[i]
        jar = plain(("#C9A05A", "#9C4A2C", "#D9CDAF", "#6E7F52")[i], 0.35, name="jar")
        parts.append(lathe([(r, 0), (r, tall * 0.8), (r * 0.8, tall * 0.9), (r * 0.85, tall)], (sx - 0.42 + 0.13 * i, -WALL - 0.085, 1.731), jar, 14))
    for i in range(3):
        parts += cup((sx + 0.16 + 0.13 * i, -WALL - 0.085, 1.731), rimmed if i == 1 else glaze, 1.05, saucer=False)
    for i in range(5):
        plate = lathe([(0.05, 0), (0.105, 0.012), (0.108, 0.016), (0.05, 0.006)], (sx - 0.36 + 0.17 * i, -WALL - 0.045, 2.142), glaze if i % 2 else rimmed, 26, Matrix.Rotation(math.radians(80), 3, "X"))
        parts.append(plate)

    # What is behind her: the dresser, the stove with its kettle, the door to the hall.
    put((0.46, 1.0, 0.9), (x0 + 0.24, -1.45, 0.45), blue)
    put((0.52, 1.08, 0.035), (x0 + 0.26, -1.45, 0.917), oak, bevel=0.004)
    for j in (-0.25, 0.25):
        put((0.012, 0.42, 0.62), (x0 + 0.475, -1.45 + j, 0.38), blue, bevel=0.004)
        put((0.012, 0.42, 0.13), (x0 + 0.475, -1.45 + j, 0.79), blue, bevel=0.004)
        parts.append(lathe([(0.008, 0), (0.015, 0.012), (0.012, 0.022)], (x0 + 0.48, -1.45 + j, 0.79), brass, 10, Matrix.Rotation(math.pi / 2, 3, "Y")))
    for z in (1.35, 1.72):
        put((0.2, 1.0, 0.02), (x0 + 0.1, -1.45, z), oak)
        for i in range(5):
            parts.append(lathe([(0.05, 0), (0.09, 0.012), (0.093, 0.016), (0.05, 0.006)], (x0 + 0.05, -1.85 + 0.2 * i, z + 0.105), rimmed if (i + int(z * 10)) % 3 == 0 else glaze, 22, Matrix.Rotation(math.radians(78), 3, "Y")))
    parts.append(lathe([(0.06, 0), (0.1, 0.02), (0.125, 0.06), (0.12, 0.065), (0.09, 0.025), (0.01, 0.012)], (x0 + 0.27, -1.3, 0.935), glaze, 26))
    for i in range(3):
        parts.append(lathe([(0.0, -0.036), (0.03, -0.022), (0.038, 0.0), (0.03, 0.024), (0.004, 0.034)], (x0 + 0.27 + 0.035 * math.cos(i * 2.1), -1.3 + 0.035 * math.sin(i * 2.1), 1.0), plain("#C98F2E", 0.6, name="onion"), 12))
    put((0.72, 0.56, 0.86), (1.55, back + 0.29, 0.43), white, bevel=0.02)
    put((0.74, 0.58, 0.03), (1.55, back + 0.29, 0.875), iron)
    put((0.5, 0.02, 0.36), (1.55, back + 0.58, 0.40), white, bevel=0.008)
    parts.append(tube([(1.34, back + 0.61, 0.62), (1.76, back + 0.61, 0.62)], [0.009, 0.009], brass, 8))
    parts.append(lathe([(0.09, 0), (0.105, 0.03), (0.095, 0.1), (0.05, 0.14), (0.045, 0.15), (0.012, 0.165), (0.014, 0.185)], (1.42, back + 0.27, 0.89), rimmed, 22))
    parts.append(tube([(1.50, back + 0.27, 0.94), (1.55, back + 0.27, 0.98), (1.575, back + 0.27, 1.03)], [0.018, 0.013, 0.01], rimmed, 8))
    parts.append(tube([(1.42 + 0.085 * math.cos(a), back + 0.27, 1.0 + 0.13 * math.sin(a)) for a in np.linspace(0.35, math.pi - 0.35, 9)], [0.006] * 9, iron, 6))
    put((0.92, 0.03, 2.05), (-0.35, back + 0.015, 1.025), blue)
    for dz, tall in ((0.55, 0.75), (1.5, 0.85)):
        for dx in (-0.2, 0.2):
            put((0.32, 0.015, tall), (-0.35 + dx, back + 0.036, dz), blue, bevel=0.004)
    for x in (-0.85, 0.15):
        put((0.08, 0.05, 2.1), (x, back + 0.02, 1.05), pale)
    put((1.08, 0.05, 0.08), (-0.35, back + 0.02, 2.13), pale)
    # The lamp over the table, of green enamel.
    parts.append(tube([(0.62, -0.95, high), (0.62, -0.95, 2.12)], [0.004, 0.004], iron, 5))
    shade_ = plain("#4E6B58", 0.4, name="shade")
    parts.append(lathe([(0.02, 0.13), (0.03, 0.10), (0.15, 0.015), (0.155, 0.0), (0.147, 0.003), (0.028, 0.09), (0.004, 0.12)][::-1], (0.62, -0.95, 1.99), shade_, 28))
    glow = Paint("bulb")
    glow.out.inputs["Emission Color"].default_value = linear("#FFD9A0")
    glow.out.inputs["Emission Strength"].default_value = 6
    parts.append(lathe([(0.004, -0.045), (0.024, -0.03), (0.03, -0.008), (0.012, 0.03)], (0.62, -0.95, 2.03), glow.done("#FFE6BE", 0.4), 14))
    return parts


def importance(middle, normal):
    """What lies before her eyes gets most of the picture, and what is behind her very little."""
    way = middle - EYES
    far = max(way.length, 0.35)
    if normal.dot(-way) < 0 and abs(middle.x) < 1.9:
        return 0.06
    ahead = way.y / far
    return min(1.0, 0.75 / far) * (1.0 if ahead > 0.3 else 0.62 if ahead > -0.1 else 0.36)


def calmed(light):
    """The light without its grain, but with the edges of its shadows."""
    size = np.arange(-1, 2)
    around = np.stack([np.roll(light, (y, x), (0, 1)) for y in size for x in size])
    # A single spark is never brighter than most of what is next to it.
    now = np.minimum(light, np.sort(around, 0)[6] * 1.05)
    for step, strict in ((1, 0.5), (2, 0.3), (1, 0.2)):
        total, weight = np.zeros_like(now), 0
        level = now.sum(-1, keepdims=True)
        for dy in range(-2, 3):
            for dx in range(-2, 3):
                there = np.roll(now, (dy * step, dx * step), (0, 1))
                other = there.sum(-1, keepdims=True)
                near = np.exp(-(dx * dx + dy * dy) / 3.0 - ((other - level) / (strict * (level + 0.03))) ** 2)
                total += there * near
                weight = weight + near
        now = total / weight
    return now


def twice(px):
    """Twice as large, with no steps in it."""
    h, w = px.shape[:2]
    px = np.stack([px * 0.75 + np.roll(px, 1, 0) * 0.25, px * 0.75 + np.roll(px, -1, 0) * 0.25], 1).reshape(2 * h, w, 3)
    px = np.stack([px * 0.75 + np.roll(px, 1, 1) * 0.25, px * 0.75 + np.roll(px, -1, 1) * 0.25], 2).reshape(2 * h, 2 * w, 3)
    return px


def kitchen():
    random.seed(12)
    clear()
    scene = bpy.context.scene
    room = join(kitchen_parts(), "kitchen")
    cloth = linen("#F4EAD2", 0.55)
    swing = []
    # Both end just over the board, or it would come through their folds. One hangs still. The other has the wind in it, and is a node of its own that hangs from its rod.
    swing.append(drape(-HALF - 0.29, -HALF + 0.08, SILL + 0.012, TOP + 0.075, -WALL - 0.075, cloth, 5, 0.022, thick=0.002, seed=3))
    swing.append(drape(HALF - 0.09, HALF + 0.27, SILL + 0.012, TOP + 0.075, -WALL - 0.075, cloth, 5, 0.022, hem=-0.05, thick=0.002, seed=5))
    for name, ob in zip(("curtain_left", "curtain_right"), swing):
        ob.name = ob.data.name = name
        kinds = ob.data.attributes.new("part", "INT", "FACE")
        kinds.data.foreach_set("value", [1 if name.endswith("left") else 2] * len(ob.data.polygons))
    ob = join([room, *swing], "kitchen")
    pixels = 512 if DRAFT else 2048
    unwrap(ob, pixels, False, importance)

    # An evening in June outside, and one lamp inside.
    scene.world = bpy.data.worlds.new("w")
    scene.world.use_nodes = True
    air = next(n for n in scene.world.node_tree.nodes if n.type == "BACKGROUND")
    air.inputs[0].default_value, air.inputs[1].default_value = linear("#C3C6DC"), 1.7
    lamp("AREA", (-1.4, 3.2, 2.6), 170, "#FFD9B4", 2.2, (0.2, -0.6, 0.9))
    lamp("AREA", (0.0, 2.2, 0.0), 14, "#9DB37A", 3.0, (0, 0, 2.2))
    lamp("POINT", (0.62, -0.95, 1.955), 20, "#FFDDB2", 0.03)
    scene.cycles.max_bounces = 5
    scene.cycles.sample_clamp_indirect = 1.5
    scene.cycles.caustics_reflective = scene.cycles.caustics_refractive = False
    bake_ = scene.render.bake
    bake_.margin = 6 if not DRAFT else 3

    def take(size, samples, **what):
        image = bpy.data.images.new("bake", size, size, float_buffer=True, is_data=True)
        for mat in ob.data.materials:
            n = mat.node_tree.nodes.new("ShaderNodeTexImage")
            n.image = image
            mat.node_tree.nodes.active = n
        for k, v in what.items():
            setattr(bake_, k, v)
        scene.cycles.samples = samples
        bpy.ops.object.bake(type="DIFFUSE")
        px = np.empty(size * size * 4, np.float32)
        image.pixels.foreach_get(px)
        return px.reshape(size, size, 4)[..., :3]

    colour = take(pixels, 6, use_pass_direct=False, use_pass_indirect=False, use_pass_color=True)
    light = take(pixels // 2, 24 if DRAFT else 300, use_pass_direct=True, use_pass_indirect=True, use_pass_color=False)
    light = twice(calmed(light))
    write(shown(colour * light * 1.05)[::-1], "kitchen.jpg", 90)

    # The game paints it with that picture, just as it is. In the model there is only its shape.
    part = [d.value for d in ob.data.attributes["part"].data]
    plain_ = plain("#FFFFFF")
    left = part_of(ob, part, 1, "curtain_left", (-HALF - 0.1, -WALL - 0.075, TOP + 0.09), plain_)
    right = part_of(ob, part, 2, "curtain_right", (HALF + 0.1, -WALL - 0.075, TOP + 0.09), plain_)
    rest = part_of(ob, part, 0, "room", (0, 0, 0), plain_)
    export([rest, left, right], os.path.join(OUT, "kitchen.glb"))


def part_of(ob, part, wanted, name, hinge, mat):
    """A copy of the faces of [ob] whose [part] is the [wanted] one, turning about [hinge]."""
    twin_ = ob.copy()
    twin_.data = ob.data.copy()
    twin_.name = twin_.data.name = name
    bpy.context.collection.objects.link(twin_)
    bm = bmesh.new()
    bm.from_mesh(twin_.data)
    bm.faces.ensure_lookup_table()
    bmesh.ops.delete(bm, geom=[bm.faces[i] for i, p in enumerate(part) if p != wanted], context="FACES")
    bm.to_mesh(twin_.data)
    bm.free()
    twin_.data.materials.clear()
    twin_.data.materials.append(mat)
    twin_.data.polygons.foreach_set("material_index", [0] * len(twin_.data.polygons))
    twin_.data.transform(Matrix.Translation(-Vector(hinge)))
    twin_.location = hinge
    return twin_


# ---------------------------------------------------------------- what grows there


# From the bed: her eyes at the table, and those of the player in the garden.
WHO_LOOKS = [Vector((0.06, -1.65, 1.2)), Vector((0.55, 2.8, 1.6))]


def hides(base, tip, fruits):
    """Whether a leaf from [base] to [tip] hangs before one of the [fruits], for somebody who looks."""
    for eye in WHO_LOOKS:
        for f in fruits:
            to = Vector(f) - eye
            for k in (0.4, 0.7, 1.0, 1.25):
                at = base.lerp(tip, k) - eye
                t = at.dot(to) / to.length_squared
                if 0 < t < 1.0 and (at - to * t).length < 0.125:
                    return True
    return False


def vine(p, x, y, ground, tall, seed, whorls=11, fruits=()):
    """One tomato that has seen too little sun: long, thin, and with fewer leaves than it would like."""
    r = random.Random(seed)
    p.stem([(x + 0.012, y, ground - 0.05), (x + 0.02, y + 0.02, ground + tall + 0.12)], [0.010, 0.008], "straw", 0.6)
    a0 = r.uniform(0, 6)
    spine = [Vector((x + 0.03 * t * t * math.cos(a0) + 0.012 * math.sin(5 * t), y + 0.03 * t * t * math.sin(a0), ground + tall * t)) for t in np.linspace(0, 1, 7)]
    p.stem(spine, [0.013, 0.012, 0.010, 0.009, 0.007, 0.005, 0.003], "stem", 0.55)
    for i in range(whorls):
        t = 0.16 + 0.84 * i / (whorls - 1)
        base = spine[0].lerp(spine[-1], t)
        a = a0 + i * 2.4
        long = 0.30 * (1 - 0.45 * t)
        turns = [a + k * 0.45 * s for k in range(8) for s in (1, -1)]
        free = [b for b in turns if not hides(base, base + plants.flat(b, 0.28).normalized() * long, fruits)]
        if not free:
            continue
        out = plants.flat(free[0], 0.28)
        tip = base + out.normalized() * long + Vector((0, 0, -0.045))
        p.stem([base, base.lerp(tip, 0.5) + Vector((0, 0, 0.03)), tip], [0.006, 0.005, 0.003], "stem", 0.5, 4)
        light = 0.28 + 0.55 * t
        for k in (0.42, 0.72):
            at = base.lerp(tip, k)
            cross = out.cross(Vector((0, 0, 1))).normalized()
            for s in (-1, 1):
                p.leaf(at, cross * s + out * 0.6, (0, 0, 1), long * 0.62, long * 0.46, "tomato", light + r.uniform(-0.1, 0.1), 0.45, 0.16, 3, frill=0.015, lobes=0.12)
        p.leaf(tip, out, (0, 0, 1), long * 0.8, long * 0.6, "tomato", light + 0.1, 0.45, 0.16, 5, frill=0.015, lobes=0.14)
    return spine


def fruit(name, at, r, green):
    """One tomato, which the game paints as red as it is by now, on a stalk of its own."""
    v, f, rings, sides = [], [], 9, 14
    for i in range(rings + 1):
        t = math.pi * i / rings
        for s in range(sides):
            a = 2 * math.pi * s / sides
            wide = math.sin(t) * (1 + 0.035 * math.cos(5 * a))
            # Flat, and drawn in where it hangs.
            dip = 0.20 * math.exp(-((t / 0.42) ** 2)) + 0.05 * math.exp(-(((math.pi - t) / 0.3) ** 2)) * -1
            v.append((r * wide * math.cos(a), r * wide * math.sin(a), r * (0.84 * math.cos(t) - dip)))
    for i in range(rings):
        for s in range(sides):
            f.append((i * sides + s, (i + 1) * sides + s, (i + 1) * sides + (s + 1) % sides, i * sides + (s + 1) % sides))
    ob = solid(v, f, green, smooth=True)
    m = ob.modifiers.new("t", "TRIANGULATE")
    apply(ob)
    ob.name = ob.data.name = name
    ob.location = at
    return ob


def hang(p, base, at, r):
    """The stalk from the stem at [base] to the fruit at [at], and the green star on top of it."""
    top = Vector(at) + Vector((0, 0, r * 0.66))
    p.stem([base, base.lerp(top, 0.6) + Vector((0, 0, 0.035)), top], [0.006, 0.005, 0.004], "stem", 0.55, 5)
    for q in range(5):
        p.star(top - Vector((0, 0, 0.002)), plants.flat(q * 1.257 + 0.3, 0.1), r * 0.95, r * 0.36, "stem", 0.7)


# Where the four hang, in the bed: between the garden and the window, and high enough to be seen over its sill.
FOUR = [(-0.47, 0.04, 0.96, 0.052), (-0.16, 0.10, 0.84, 0.057), (0.20, 0.0, 0.99, 0.051), (0.49, 0.08, 0.87, 0.055)]


def four():
    random.seed("four")
    clear()
    p = plants.bedding()
    green = plain("#6F8F3A", 0.35)
    fruits = []
    for i, (x, y, z, r) in enumerate(FOUR):
        spine = vine(p, x + (0.13 if i % 2 else -0.13) * (-1 if i > 1 else 1), y - 0.02, plants.GROUND, 0.86 + 0.05 * (i % 3), 40 + i, fruits=[f[:3] for f in FOUR])
        near = min(spine, key=lambda s: abs(s.z - z - 0.06))
        hang(p, near, (x, y, z), r)
        fruits.append(fruit(f"red_{i + 1}", (x, y, z), r, green))
    export([p.done("plants", plants.foliage_picture(), 0.8), *fruits], os.path.join(OUT, "tomato_four.glb"))


def pot():
    """One of them in a pot, to be put where somebody will see it."""
    random.seed("pot")
    clear()
    p = plants.Plant()
    r, green = 0.13, plain("#6F8F3A", 0.35)
    # Turned out and round at the rim, dark earth in it.
    shape = lathe([(r * 0.66, 0), (r * 0.92, 0.19), (r * 1.0, 0.192), (r * 1.02, 0.235), (r * 0.9, 0.237), (r * 0.86, 0.2), (0.004, 0.2)], (0, 0, 0), clay(), 20)
    earth_ = lathe([(r * 0.88, 0.196), (r * 0.5, 0.206), (0.004, 0.209)], (0, 0, 0), soil(), 14)
    body = bake(join([shape, earth_], "pot"), 512, samples=32, shade=0.7, reach=0.3)
    spine = vine(p, 0, 0, 0.2, 0.62, 71, whorls=8)
    x, y, z, size = 0.085, 0.06, 0.60, 0.046
    hang(p, min(spine, key=lambda s: abs(s.z - z - 0.06)), (x, y, z), size)
    export([body, p.done("plants", plants.foliage_picture(), 0.8), fruit("red_1", (x, y, z), size, green)], os.path.join(OUT, "tomato_pot.glb"))


ALL = {"curtain": curtain, "people": people, "air": air, "light": light, "kitchen": kitchen, "plants": four, "pot": pot}

if __name__ == "__main__":
    for name in sys.argv[1:] or ALL:
        ALL[name]()
