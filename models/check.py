"""Reads the finished models: python3 check.py. Counts triangles, measures sizes, looks for faces that would
flicker, and compares the shadow of each model with the shadow that the rules in core/Garden.kt give it."""
import io
import json
import os
import struct
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
MODELS = os.path.join(HERE, "../app/src/main/assets/models")
KIND = {5123: np.uint16, 5125: np.uint32, 5126: np.float32}


# What the rules think stands there: width, height, depth.
RULES = {"house_toulon": (6, 4.5, 2.5), "house_edinburgh": (6, 4.5, 2.5), "house_melbourne": (6, 4.5, 2.5), "shed": (2, 2.4, 1.5), "fence": (4, 1.8, 0.25)}


def parts(path):
    """(name, corners of every triangle in garden metres: x, height, z)."""
    raw = open(path, "rb").read()
    n = struct.unpack_from("<I", raw, 12)[0]
    tree, data = json.loads(raw[20 : 20 + n]), raw[28 + n :]

    def read(i, width):
        a = tree["accessors"][i]
        at = tree["bufferViews"][a["bufferView"]]["byteOffset"]
        return np.frombuffer(data, KIND[a["componentType"]], a["count"] * width, at)

    for node in tree["nodes"]:
        if "mesh" in node:
            for p in tree["meshes"][node["mesh"]]["primitives"]:
                v = read(p["attributes"]["POSITION"], 3).reshape(-1, 3) + np.array(node.get("translation", (0, 0, 0)))
                yield node["name"], v[read(p["indices"], 1).reshape(-1, 3)]


def flicker(tris, near=0.002):
    """Area of faces that lie on top of each other, looking the same way: both want the same pixels."""
    cross = np.cross(tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0])
    size = np.linalg.norm(cross, axis=1)
    big = size > 2e-4
    tris, size, normal = tris[big], size[big], cross[big] / size[big, None]
    far = (normal * tris[:, 0]).sum(1)
    low, high = tris.min(1) - near, tris.max(1) + near
    area, worst = 0.0, []
    for i in range(len(tris)):
        twin = (normal @ normal[i] > 0.9995) & (abs(far - far[i]) < near) & (low < high[i]).all(1) & (high > low[i]).all(1)
        twin[: i + 1] = False
        for j in np.flatnonzero(twin):
            u = np.random.default_rng(1).random((40, 2))
            u = np.where(u.sum(1, keepdims=True) > 1, 1 - u, u)
            p = tris[i, 0] + u[:, :1] * (tris[i, 1] - tris[i, 0]) + u[:, 1:] * (tris[i, 2] - tris[i, 0])
            inside = np.ones(40, bool)
            for k in range(3):
                a, b = tris[j, k], tris[j, (k + 1) % 3]
                inside &= np.cross(b - a, p - a) @ normal[j] > 1e-7
            hit = inside.mean() * size[i] / 2
            if hit > 1e-4:
                area += hit
                worst.append((round(float(hit), 3), *p[inside][0].round(2).tolist(), *normal[i].round(1).tolist()))
    return area, sorted(worst)[::-1][:6]


def block(w, h, d):
    v = np.array([(x * w / 2, y * h, z * d / 2) for x in (-1, 1) for y in (0, 1) for z in (-1, 1)])
    return v[[(0, 1, 3), (0, 3, 2), (4, 6, 7), (4, 7, 5), (0, 4, 5), (0, 5, 1), (2, 3, 7), (2, 7, 6), (0, 2, 6), (0, 6, 4), (1, 5, 7), (1, 7, 3)]]


def crown():
    """The tree of the rules: a ball of 1.5 m around a point 3.5 m up, on a trunk 0.3 m wide."""
    a, b = np.meshgrid(np.linspace(0, np.pi, 19), np.linspace(0, 2 * np.pi, 37), indexing="ij")
    v = np.stack([np.sin(a) * np.cos(b), np.cos(a), np.sin(a) * np.sin(b)], -1) * 1.5 + (0, 3.5, 0)
    quads = [(v[i, j], v[i + 1, j], v[i + 1, j + 1], v[i, j + 1]) for i in range(18) for j in range(36)]
    return np.concatenate([block(0.3, 3.5, 0.3), np.array([t for q in quads for t in (q[:3], (q[0], *q[2:]))])])


def shadow(tris, high, turn, size=900, metre=30):
    """The ground from above, white where the sun at [high] degrees up does not reach."""
    long = 1 / np.tan(np.radians(high))
    x = tris[..., 0] + tris[..., 1] * long * np.sin(np.radians(turn))
    z = tris[..., 2] + tris[..., 1] * long * np.cos(np.radians(turn))
    image = Image.new("1", (size, size))
    pen = ImageDraw.Draw(image)
    for t in np.stack([x, z], -1) * metre + size / 2:
        pen.polygon([tuple(p) for p in t], 1)
    return np.array(image)


def truth(tris, rule):
    """How much of the drawn shadow is in the wrong place, over suns from 20 to 65 degrees up."""
    wrong = []
    for high in (20, 35, 50, 65):
        for turn in range(0, 180, 30):
            a, b = shadow(tris, high, turn), shadow(rule, high, turn)
            wrong.append((a != b).sum() / b.sum())
    return f"  shadow wrong by {np.mean(wrong) * 100:.0f} %, at worst {max(wrong) * 100:.0f} %"


def slits(tris, wide=2.9, top=4.1, dot=0.006):
    """Looks at a house from eye level, all around it: how many looks per thousand go through a crack in it.

    A picture taken towards the wall is a bundle of rays. Faces seen from behind are not drawn, just as in the game."""
    worst, where = 0, None
    for side in (-1, 1):
        for x in (-2.4, -1.1, 0.0, 1.1, 2.4):
            for eye_high, away in ((1.6, 1.0), (1.6, 3.0), (1.1, 1.6)):
                eye = np.array([x, eye_high, side * (1.25 + away)])
                facing = (np.cross(tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0]) * (eye - tris[:, 0])).sum(1) > 0
                t = tris[facing] - eye
                t = t[(t[..., 2] * -side > 0.05).all(1)]
                # Everything as it falls on the plane of the wall.
                flat = t[..., :2] * (away / (t[..., 2:] * -side)) + eye[:2]
                size = (int(2 * wide / dot), int(top / dot))
                image = Image.new("1", size)
                pen = ImageDraw.Draw(image)
                for f in (flat + (wide, -0.02)) / dot - 0.5:
                    pen.polygon([tuple(p) for p in f], 1)
                open_ = ~np.array(image)
                share = open_.mean() * 1000
                if share > worst:
                    j, i = np.argwhere(open_)[len(np.argwhere(open_)) // 2]
                    worst, where = share, (side, round(x, 1), "at", round(i * dot - wide, 2), round(j * dot + 0.02, 2))
    return worst, where


def sharpness(path, low=0.3, high=2.4):
    """For each node with a picture: dots to the metre between knee and lintel, for the blurriest tenth and the middle."""
    raw = open(path, "rb").read()
    n = struct.unpack_from("<I", raw, 12)[0]
    tree, data = json.loads(raw[20 : 20 + n]), raw[28 + n :]

    def read(i, width):
        a = tree["accessors"][i]
        at = tree["bufferViews"][a["bufferView"]]["byteOffset"]
        return np.frombuffer(data, KIND[a["componentType"]], a["count"] * width, at)

    def dots(texture):
        view = tree["bufferViews"][tree["images"][tree["textures"][texture["index"]]["source"]]["bufferView"]]
        return Image.open(io.BytesIO(data[view["byteOffset"] :][: view["byteLength"]])).size

    found, memory = {}, sum(np.prod(dots({"index": i})) for i in range(len(tree.get("textures", []))))
    for node in tree["nodes"]:
        for p in tree["meshes"][node["mesh"]]["primitives"] if "mesh" in node else ():
            look = tree["materials"][p["material"]]["pbrMetallicRoughness"].get("baseColorTexture")
            if not look:
                continue
            v, uv = read(p["attributes"]["POSITION"], 3).reshape(-1, 3), read(p["attributes"]["TEXCOORD_0"], 2).reshape(-1, 2) * dots(look)
            index = read(p["indices"], 1).reshape(-1, 3)
            a, b = v[index], uv[index]
            area = np.linalg.norm(np.cross(a[:, 1] - a[:, 0], a[:, 2] - a[:, 0]), axis=1)
            s, t = b[:, 1] - b[:, 0], b[:, 2] - b[:, 0]
            ink = np.abs(s[:, 0] * t[:, 1] - s[:, 1] * t[:, 0])
            normal_up = np.abs(np.cross(a[:, 1] - a[:, 0], a[:, 2] - a[:, 0])[:, 1]) / np.maximum(area, 1e-9)
            middle = a[..., 1].mean(1)
            use = (middle > low) & (middle < high) & (area > 0.002) & (normal_up < 0.7)
            density = np.sqrt(ink[use] / area[use])
            # What is hidden inside the house may be blurry.
            shown = density > 30
            if shown.any():
                order = np.argsort(density[shown])
                share = np.cumsum(area[use][shown][order]) / area[use][shown].sum()
                found[node["name"]] = [round(density[shown][order][np.searchsorted(share, q)]) for q in (0.1, 0.5)]
    return found, memory * 4 / 3 * 4 / 1e6


if __name__ == "__main__":
    total, broken = 0, []
    for file in sorted(os.listdir(MODELS)):
        path = os.path.join(MODELS, file)
        total += os.path.getsize(path)
        if not file.endswith(".glb") or (sys.argv[1:] and file[:-4] not in sys.argv[1:]):
            continue
        found = list(parts(path))
        every = np.concatenate([t for _, t in found]).reshape(-1, 3)
        low, high = every.min(0), every.max(0)
        note = ""
        for name, t in found:
            if name not in ("leaves", "plants", "vine", "lawn", "daisies"):
                area, where = flicker(t)
                if area > 0.002:
                    note += f"  FLICKER {name} {area:.3f} m2 near {where}"
        rule = crown() if file == "tree.glb" else block(*RULES[file[:-4]]) if file[:-4] in RULES else None
        if rule is not None:
            note += truth(np.concatenate([t for _, t in found]), rule)
        if file.startswith("house"):
            every_tri = np.concatenate([t for _, t in found])
            through, where = slits(every_tri)
            dots, memory = sharpness(path)
            note += f"  sky through {through:.2f} per thousand {where or ''}  dots per metre {dots}  pictures {memory:.0f} MB"
            if through:
                broken.append(f"{file}: the sky shows through the house, seen from {where}")
            if min(d[1] for k, d in dots.items() if k != "vine") < 350:
                broken.append(f"{file}: blurry at eye level, {dots}")
        size = " ".join(f"{a:.2f}..{b:.2f}" for a, b in zip(low, high))
        names = ", ".join(f"{n} {len(t)}" for n, t in found)
        print(f"{file:22} {os.path.getsize(path) // 1024:5} KB  {sum(len(t) for _, t in found):6} ({names})  {size}{note}")
    print(f"all {total / 1e6:.1f} MB")
    if broken:
        sys.exit("\n".join(broken))
