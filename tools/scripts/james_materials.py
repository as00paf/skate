#!/usr/bin/env python3
"""
Gives the default skater's cap, shoes and eyelashes in assets/Models/james.glb their own materials back (AST-128,
AST-129).

The Mixamo character has two texture atlases. Its cap and shoes are mapped on the second one, `Ch06_1002`, but the
converted model had only the first, so the cap showed pieces of hands, eyes and jacket. The source FBX assigns whole
loose pieces to the second atlas: the cap, both feet and the shoe tops in the shins. The eyelashes are 22 loose cards of
the head on the first atlas, cut out by its alpha: a double-sided MASK material, not BLEND, because the engine draws a
model's blended parts without depth, so the sky behind a lash would cover it. A part with pieces on two
materials becomes two meshes of the same name, so hiding the part by name still hides all of it. Vertices keep their
attributes; the skeleton, the skin and the first texture are copied unchanged. The input is the model before this
fix, which git keeps (an already fixed file is refused):

    git show 84926067d:assets/Models/james.glb > james_one_atlas.glb
    python3 tools/scripts/james_materials.py james_one_atlas.glb \\
        assets/Models/Ch06/textures/Ch06_1002_Diffuse.png assets/Models/james.glb

Dependencies: the standard library and james_headwear.py beside it.
"""
import json
import struct
import sys

from james_headwear import ATTRIBUTES, FORMATS, load, pieces, read

MATERIAL = "Ch06_body1"
EYELASHES = "Ch06_eyelashes"
EYELASH_TRIANGLES = 22 * 32
EYELASH_CUTOFF = 0.3
# The lash card on the first atlas: lowest and highest u, then v.
EYELASH_UV = (0.354, 0.420, 0.230, 0.283)
SECOND_ATLAS_TRIANGLES = 2020 + 2 * 1621 + 2 * 619


def on_second_atlas(part, positions, piece):
    if part.startswith("foot_"):
        return True
    if part.startswith("shin_"):
        return max(positions[v][1] for tri in piece for v in tri) < 0.25
    return part == "headwear" and max(abs(positions[v][0]) for tri in piece for v in tri) < 0.09


def is_eyelash(part, uvs, piece):
    u0, u1, v0, v1 = EYELASH_UV
    return part == "head" and all(u0 <= uvs[v][0] <= u1 and v0 <= uvs[v][1] <= v1 for tri in piece for v in tri)


def main(src, texture, dst):
    doc, blob = load(src)
    if len(doc["materials"]) != 1:
        raise SystemExit("this file already has its second material")
    out, views, accessors = bytearray(), [], []

    def add_view(data, **extra):
        out.extend(b"\0" * (-len(out) % 4))
        views.append(dict(extra, buffer=0, byteOffset=len(out), byteLength=len(data)))
        out.extend(data)
        return len(views) - 1

    def add_accessor(rows, kind, ctype, **extra):
        values = [x for row in rows for x in row]
        data = struct.pack("<%d%s" % (len(values), FORMATS[ctype]), *values)
        acc = {"bufferView": add_view(data, **extra), "componentType": ctype, "count": len(rows), "type": kind}
        if kind == "VEC3":
            acc["min"] = [min(r[k] for r in rows) for k in range(3)]
            acc["max"] = [max(r[k] for r in rows) for k in range(3)]
        accessors.append(acc)
        return len(accessors) - 1

    def image_bytes(image):
        view = doc["bufferViews"][image["bufferView"]]
        start = view.get("byteOffset", 0)
        return blob[start:start + view["byteLength"]]

    names = [doc["materials"][0]["name"], MATERIAL, EYELASHES]
    meshes, nodes, moved = [], [dict(n) for n in doc["nodes"]], [0, 0, 0]
    extra_meshes = []
    for index, source in enumerate(doc["meshes"]):
        prim = source["primitives"][0]
        attrs = {name: read(doc, blob, prim["attributes"][name]) for name, _, _ in ATTRIBUTES}
        flat = [i[0] for i in read(doc, blob, prim["indices"])]
        triangles = [tuple(flat[t:t + 3]) for t in range(0, len(flat), 3)]
        positions = attrs["POSITION"]
        material_of = {}
        for piece in pieces(positions, triangles):
            material = 1 if on_second_atlas(source["name"], positions, piece) else \
                2 if is_eyelash(source["name"], attrs["TEXCOORD_0"], piece) else 0
            moved[material] += len(piece)
            material_of.update((tri, material) for tri in piece)

        def mesh(material, chosen):
            order = sorted({v for tri in chosen for v in tri})
            remap = {v: i for i, v in enumerate(order)}
            attributes = {a: add_accessor([attrs[a][v] for v in order], kind, ctype, target=34962)
                          for a, kind, ctype in ATTRIBUTES}
            indices = add_accessor([(remap[v],) for tri in chosen for v in tri], "SCALAR", 5123, target=34963)
            return {"name": source["name"],
                    "primitives": [dict(prim, attributes=attributes, indices=indices, material=material)]}

        split = [mesh(material, chosen) for material in range(len(names))
                 if (chosen := [t for t in triangles if material_of[t] == material])]
        meshes.append(split[0])
        extra_meshes += [(index, extra) for extra in split[1:]]
    if moved[1:] != [SECOND_ATLAS_TRIANGLES, EYELASH_TRIANGLES]:
        raise SystemExit("expected %d triangles on the second atlas and %d of eyelashes, found %d and %d"
                         % (SECOND_ATLAS_TRIANGLES, EYELASH_TRIANGLES, *moved[1:]))

    for index, extra in extra_meshes:
        holder = next(i for i, n in enumerate(nodes) if n.get("mesh") == index)
        parent = next(n for n in nodes if holder in n.get("children", []))
        meshes.append(extra)
        name = names[extra["primitives"][0]["material"]]
        nodes.append(dict(nodes[holder], mesh=len(meshes) - 1, name=nodes[holder]["name"] + "_" + name))
        parent["children"] = parent["children"] + [len(nodes) - 1]

    skins = [dict(s, inverseBindMatrices=add_accessor(read(doc, blob, s["inverseBindMatrices"]), "MAT4", 5126))
             for s in doc["skins"]]
    images = [dict(image, bufferView=add_view(image_bytes(image))) for image in doc["images"]]
    with open(texture, "rb") as f:
        images.append({"bufferView": add_view(f.read()), "mimeType": "image/png"})
    textures = doc["textures"] + [dict(doc["textures"][0], source=len(images) - 1)]
    first = doc["materials"][0]
    pbr = dict(first["pbrMetallicRoughness"], baseColorTexture={"index": len(textures) - 1})
    materials = [first, dict(first, name=MATERIAL, pbrMetallicRoughness=pbr),
                 dict(first, name=EYELASHES, alphaMode="MASK", alphaCutoff=EYELASH_CUTOFF, doubleSided=True)]
    out.extend(b"\0" * (-len(out) % 4))

    doc.update(meshes=meshes, nodes=nodes, images=images, textures=textures, materials=materials, skins=skins,
               accessors=accessors, bufferViews=views, buffers=[{"byteLength": len(out)}])
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(dst, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(text) + len(out)))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(out), 0x004E4942) + bytes(out))
    print(", ".join("%s %d triangles" % pair for pair in zip(names, moved)) + ", %d meshes" % len(meshes))


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    main(*sys.argv[1:])
