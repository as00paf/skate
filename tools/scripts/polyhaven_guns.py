#!/usr/bin/env python3
"""
Builds the FPS arena's two gun models from Poly Haven's "Service Pistol" and "Bolt Action Rifle 7.62" (CC0 1.0, by
Mateusz Sadek, credited in THIRD_PARTY_NOTICES.md). Each download is a display set of loose parts: this keeps one
assembled gun, turns its barrel to +Z (the engine's forward), merges it into one mesh and shrinks its textures.

Needs python3 and Pillow, and the 1k glTF of each model from https://polyhaven.com, unzipped to <folder>/<slug>/:

    python3 -I tools/scripts/polyhaven_guns.py <folder> src/main/resources/templates/fps/models
"""
import io
import json
import os
import struct
import sys

from PIL import Image

TEXTURE_SIZE = 512
JPEG_QUALITY = 85
FLOAT, USHORT, UINT = 5126, 5123, 5125
WIDTHS = {"SCALAR": 1, "VEC2": 2, "VEC3": 3}
FORMATS = {FLOAT: "f", USHORT: "H", UINT: "I"}

# output file: (slug, parts kept, parts put back into the gun from beside it)
GUNS = {
    "Pistol.glb": (
        "service_pistol",
        ["service_pistol_pistol_a", "service_pistol_slide_a", "service_pistol_hammer_a", "service_pistol_trigger_a"],
        ["service_pistol_magazine_empty"],
    ),
    "Rifle.glb": (
        "bolt_action_rifle_7_62",
        ["bolt_action_rifle_7_62", "bolt_action_rifle_7_62_bolt_a", "bolt_action_rifle_7_62_bolt_b",
         "bolt_action_rifle_7_62_trigger"],
        [],
    ),
}


def read(gltf, data, index):
    accessor = gltf["accessors"][index]
    view = gltf["bufferViews"][accessor["bufferView"]]
    width = WIDTHS[accessor["type"]]
    start = view.get("byteOffset", 0) + accessor.get("byteOffset", 0)
    values = struct.unpack_from("<%d%s" % (accessor["count"] * width, FORMATS[accessor["componentType"]]), data, start)
    return [values[i:i + width] for i in range(0, len(values), width)]


def barrel_forward(v):
    """The source's barrel points along +X: a quarter turn about Y brings it to +Z."""
    return -v[2], v[1], v[0]


def merge(gltf, data, kept, inserted):
    positions, normals, uvs, indices, materials = [], [], [], [], set()
    for node in gltf["nodes"]:
        if node["name"] not in kept + inserted:
            continue
        assert "rotation" not in node and "scale" not in node, node["name"]
        offset = (0.0, 0.0, 0.0) if node["name"] in inserted else node.get("translation", (0.0, 0.0, 0.0))
        for primitive in gltf["meshes"][node["mesh"]]["primitives"]:
            first = len(positions)
            attributes = primitive["attributes"]
            positions += [barrel_forward([a + b for a, b in zip(p, offset)])
                          for p in read(gltf, data, attributes["POSITION"])]
            normals += [barrel_forward(n) for n in read(gltf, data, attributes["NORMAL"])]
            uvs += read(gltf, data, attributes["TEXCOORD_0"])
            indices += [first + i[0] for i in read(gltf, data, primitive["indices"])]
            materials.add(primitive["material"])
    assert len(materials) == 1, materials
    return positions, normals, uvs, indices, gltf["materials"][materials.pop()]


def texture(folder, gltf, slot):
    image = gltf["images"][gltf["textures"][slot["index"]]["source"]]
    source = Image.open(os.path.join(folder, image["uri"])).convert("RGB")
    out = io.BytesIO()
    source.resize((TEXTURE_SIZE, TEXTURE_SIZE), Image.LANCZOS).save(out, "JPEG", quality=JPEG_QUALITY, optimize=True)
    return out.getvalue()


def build(folder, name, kept, inserted):
    with open(os.path.join(folder, name + ".gltf"), encoding="utf-8") as f:
        source = json.load(f)
    with open(os.path.join(folder, name + ".bin"), "rb") as f:
        data = f.read()
    positions, normals, uvs, indices, material = merge(source, data, kept, inserted)
    assert len(positions) <= 0xFFFF, len(positions)
    pbr = material["pbrMetallicRoughness"]
    blob, views = b"", []

    def view(chunk, target=None):
        nonlocal blob
        blob += b"\0" * (-len(blob) % 4)
        views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(chunk), **({"target": target} if target else {})})
        blob += chunk
        return len(views) - 1

    def floats(rows):
        return view(b"".join(struct.pack("<%df" % len(r), *r) for r in rows), 34962)

    accessors = [
        {"bufferView": floats(positions), "componentType": FLOAT, "count": len(positions), "type": "VEC3",
         "min": [min(p[i] for p in positions) for i in range(3)], "max": [max(p[i] for p in positions) for i in range(3)]},
        {"bufferView": floats(normals), "componentType": FLOAT, "count": len(normals), "type": "VEC3"},
        {"bufferView": floats(uvs), "componentType": FLOAT, "count": len(uvs), "type": "VEC2"},
        {"bufferView": view(struct.pack("<%dH" % len(indices), *indices), 34963), "componentType": USHORT,
         "count": len(indices), "type": "SCALAR"},
    ]
    slots = [pbr["baseColorTexture"], pbr["metallicRoughnessTexture"], material["normalTexture"]]
    images = [{"bufferView": view(texture(folder, source, s)), "mimeType": "image/jpeg"} for s in slots]
    root = {
        "asset": {"version": "2.0", "generator": "tools/scripts/polyhaven_guns.py",
                  "copyright": "CC0 1.0, Mateusz Sadek / Poly Haven, https://polyhaven.com/a/" + name},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0, "name": name}],
        "meshes": [{"name": name, "primitives": [
            {"attributes": {"POSITION": 0, "NORMAL": 1, "TEXCOORD_0": 2}, "indices": 3, "material": 0}]}],
        "materials": [{"name": name, "pbrMetallicRoughness": {
            "baseColorTexture": {"index": 0}, "metallicRoughnessTexture": {"index": 1}}, "normalTexture": {"index": 2}}],
        "textures": [{"sampler": 0, "source": i} for i in range(3)], "samplers": [{"magFilter": 9729, "minFilter": 9987}],
        "images": images, "accessors": accessors, "bufferViews": views,
    }
    blob += b"\0" * (-len(blob) % 4)
    root["buffers"] = [{"byteLength": len(blob)}]
    text = json.dumps(root, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    length = 12 + 8 + len(text) + 8 + len(blob)
    print(name, len(positions), "vertices", accessors[0]["min"], accessors[0]["max"], length, "bytes")
    return (struct.pack("<4sII", b"glTF", 2, length) + struct.pack("<I4s", len(text), b"JSON") + text +
            struct.pack("<I4s", len(blob), b"BIN\0") + blob)


def main():
    downloads, target = sys.argv[1:3]
    os.makedirs(target, exist_ok=True)
    for file, (slug, kept, inserted) in GUNS.items():
        with open(os.path.join(target, file), "wb") as out:
            out.write(build(os.path.join(downloads, slug), slug, kept, inserted))


if __name__ == "__main__":
    main()
