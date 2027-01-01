#!/usr/bin/env python3
"""
Builds the Racing template's models (src/main/resources/templates/racing/models/*.glb) from two CC0 1.0 packs by
Quaternius, credited in THIRD_PARTY_NOTICES.md: "Cars" and "Modular Streets". Each OBJ becomes one GLB with a flat
colour per material. The player's car is split into its body and its two front wheels, each wheel centred on its hub:
the pack joins the rear wheels in one mesh, so the template draws the front wheels at the rear too. The script prints
where the four hubs are and how large the wheels are, which RacingCar.kt repeats. The computer's cars are the player's
car in other colours (SportsCar_<Colour>.glb).

Needs python3 only, and the two downloads named in THIRD_PARTY_NOTICES.md, each unzipped to a folder of its own:

    python3 -I tools/scripts/quaternius_racing.py <cars folder> <streets folder> src/main/resources/templates/racing/models
"""
import json
import os
import struct
import sys

PLAYER = "SportsCar"
CARS = ["Taxi", "NormalCar1"]
STREETS = ["Street_Straight", "Street_Curve", "Streetlight_Single", "TrafficLight", "Sign_Triangle"]
PLAYER_PAINT = ("Orange", "DarkOrange")
RIVALS = {
    "Blue": (0.03, 0.14, 0.55),
    "Green": (0.05, 0.35, 0.08),
    "White": (0.75, 0.75, 0.75),
    "Purple": (0.28, 0.05, 0.45),
    "Red": (0.5, 0.02, 0.02),
}
WHEELS = ("FrontLeftWheel", "FrontRightWheel")
REAR = "BackWheels"

ROUGHNESS = {"Windows": 0.15, "Headlights": 0.3, "TailLights": 0.3, "Glass": 0.2, "Grey": 0.6, "Black": 0.8}
PAINT = {"Orange", "DarkOrange", "Yellow", "Blue", "White"}
GLOW = {"Headlights": 0.5, "TailLights": 0.4, "Light": 1.0}


def find(folder, name):
    for path, _, files in os.walk(folder):
        if name in files:
            return os.path.join(path, name)
    raise SystemExit("%s is not in %s" % (name, folder))


def colours(path):
    result, name = {}, None
    with open(path, encoding="utf-8") as file:
        for words in map(str.split, file):
            if words and words[0] == "newmtl":
                name = words[1]
            elif words and words[0] == "Kd":
                result[name] = [float(w) for w in words[1:4]]
    return result


def read(folder, model):
    """The OBJ's objects: {object: {material: [face, a list of (position, normal) corners]}}, and its colours."""
    path = find(folder, model + ".obj")
    positions, normals, objects = [], [], {}
    faces = material = None
    with open(path, encoding="utf-8") as file:
        for words in map(str.split, file):
            if not words:
                continue
            if words[0] == "v":
                positions.append(tuple(float(w) for w in words[1:4]))
            elif words[0] == "vn":
                normals.append(tuple(float(w) for w in words[1:4]))
            elif words[0] == "o":
                faces = objects.setdefault(words[1], {})
            elif words[0] == "usemtl":
                material = words[1]
            elif words[0] == "f":
                corners = [w.split("/") for w in words[1:]]
                faces.setdefault(material, []).append(
                    [(positions[int(c[0]) - 1], normals[int(c[2]) - 1]) for c in corners])
    return objects, colours(path[:-3] + "mtl")


def bounds(parts, keep=lambda p: True):
    points = [p for faces in parts.values() for face in faces for p, _ in face if keep(p)]
    return [min(p[k] for p in points) for k in range(3)], [max(p[k] for p in points) for k in range(3)]


def middle(box):
    return tuple((low + high) / 2 for low, high in zip(*box))


def material(name, colour, car):
    plain = name.split(".")[0]
    paint = car and plain in PAINT
    result = {
        "name": plain,
        "pbrMetallicRoughness": {
            "baseColorFactor": colour + [1.0],
            "metallicFactor": 0.0,
            "roughnessFactor": 0.35 if paint else ROUGHNESS.get(plain, 0.85),
        },
    }
    if plain in GLOW:
        result["emissiveFactor"] = [round(c * GLOW[plain], 4) for c in colour]
    return result


def write(path, name, parts, palette, origin=(0.0, 0.0, 0.0), car=False):
    data, views, accessors, primitives, materials = bytearray(), [], [], [], []

    def add(values, form, target, kind, component):
        while len(data) % 4:
            data.append(0)
        views.append({"buffer": 0, "byteOffset": len(data), "target": target})
        for value in values:
            data.extend(struct.pack(form, *value))
        views[-1]["byteLength"] = len(data) - views[-1]["byteOffset"]
        accessors.append({"bufferView": len(views) - 1, "componentType": component, "count": len(values), "type": kind})
        return len(accessors) - 1

    for key, faces in parts.items():
        index, corners, triangles = {}, [], []
        for face in faces:
            ids = []
            for position, normal in face:
                corner = tuple(round(p - o, 5) for p, o in zip(position, origin)), normal
                if corner not in index:
                    index[corner] = len(corners)
                    corners.append(corner)
                ids.append(index[corner])
            triangles += [(i,) for k in range(1, len(ids) - 1) for i in (ids[0], ids[k], ids[k + 1])]
        position = add([c[0] for c in corners], "<3f", 34962, "VEC3", 5126)
        accessors[position]["min"] = [min(c[0][k] for c in corners) for k in range(3)]
        accessors[position]["max"] = [max(c[0][k] for c in corners) for k in range(3)]
        primitives.append({
            "attributes": {"POSITION": position, "NORMAL": add([c[1] for c in corners], "<3f", 34962, "VEC3", 5126)},
            "indices": add(triangles, "<H", 34963, "SCALAR", 5123),
            "material": len(materials),
        })
        materials.append(material(key, palette[key], car))
    while len(data) % 4:
        data.append(0)
    text = json.dumps({
        "asset": {"version": "2.0", "generator": "Skate quaternius_racing.py", "copyright": "CC0 1.0, Quaternius"},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": name, "mesh": 0}],
        "meshes": [{"name": name, "primitives": primitives}], "materials": materials,
        "buffers": [{"byteLength": len(data)}], "bufferViews": views, "accessors": accessors,
    }, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(path, "wb") as file:
        file.write(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(data)))
        file.write(struct.pack("<I4s", len(text), b"JSON") + text)
        file.write(struct.pack("<I4s", len(data), b"BIN\0") + data)
    print("%-24s %6d bytes" % (os.path.basename(path), os.path.getsize(path)))


def merged(objects):
    result = {}
    for parts in objects.values():
        for key, faces in parts.items():
            result.setdefault(key, []).extend(faces)
    return result


def player(folder, out):
    objects, palette = read(folder, PLAYER)
    body = {name: parts for name, parts in objects.items() if "Wheel" not in name}
    write(os.path.join(out, PLAYER + ".glb"), PLAYER, merged(body), palette, car=True)
    for wheel in WHEELS:
        parts = next(parts for name, parts in objects.items() if wheel in name)
        box = bounds(parts)
        write(os.path.join(out, wheel + ".glb"), wheel, parts, palette, middle(box), car=True)
        print("  hub %.3f %.3f %.3f, radius %.3f, width %.3f" % (
            *middle(box), (box[1][1] - box[0][1]) / 2, box[1][0] - box[0][0]))
    rear = next(parts for name, parts in objects.items() if REAR in name)
    for side in (1, -1):
        box = bounds(rear, lambda p: p[0] * side > 0)
        print("rear hub %.3f %.3f %.3f, radius %.3f" % (*middle(box), (box[1][1] - box[0][1]) / 2))


def repaint(out):
    """Writes the player's car once more for every rival, with other paint."""
    with open(os.path.join(out, PLAYER + ".glb"), "rb") as file:
        glb = file.read()
    length = struct.unpack_from("<I", glb, 12)[0]
    rest = glb[20 + length:]
    for colour, rgb in RIVALS.items():
        gltf = json.loads(glb[20:20 + length])
        for part in gltf["materials"]:
            if part["name"] in PLAYER_PAINT:
                shade = 1.0 if part["name"] == PLAYER_PAINT[0] else 0.87
                part["pbrMetallicRoughness"]["baseColorFactor"] = [round(c * shade, 4) for c in rgb] + [1.0]
        text = json.dumps(gltf, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        with open(os.path.join(out, "%s_%s.glb" % (PLAYER, colour)), "wb") as file:
            file.write(struct.pack("<4sII", b"glTF", 2, 20 + len(text) + len(rest)))
            file.write(struct.pack("<I4s", len(text), b"JSON") + text + rest)


def main():
    cars, streets, out = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    player(cars, out)
    repaint(out)
    for folder, models in ((cars, CARS), (streets, STREETS)):
        for name in models:
            objects, palette = read(folder, name)
            write(os.path.join(out, name + ".glb"), name, merged(objects), palette, car=folder == cars)


if __name__ == "__main__":
    main()
