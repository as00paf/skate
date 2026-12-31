"""James's skinned meshes and the board's mesh as arrays, and where a shoe rests on them. His vertices are in metres and his bind matrices in centimetres, so the meshes
follow the rest pose of the skeleton instead. See skate_clips.py.

Usage: imported by the other skate_clips files (needs numpy, skate_clips_rig.py).
"""
import json
import struct

import numpy as np

import skate_clips_rig as rig


class Part:
    """One mesh with one material. `weights` and `joints` are per vertex, `bones` names what the joints point at."""

    def __init__(self, name, doc, read, node, primitive, rest):
        at, joints = primitive["attributes"], doc["skins"][node["skin"]]["joints"]
        self.name, self.material = name, doc["materials"][primitive["material"]]["name"]
        self.points, self.faces = read(at["POSITION"]).astype(float), read(primitive["indices"]).reshape(-1, 3).astype(int)
        self.uv = read(at["TEXCOORD_0"])
        weights = read(at["WEIGHTS_0"]).astype(float)
        self.weights, self.joints = weights / weights.sum(1, keepdims=True), read(at["JOINTS_0"]).astype(int)
        self.bones = [doc["nodes"][j]["name"].split("_", 1)[-1] for j in joints]
        self.binds = [np.linalg.inv(rest[b]) if b in rest else np.eye(4) for b in self.bones]

    def pose(self, world):
        """The vertices for {bone: its 4x4 place}."""
        m = np.array([world[b] @ i if b in world else np.eye(4) for b, i in zip(self.bones, self.binds)])
        return np.einsum("vj,vjab,vb->va", self.weights, m[self.joints], np.c_[self.points, np.ones(len(self.points))])[:, :3]


def parts(path, rest):
    data = open(path, "rb").read()
    size = struct.unpack_from("<I", data, 12)[0]
    doc, blob = json.loads(data[20:20 + size]), data[28 + size:]

    def read(index):
        a = doc["accessors"][index]
        view = doc["bufferViews"][a["bufferView"]]
        kind = np.dtype({5121: "u1", 5123: "<u2", 5125: "<u4", 5126: "<f4"}[a["componentType"]])
        n = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a["type"]]
        start = view.get("byteOffset", 0) + a.get("byteOffset", 0)
        step = view.get("byteStride", n * kind.itemsize)
        rows = np.frombuffer(blob, "u1", step * (a["count"] - 1) + n * kind.itemsize, start)
        rows = np.lib.stride_tricks.as_strided(rows, (a["count"], n * kind.itemsize), (step, 1)).copy().view(kind)
        return rows / np.iinfo(kind).max if a.get("normalized") else rows

    return [Part(node["name"], doc, read, node, p, rest) for node in doc["nodes"] if "mesh" in node and "skin" in node
            for p in doc["meshes"][node["mesh"]]["primitives"]]


def obj(path):
    """The triangles of an OBJ, as an array of [triangle, corner, xyz]."""
    v, f = [], []
    for line in open(path):
        word = line.split()
        if word and word[0] == "v":
            v.append([float(x) for x in word[1:4]])
        elif word and word[0] == "f":
            f.append([int(x.split("/")[0]) - 1 for x in word[1:4]])
    return np.array(v)[np.array(f)]


def spread(corners, spacing):
    """Rows all over the triangles, no two neighbours further apart than `spacing`. A row starts with xyz; whatever
    else it has is spread the same way."""
    out = []
    for a, b, c in corners:
        n = max(1, int(np.ceil(max(np.linalg.norm((p - q)[:3]) for p, q in ((a, b), (b, c), (c, a))) / spacing)))
        out += [a + (b - a) * i / n + (c - a) * j / n for i in range(n + 1) for j in range(n + 1 - i)]
    return np.unique(np.round(out, 4), axis=0)


class Deck:
    """How high the board's top is over each place, from its mesh: the kicks and the raised edges included."""
    CELL = .0025

    def __init__(self, path):
        points = spread(obj(path), self.CELL * .8)
        self.low = points[:, (0, 2)].min(0)
        at = np.rint((points[:, (0, 2)] - self.low) / self.CELL).astype(int)
        self.heights = np.full(at.max(0) + 1, -np.inf)
        np.maximum.at(self.heights, tuple(at.T), points[:, 1])

    def __call__(self, x, z):
        """-inf beside the board."""
        at = np.rint((np.stack([x, z], 1) - self.low) / self.CELL).astype(int)
        on = ((at >= 0) & (at < self.heights.shape)).all(1)
        out = np.full(len(at), -np.inf)
        out[on] = self.heights[tuple(at[on].T)]
        return out


class Shoe:
    """The skin of a shoe below the ankle, as points that follow the foot and the bend of its toes."""
    BALL = np.array([.012, -.139, .140])
    TOP, SPACING = .11, .006

    def __init__(self, side, skeleton, found):
        part = next(p for p in found if f"foot_{side.lower()}" in p.name)
        toes = [i for i, b in enumerate(part.bones) if "Toe" in b]
        share = (part.weights * np.isin(part.joints, toes)).sum(1)
        corners = np.c_[part.points, share][part.faces]
        rows = spread(corners[(corners[:, :, 1] < self.TOP).all(1)], self.SPACING)
        self.ball = self.BALL * (rig.SIDES[side], 1, 1)
        ankle = skeleton.at(side + "Foot")
        self.points, self.share, self.hinge = rows[:, :3] - ankle, rows[:, 3:], skeleton.at(side + "ToeBase") - ankle

    def ankle(self, turned, toes, x, z, gap, floor):
        """The ankle, with the ball over (x, z) and the lowest the skin can go `gap` over the floor."""
        bent = self.hinge + (self.points - self.hinge) @ rig.rot("x", toes).T
        points = (self.points * (1 - self.share) + bent * self.share) @ turned.T
        at = np.array([x, 0., z]) - turned @ self.ball * (1, 0, 1)
        lift = (floor(at[0] + points[:, 0], at[2] + points[:, 2]) - points[:, 1]).max()
        at[1] = (lift if np.isfinite(lift) else rig.DECK_TOP - (turned @ self.ball)[1]) + gap
        return at
