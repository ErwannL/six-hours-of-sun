#!/usr/bin/env python3
"""Puts all plants into one file, plants.glb: python3 tools/pack_plants.py, after models/build.py has made a plant.

Every plant brings its own copy of the same picture of leaves, and unpacking pictures is most of what loading costs.
In one file they share a single one. Nothing about the plants themselves changes. ModelsTest tells when this file is old."""
import hashlib
import json
import struct
from pathlib import Path

MODELS = Path(__file__).resolve().parent.parent / "app/src/main/assets/models"
CROPS = ["tomato", "lettuce", "fern", "strawberry", "sunflower", "mint"]


def read(name):
    raw = (MODELS / f"{name}.glb").read_bytes()
    size = struct.unpack_from("<I", raw, 12)[0]
    return json.loads(raw[20 : 20 + size]), raw[28 + size :]


def main():
    out = {"asset": {"version": "2.0", "generator": "tools/pack_plants.py"}, "scene": 0, "scenes": [{"name": "Scene", "nodes": []}]}
    for key in ("nodes", "meshes", "materials", "textures", "images", "samplers", "accessors", "bufferViews"):
        out[key] = []
    data = bytearray()
    known = {}

    def view(tree, blob, index):
        old = dict(tree["bufferViews"][index])
        start = old.get("byteOffset", 0)
        piece = blob[start : start + old["byteLength"]]
        data.extend(b"\0" * (-len(data) % 4))
        old["byteOffset"] = len(data)
        data.extend(piece)
        out["bufferViews"].append(old)
        return len(out["bufferViews"]) - 1

    def material(tree, blob, index):
        """The same material on the same pictures is there only once."""
        found = json.loads(json.dumps(tree["materials"][index]))
        paint = found["pbrMetallicRoughness"]
        assert set(paint) <= {"baseColorTexture", "metallicFactor", "roughnessFactor"} and "normalTexture" not in found
        texture = tree["textures"][paint["baseColorTexture"]["index"]]
        image = dict(tree["images"][texture["source"]])
        at = tree["bufferViews"][image["bufferView"]]
        picture = blob[at.get("byteOffset", 0) :][: at["byteLength"]]
        look = hashlib.sha256(picture).hexdigest()
        if look not in known:
            image["bufferView"] = view(tree, blob, image["bufferView"])
            out["images"].append(image)
            out["samplers"].append(tree["samplers"][texture["sampler"]])
            out["textures"].append({"sampler": len(out["samplers"]) - 1, "source": len(out["images"]) - 1})
            known[look] = len(out["textures"]) - 1
        paint["baseColorTexture"]["index"] = known[look]
        found.pop("name", None)
        same = json.dumps(found, sort_keys=True)
        if same not in known:
            out["materials"].append({"name": f"plants{len(out['materials'])}", **found})
            known[same] = len(out["materials"]) - 1
        return known[same]

    for name in [crop + mood for crop in CROPS for mood in ("", "_sad")]:
        tree, blob = read(name)
        (node,) = [n for n in tree["nodes"] if "mesh" in n]
        mesh = json.loads(json.dumps(tree["meshes"][node["mesh"]]))
        for part in mesh["primitives"]:

            def accessor(index):
                old = dict(tree["accessors"][index])
                old["bufferView"] = view(tree, blob, old["bufferView"])
                out["accessors"].append(old)
                return len(out["accessors"]) - 1

            part["attributes"] = {k: accessor(v) for k, v in part["attributes"].items()}
            part["indices"] = accessor(part["indices"])
            part["material"] = material(tree, blob, part["material"])
        out["meshes"].append({**mesh, "name": name})
        out["scenes"][0]["nodes"].append(len(out["nodes"]))
        out["nodes"].append({**node, "name": name, "mesh": len(out["meshes"]) - 1})

    data.extend(b"\0" * (-len(data) % 4))
    out["buffers"] = [{"byteLength": len(data)}]
    head = json.dumps(out, separators=(",", ":")).encode()
    head += b" " * (-len(head) % 4)
    whole = 12 + 8 + len(head) + 8 + len(data)
    raw = struct.pack("<4sII", b"glTF", 2, whole) + struct.pack("<I4s", len(head), b"JSON") + head
    raw += struct.pack("<I4s", len(data), b"BIN\0") + data
    (MODELS / "plants.glb").write_bytes(raw)
    print(f"plants.glb: {len(raw) // 1024} KB, {len(out['images'])} picture(s), {len(out['materials'])} material(s)")


if __name__ == "__main__":
    main()
