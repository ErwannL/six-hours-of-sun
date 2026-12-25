"""Reads the finished models: python3 check.py. Counts triangles, measures sizes, and looks for faces that would flicker."""
import json
import os
import struct
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
MODELS = os.path.join(HERE, "../app/src/main/assets/models")
KIND = {5123: np.uint16, 5125: np.uint32, 5126: np.float32}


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


if __name__ == "__main__":
    total = 0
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
        size = " ".join(f"{a:.2f}..{b:.2f}" for a, b in zip(low, high))
        names = ", ".join(f"{n} {len(t)}" for n, t in found)
        print(f"{file:22} {os.path.getsize(path) // 1024:5} KB  {sum(len(t) for _, t in found):6} ({names})  {size}{note}")
    print(f"all {total / 1e6:.1f} MB")
