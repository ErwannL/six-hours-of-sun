"""The player, of whom nobody ever sees more than a shadow: somebody in a straw hat who stands there, arms at the side.
Each arm is a part of its own: it goes when the headset sees the real one, and pieces of arm.glb take its place (OwnHands.kt).

The game hides the body and keeps its shadow (OwnShadow.kt), so it has no colours, and only its outline counts: from the
front, from the side, and from above, which is how the sun of noon draws it. True size, for eyes 1.60 m over the ground.
The player looks south, to -y. python3 player.py [picture.png] also draws the shadow for three suns."""
import math
import os
import sys

import bpy

from kit import *

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/assets/models")


def limb(rings, mat, sides=10):
    """A closed skin over [rings] of (x, y, z, half its width, half its depth), from the bottom to the top."""
    v = [(x + w * math.cos(2 * math.pi * s / sides), y + d * math.sin(2 * math.pi * s / sides), z) for x, y, z, w, d in rings for s in range(sides)]
    f = [(i * sides + s, i * sides + (s + 1) % sides, (i + 1) * sides + (s + 1) % sides, (i + 1) * sides + s) for i in range(len(rings) - 1) for s in range(sides)]
    top = (len(rings) - 1) * sides
    return solid(v, f + [tuple(range(top, top + sides)), tuple(reversed(range(sides)))], mat)


def player():
    mat = plain("#808080", name="shadow")
    made = [
        # A loose shirt over the hips, round shoulders, a short neck.
        limb([
            (0, 0.010, 0.74, 0.190, 0.120), (0, 0.010, 0.92, 0.196, 0.128), (0, 0.005, 1.10, 0.178, 0.120), (0, 0.005, 1.28, 0.212, 0.124),
            (0, 0.008, 1.38, 0.214, 0.106), (0, 0.010, 1.435, 0.150, 0.082), (0, 0.006, 1.47, 0.072, 0.066), (0, 0.000, 1.53, 0.060, 0.060),
        ], mat, 12),
        limb([(0, -0.010, 1.47, 0.045, 0.055), (0, -0.018, 1.52, 0.073, 0.090), (0, -0.010, 1.67, 0.082, 0.100)], mat, 8),
        # The hat: a wide brim that hangs a little, and a round crown.
        lathe([(0.262, 1.598), (0.264, 1.612), (0.175, 1.650), (0.108, 1.664), (0.106, 1.728), (0.086, 1.772), (0.045, 1.788)], (0, -0.004, 0), mat, 18),
    ]
    arms = []
    for s in (-1, 1):
        # Wide trousers, and heavy shoes that turn out a little.
        made.append(limb([(s * 0.118, 0.004, 0.05, 0.078, 0.086), (s * 0.114, 0.000, 0.46, 0.086, 0.092), (s * 0.098, 0.006, 0.84, 0.098, 0.112)], mat, 8))
        made.append(limb([(s * 0.135, -0.050, 0.000, 0.056, 0.140), (s * 0.133, -0.045, 0.060, 0.052, 0.130), (s * 0.122, -0.005, 0.120, 0.050, 0.080)], mat, 8))
        # The arms hang free, a little bent, in rolled sleeves: light falls between them and the shirt.
        arms.append(join([limb([
            (s * 0.290, -0.088, 0.715, 0.026, 0.036), (s * 0.297, -0.080, 0.770, 0.040, 0.050), (s * 0.298, -0.062, 0.850, 0.034, 0.038), (s * 0.292, -0.026, 1.020, 0.042, 0.046),
            (s * 0.286, -0.020, 1.040, 0.056, 0.060), (s * 0.246, 0.006, 1.280, 0.064, 0.068), (s * 0.190, 0.008, 1.395, 0.058, 0.060),
        ], mat, 8)], "arm_left" if s > 0 else "arm_right"))
    return [dressed(one) for one in [join(made, "body")] + arms]


def dressed(one):
    one.data.shade_smooth()
    # The game's reader expects a place in a picture for every corner, as all other models have it.
    one.data.uv_layers.new(name="UVMap")
    for place in one.data.uv_layers[0].data:
        place.uv = (0.5, 0.5)
    return one


def piece():
    """What an arm that moves is made of, a metre long and a metre thick: thinner where it ends. Nobody sees how few sides it has."""
    rings = [(0, 0, -0.5, 0.50, 0.50), (0, 0, 0.5, 0.40, 0.40)]
    return [dressed(join([limb(rings, plain("#808080", name="shadow"), 6)], "piece"))]


def look(path):
    """Three suns, the figure hidden: what the player sees at their feet."""
    from PIL import Image

    for part in ("body", "arm_left", "arm_right"):
        bpy.data.objects[part].visible_camera = False
    bpy.ops.mesh.primitive_plane_add(size=60)
    bpy.context.object.data.materials.append(plain("#7E9A55", rough=1.0))
    # A bed beside them, as high as its boards, and a wall in the north.
    box((1.5, 1.0, 0.22), (-1.6, 0.9, 0.11), plain("#8A6A48", rough=1.0))
    box((6, 0.2, 3), (0, 4.0, 1.5), plain("#E6D9BC", rough=1.0))
    scene = bpy.context.scene
    scene.world = bpy.data.worlds.new("sky")
    scene.world.use_nodes = True
    scene.world.node_tree.nodes["Background"].inputs[0].default_value = (0.55, 0.7, 1, 1)
    scene.world.node_tree.nodes["Background"].inputs[1].default_value = 0.5
    sun = bpy.data.objects.new("sun", bpy.data.lights.new("sun", "SUN"))
    sun.data.energy, sun.data.angle = 3.5, 0.01
    bpy.context.collection.objects.link(sun)
    eye = bpy.data.objects.new("eye", bpy.data.cameras.new("eye"))
    bpy.context.collection.objects.link(eye)
    eye.data.angle = math.radians(80)
    scene.camera = eye
    scene.render.resolution_x = scene.render.resolution_y = 480
    scene.cycles.samples = 8 if os.environ.get("DRAFT") else 32
    scene.view_settings.view_transform = "Standard"
    shots = []
    # (height of the sun, where its shadow falls, from the north to the west), then where the eye is and looks.
    for high, side, at, to in (
        (62, 35, (0, -0.1, 1.6), (-0.4, 0.9, 0)),
        (32, 58, (0, -0.1, 1.6), (-1.0, 1.2, 0)),
        (24, 0, (0, -0.1, 1.6), (0, 3.9, 0.9)),
        (32, 58, (2.2, -4.5, 2.6), (-0.8, 0.9, 0.4)),
    ):
        way = Vector((-math.sin(math.radians(side)) * math.cos(math.radians(high)), math.cos(math.radians(side)) * math.cos(math.radians(high)), -math.sin(math.radians(high))))
        sun.rotation_euler = way.to_track_quat("-Z", "Y").to_euler()
        eye.location = at
        eye.rotation_euler = (Vector(to) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
        scene.render.filepath = path + ".part.png"
        bpy.ops.render.render(write_still=True)
        shots.append(Image.open(scene.render.filepath).convert("RGB").copy())
    os.remove(path + ".part.png")
    sheet = Image.new("RGB", (480 * len(shots), 480))
    for i, shot in enumerate(shots):
        sheet.paste(shot, (480 * i, 0))
    sheet.save(path)


if __name__ == "__main__":
    clear()
    export(player(), os.path.join(os.environ.get("TO", OUT), "player.glb"))
    export(piece(), os.path.join(os.environ.get("TO", OUT), "arm.glb"))
    bpy.ops.object.delete()
    if sys.argv[1:]:
        look(sys.argv[1])
