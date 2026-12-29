"""Makes the smaller twins of the models that stand on the table: python3 table.py [names]. build.py does it too.

The table shows a garden at 78 mm to the metre, from more than a metre away. There the headset never uses the finest
pictures of a model, but it unpacks them all before it shows anything. The twin in the folder `table` has the same
shape with pictures that are just fine enough for the table: the game starts with it, and loads the other later."""
import io
import json
import os
import struct
import sys

import numpy as np
from PIL import Image

MODELS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/assets/models")
TWINS = ["house_toulon", "house_edinburgh", "house_melbourne", "shed", "fence", "bed", "tree"] + [
    crop + mood for crop in ("tomato", "lettuce", "fern", "strawberry", "sunflower", "mint") for mood in ("", "_sad")
] + ["lettuce_dry", "strawberry_dry", "mint_dry"]
# Stands only on the table, so that it needs no twin.
ONLY_THERE = ["lawn"]

# Dots to the garden metre that are left at least: two to the millimetre on the table. The eye cannot tell more
# from 1.2 m away, with 40 dots to the degree. How rough and how bumpy something is may be coarser.
DOTS = 150
BUMPS = 75
# check.py wants 350 dots to the metre of the pictures of the houses. Their hidden faces have fewer, and would mislead.
HOUSE = 350 / 2048
# Leaves share a picture, and must not run into each other.
LEAVES = 256
KIND = {5123: np.uint16, 5125: np.uint32, 5126: np.float32}


def twin(path, out):
    raw = open(path, "rb").read()
    length = struct.unpack_from("<I", raw, 12)[0]
    tree, data = json.loads(raw[20 : 20 + length]), raw[28 + length :]
    views = tree["bufferViews"]

    def bytes_of(view):
        at = views[view].get("byteOffset", 0)
        return data[at : at + views[view]["byteLength"]]

    def read(i, width):
        a = tree["accessors"][i]
        return np.frombuffer(bytes_of(a["bufferView"]), KIND[a["componentType"]], a["count"] * width, a.get("byteOffset", 0)).reshape(-1, width)

    pictures = [Image.open(io.BytesIO(bytes_of(i["bufferView"]))).convert("RGB") for i in tree["images"]]
    # How far each picture may shrink: as far as the part that shows it largest allows.
    least, use = {}, {}
    for mesh in tree["meshes"]:
        for part in mesh["primitives"]:
            paint = tree["materials"][part["material"]] if "material" in part else {}
            look = paint.get("pbrMetallicRoughness", {})
            for kind, texture in (("colour", look.get("baseColorTexture")), ("rough", look.get("metallicRoughnessTexture")), ("normal", paint.get("normalTexture"))):
                if texture is None:
                    continue
                source = tree["textures"][texture["index"]]["source"]
                wide, high = pictures[source].size
                if tree["images"][source]["name"].startswith("house_"):
                    dots = HOUSE * wide
                else:
                    index = read(part["indices"], 1).reshape(-1, 3)
                    p, uv = read(part["attributes"]["POSITION"], 3)[index], read(part["attributes"]["TEXCOORD_0"], 2)[index]
                    area = np.linalg.norm(np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0]), axis=1)
                    a, b = uv[:, 1] - uv[:, 0], uv[:, 2] - uv[:, 0]
                    drawn = abs(a[:, 0] * b[:, 1] - a[:, 1] * b[:, 0]) * wide * high
                    big = area > 1e-9
                    dots = np.sqrt(np.median(np.repeat(drawn[big] / area[big], np.maximum(area[big] / area[big].max() * 200, 1).astype(int))))
                least[source] = min(least.get(source, 1e9), dots)
                use[source] = kind
    chunks, before, after = {}, 0, 0
    for i, picture in enumerate(pictures):
        wide, high = picture.size
        before += wide * high
        leaves = tree["images"][i]["name"] == "foliage"
        half = 1
        dots, wanted = least.get(i, 0), DOTS if use.get(i, "colour") == "colour" else BUMPS
        while dots / (2 * half) >= wanted and min(wide, high) // (2 * half) >= 16 and (not leaves or max(wide, high) // (2 * half) >= LEAVES):
            half *= 2
        after += wide * high // half**2
        if half == 1:
            continue
        dot = np.asarray(picture, np.float32).reshape(high // half, half, wide // half, half, 3).mean((1, 3))
        if use[i] == "normal":
            way = dot / 127.5 - 1
            dot = (way / np.linalg.norm(way, axis=2, keepdims=True) + 1) * 127.5
        small = io.BytesIO()
        Image.fromarray(np.clip(dot + 0.5, 0, 255).astype(np.uint8)).save(small, "JPEG", quality=92, subsampling=0)
        chunks[tree["images"][i]["bufferView"]] = small.getvalue()
        tree["images"][i]["mimeType"] = "image/jpeg"
    heap = bytearray()
    for i, view in enumerate(views):
        chunk = chunks.get(i) or bytes_of(i)
        heap.extend(b"\0" * (-len(heap) % 4))
        view.update(byteOffset=len(heap), byteLength=len(chunk))
        heap.extend(chunk)
    heap.extend(b"\0" * (-len(heap) % 4))
    tree["buffers"] = [{"byteLength": len(heap)}]
    text = json.dumps(tree, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(out, "wb") as file:
        file.write(struct.pack("<4sIIII", b"glTF", 2, 28 + len(text) + len(heap), len(text), 0x4E4F534A) + text)
        file.write(struct.pack("<II", len(heap), 0x004E4942) + bytes(heap))
    print(f"{os.path.basename(path)}: {before / 1e6:.2f} million dots, {after / 1e6:.2f} on the table", [p.size for p in pictures], flush=True)


def twins(names):
    os.makedirs(os.path.join(MODELS, "table"), exist_ok=True)
    for name in names:
        file = os.path.join(MODELS, name + ".glb")
        if name in TWINS:
            twin(file, os.path.join(MODELS, "table", name + ".glb"))
        elif name in ONLY_THERE:
            twin(file, file)


if __name__ == "__main__":
    twins(sys.argv[1:] or TWINS + ONLY_THERE)
