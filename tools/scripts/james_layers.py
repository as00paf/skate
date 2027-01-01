#!/usr/bin/env python3
"""
Keeps the layers of the default skater's clothes in assets/Models/james.glb in order when he moves (AST-131).

He wears trousers, over them a white shirt, over it a black hoodie, and each has its own skin weights, so the trousers
came through the shirt when he ran. Where a garment is covered, its vertices take the weights of the nearest point of
the garment over it and stay GAP metres behind it; past the hem, FADE metres long, they return to their own. Trousers
more than KEPT above the shirt's hem are never seen and go. The hoodie's lower band, which was in `hips` and the thighs,
and the rim of its hood, which was in `head`, join the part `torso`: an item that hides `torso` hides the whole hoodie.
Texture coordinates, skeleton and textures stay, and so must the order in which the parts first use each bone: the
engine numbers the bones by it, and shipped clips list their tracks in that order. The input is the model before this
fix, which git keeps (an already fixed file is refused):

    git show df39fa620:assets/Models/james.glb > james_layers_mixed.glb
    uv run --no-project --with numpy python tools/scripts/james_layers.py james_layers_mixed.glb assets/Models/james.glb

Dependencies: numpy, james_headwear.py beside it.
"""
import json
import struct
import sys

import numpy as np

from james_headwear import ATTRIBUTES, FORMATS, load, pieces, read

GAP = .005
FACING = .2
KEPT, HEM_REACH = .025, .03
FADE = (.022, .075)
FIRST_ATLAS = "Ch06_body"
HEADWEAR = "headwear"
GARMENT_TRIANGLES = {13988: "hoodie", 4072: "shirt", 5388: "trousers"}
HOODIE_ELSEWHERE = ("head", "hips", "thigh_left", "thigh_right")


def nearest(points, outward, corners, normals):
    """For each point the nearest triangle that faces as it does (not the lining of the garment), and the weights of its corners at the nearest place on it."""
    a, b, c = corners[:, 0], corners[:, 1], corners[:, 2]
    ab, ac = b - a, c - a
    faces, shares = np.zeros(len(points), int), np.zeros((len(points), 3))

    def on_edge(p, start, along):
        t = np.clip(((p - start) * along).sum(1) / np.maximum((along * along).sum(1), 1e-20), 0, 1)
        return t, ((start + along * t[:, None] - p) ** 2).sum(1)

    d00, d01, d11 = (ab * ab).sum(1), (ab * ac).sum(1), (ac * ac).sum(1)
    area = np.maximum(d00 * d11 - d01 * d01, 1e-20)
    for i, p in enumerate(points):
        ap = p - a
        d20, d21 = (ap * ab).sum(1), (ap * ac).sum(1)
        v, w = (d11 * d20 - d01 * d21) / area, (d00 * d21 - d01 * d20) / area
        flat = ((a + ab * v[:, None] + ac * w[:, None] - p) ** 2).sum(1)
        flat[(v < 0) | (w < 0) | (v + w > 1)] = np.inf
        (t1, e1), (t2, e2), (t3, e3) = on_edge(p, a, ab), on_edge(p, a, ac), on_edge(p, b, c - b)
        ways = np.stack([flat, e1, e2, e3])
        ways[:, normals @ outward[i] < FACING] = np.inf
        way, face = np.unravel_index(np.argmin(ways), ways.shape)
        faces[i] = face
        shares[i] = ((1 - v[face] - w[face], v[face], w[face]), (1 - t1[face], t1[face], 0), (1 - t2[face], 0, t2[face]),
                     (0, 1 - t3[face], t3[face]))[way]
    return faces, shares


class Body:
    """The parts on the first atlas as one mesh: `weights` has a column per joint."""

    def __init__(self, doc, blob):
        self.meshes = [i for i, m in enumerate(doc["meshes"]) if m["name"] != HEADWEAR and
                       doc["materials"][m["primitives"][0]["material"]]["name"] == FIRST_ATLAS]
        rows, triangles, self.owner, self.start = {name: [] for name, _, _ in ATTRIBUTES}, [], [], {}
        for i in self.meshes:
            prim = doc["meshes"][i]["primitives"][0]
            self.start[i] = len(rows["POSITION"])
            for name in rows:
                rows[name] += read(doc, blob, prim["attributes"][name])
            flat = np.array(read(doc, blob, prim["indices"])).reshape(-1, 3) + self.start[i]
            triangles.append(flat)
            self.owner += [i] * len(flat)
        self.rows = {name: np.array(r) for name, r in rows.items()}
        self.triangles, self.owner = np.vstack(triangles), np.array(self.owner)
        count = len(self.rows["POSITION"])
        self.points, self.weights = self.rows["POSITION"].copy(), np.zeros((count, len(doc["skins"][0]["joints"])))
        np.add.at(self.weights, (np.arange(count)[:, None], self.rows["JOINTS_0"]), self.rows["WEIGHTS_0"])
        self.rest = self.points.copy()
        self.changed = np.zeros(count, bool)
        self.garment = {}
        index = {tuple(t): k for k, t in enumerate(self.triangles.tolist())}
        for piece in pieces([tuple(p) for p in self.points], [tuple(t) for t in self.triangles.tolist()]):
            if len(piece) in GARMENT_TRIANGLES:
                self.garment[GARMENT_TRIANGLES[len(piece)]] = np.array([index[t] for t in piece])
        if len(self.garment) != len(GARMENT_TRIANGLES):
            raise SystemExit("expected the hoodie, the shirt and the trousers, found %s" % sorted(self.garment))

    def tuck(self, under, over):
        faces = self.triangles[self.garment[over]]
        normals = np.cross(self.points[faces[:, 1]] - self.points[faces[:, 0]], self.points[faces[:, 2]] - self.points[faces[:, 0]])
        normals /= np.maximum(np.linalg.norm(normals, axis=1, keepdims=True), 1e-12)
        low = self.points[faces][..., 1].min() - FADE[1]
        mine = np.unique(self.triangles[self.garment[under]])
        mine = mine[(self.points[mine][:, 1] > low) & (self.points[mine][:, 1] < 1.2)]
        outward = self.outward(self.triangles)[mine]
        face, share = nearest(self.points[mine], outward, self.points[faces], normals)
        place = np.einsum("vk,vkx->vx", share, self.points[faces[face]])
        far = np.linalg.norm(place - self.points[mine], axis=1)
        x = np.clip((far - FADE[0]) / (FADE[1] - FADE[0]), 0, 1)
        follow = (1 - x * x * (3 - 2 * x))[:, None]
        facing = normals[face]
        behind = ((place - self.points[mine]) * facing).sum(1)
        push = np.where(behind > 0, np.maximum(GAP - behind, 0), 0)
        self.points[mine] -= facing * push[:, None] * follow
        theirs = np.einsum("vk,vkj->vj", share, self.weights[faces[face]])
        self.weights[mine] += follow * (theirs - self.weights[mine])
        self.changed[mine[follow[:, 0] > 0]] = True

    def unseen(self, under, over):
        """The triangles of `under` that lie more than KEPT above the hem of `over` around them."""
        cloth, mine = self.rest[np.unique(self.triangles[self.garment[over]])], self.garment[under]
        middle = self.rest[self.triangles[mine]].mean(1)
        high = middle[:, 1] > cloth[:, 1].min() + KEPT
        mine, middle = mine[high], middle[high]
        near = np.linalg.norm(middle[:, None, ::2] - cloth[None, :, ::2], axis=2) < HEM_REACH
        return mine[self.rest[self.triangles[mine]][..., 1].min(1) > np.where(near, cloth[None, :, 1], np.inf).min(1) + KEPT]

    def outward(self, triangles):
        """The normal of each vertex over all triangles that meet at its place, so that seams stay closed."""
        _, place = np.unique(self.points.round(4), axis=0, return_inverse=True)
        a, b, c = (self.points[triangles[:, k]] for k in range(3))
        normals = np.zeros((place.max() + 1, 3))
        for k in range(3):
            np.add.at(normals, place.reshape(-1)[triangles[:, k]], np.cross(b - a, c - a))
        return (normals / np.maximum(np.linalg.norm(normals, axis=1, keepdims=True), 1e-20))[place.reshape(-1)]

    def write_back(self):
        keep = np.argsort(-self.weights, axis=1, kind="stable")[:, :4]
        top = np.take_along_axis(self.weights, keep, 1)
        keep[top <= 0] = 0
        new = self.changed
        self.rows["JOINTS_0"][new] = keep[new]
        self.rows["WEIGHTS_0"][new] = (top / top.sum(1, keepdims=True))[new]
        self.rows["POSITION"] = self.points


def save(path, doc, blob, meshes):
    """The document again with `meshes`: for each its attribute rows and triangles."""
    out, views, accessors = bytearray(), [], []

    def add_view(data, **extra):
        out.extend(b"\0" * (-len(out) % 4))
        views.append(dict(extra, buffer=0, byteOffset=len(out), byteLength=len(data)))
        out.extend(data)
        return len(views) - 1

    def add(rows, kind, ctype, **extra):
        rows = np.asarray(rows, "<" + {5123: "u2", 5126: "f4"}[ctype])
        acc = {"bufferView": add_view(rows.tobytes(), **extra), "componentType": ctype, "count": len(rows), "type": kind}
        if kind == "VEC3":
            acc["min"], acc["max"] = rows.min(0).tolist(), rows.max(0).tolist()
        accessors.append(acc)
        return len(accessors) - 1

    for mesh, (rows, triangles) in zip(doc["meshes"], meshes):
        used, flat = np.unique(triangles, return_inverse=True)
        prim = mesh["primitives"][0]
        prim["attributes"] = {name: add(rows[name][used], kind, ctype, target=34962) for name, kind, ctype in ATTRIBUTES}
        prim["indices"] = add(flat.reshape(-1), "SCALAR", 5123, target=34963)
    for skin in doc["skins"]:
        skin["inverseBindMatrices"] = add(read(doc, blob, skin["inverseBindMatrices"]), "MAT4", 5126)
    for image in doc["images"]:
        view = doc["bufferViews"][image["bufferView"]]
        image["bufferView"] = add_view(blob[view.get("byteOffset", 0):][:view["byteLength"]])
    out.extend(b"\0" * (-len(out) % 4))
    doc.update(accessors=accessors, bufferViews=views, buffers=[{"byteLength": len(out)}])
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(text) + len(out)))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text + struct.pack("<II", len(out), 0x004E4942) + out)


def main(src, dst):
    doc, blob = load(src)
    body = Body(doc, blob)
    names = [m["name"] for m in doc["meshes"]]
    band = [k for k in body.garment["hoodie"] if names[body.owner[k]] in HOODIE_ELSEWHERE]
    if not band:
        raise SystemExit("the hoodie of this file is already one part")
    body.tuck("trousers", "shirt")
    unseen = body.unseen("trousers", "shirt")
    body.write_back()
    body.owner[band] = names.index("torso")
    body.owner[unseen] = -1
    meshes = []
    for i, mesh in enumerate(doc["meshes"]):
        prim = mesh["primitives"][0]
        if i in body.start:
            meshes.append((body.rows, body.triangles[body.owner == i]))
        else:
            meshes.append(({n: np.array(read(doc, blob, prim["attributes"][n])) for n, _, _ in ATTRIBUTES},
                           np.array(read(doc, blob, prim["indices"])).reshape(-1, 3)))
    save(dst, doc, blob, meshes)
    print("%d vertices follow the garment over them, %d triangles of the hoodie moved to `torso`, "
          "%d unseen ones of the trousers dropped" % (body.changed.sum(), len(band), len(unseen)))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    main(*sys.argv[1:])
