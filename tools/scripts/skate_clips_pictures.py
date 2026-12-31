"""Pictures of a move from Blender's workbench, one per time and view: <dir>/<move>_<view>/<n>.png. See skate_clips.py.

Usage: imported by skate_clips.py (needs Blender 5.2 with its bpy and mathutils, numpy, skate_clips_rig.py).
"""
import json
import os
import struct

import bpy
import numpy as np
from mathutils import Matrix, Vector

import skate_clips_rig as rig

TO_BLENDER = np.array([[1., 0, 0, 0], [0, 0, -1, 0], [0, 1, 0, 0], [0, 0, 0, 1]])
VIEWS = {
    "side": ((-3.4, .95, .05), (0, .85, 0), 45), "back": ((3.4, .95, .05), (0, .85, 0), 45), "front": ((-1.0, 1.0, 3.3), (0, .85, 0), 45),
    "feet": ((-1.5, .5, 1.0), (.05, .2, .08), 45), "nose": ((-.35, .5, 1.5), (.03, .2, 0), 45), "heel": ((1.7, .5, .8), (.05, .2, .08), 45),
}


class Skin:
    """James's skinned meshes. His vertices are in metres and his bind matrices in centimetres, which the glTF add-on
    does not take: here they follow the rest pose instead."""

    def __init__(self, path, rest):
        data = open(path, "rb").read()
        size = struct.unpack_from("<I", data, 12)[0]
        self.doc, self.bin = json.loads(data[20:20 + size]), data[28 + size:]
        bpy.ops.import_scene.gltf(filepath=path)
        paints = {m.name.split(".")[0]: m for m in bpy.data.materials}
        for o in list(bpy.data.objects):
            bpy.data.objects.remove(o)
        self.parts = []
        for node in self.doc["nodes"]:
            if "mesh" not in node or "skin" not in node:
                continue
            skin = self.doc["skins"][node["skin"]]
            bones = [self.doc["nodes"][j]["name"].split("_", 1)[-1] for j in skin["joints"]]
            binds = [np.linalg.inv(rest[b]) if b in rest else np.eye(4) for b in bones]
            for p in self.doc["meshes"][node["mesh"]]["primitives"]:
                at = p["attributes"]
                v, faces = self.read(at["POSITION"]), self.read(p["indices"]).reshape(-1, 3)
                mesh = bpy.data.meshes.new("part")
                mesh.from_pydata(v, [], faces.tolist())
                uv = self.read(at["TEXCOORD_0"])[faces.ravel()] * (1, -1) + (0, 1)
                mesh.uv_layers.new().data.foreach_set("uv", uv.ravel())
                mesh.materials.append(paints.get(self.doc["materials"][p["material"]]["name"].split(".")[0]))
                mesh.polygons.foreach_set("use_smooth", [True] * len(faces))
                bpy.context.scene.collection.objects.link(bpy.data.objects.new("part", mesh))
                w = self.read(at["WEIGHTS_0"]).astype(float)
                self.parts.append((mesh, np.c_[v, np.ones(len(v))], self.read(at["JOINTS_0"]).astype(int),
                                   w / w.sum(1, keepdims=True), bones, binds))

    def read(self, index):
        a = self.doc["accessors"][index]
        view = self.doc["bufferViews"][a["bufferView"]]
        kind = np.dtype({5121: "u1", 5123: "<u2", 5125: "<u4", 5126: "<f4"}[a["componentType"]])
        n = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a["type"]]
        start = view.get("byteOffset", 0) + a.get("byteOffset", 0)
        step = view.get("byteStride", n * kind.itemsize)
        rows = np.frombuffer(self.bin, "u1", step * (a["count"] - 1) + n * kind.itemsize, start)
        rows = np.lib.stride_tricks.as_strided(rows, (a["count"], n * kind.itemsize), (step, 1)).copy().view(kind)
        return rows / np.iinfo(kind).max if a.get("normalized") else rows

    def pose(self, world):
        for mesh, v, joints, weights, bones, binds in self.parts:
            m = np.array([TO_BLENDER @ world[b] @ i if b in world else np.eye(4) for b, i in zip(bones, binds)])
            out = np.einsum("vj,vjab,vb->va", weights, m[joints], v)[:, :3]
            mesh.vertices.foreach_set("co", out.astype("f4").ravel())
            mesh.update()


def scene(james, rest, width):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    skin = Skin(james, rest)
    before = set(bpy.data.objects)
    bpy.ops.wm.obj_import(filepath=os.path.join(os.path.dirname(james), "skateboard.obj"))
    board = next(o for o in bpy.data.objects if o not in before)
    board.data.materials.clear()
    lines = bpy.data.meshes.new("ground")
    v, f = [], []
    for i in range(-30, 31):
        for a, b in ((i * .25 - .006, i * .25 + .006),):
            n = len(v)
            v += [(-1.2, -a, 0), (1.2, -a, 0), (1.2, -b, 0), (-1.2, -b, 0)]
            f.append((n, n + 1, n + 2, n + 3))
    lines.from_pydata(v, [], f)
    ground = bpy.data.objects.new("ground", lines)
    s = bpy.context.scene
    s.collection.objects.link(ground)
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    s.collection.objects.link(cam)
    s.camera = cam
    s.render.engine = "BLENDER_WORKBENCH"
    s.display.shading.light = "STUDIO"
    s.display.shading.color_type = "TEXTURE"
    s.display.shading.show_shadows = False
    s.display.shading.show_cavity = True
    s.display.shading.background_type = "VIEWPORT"
    s.display.shading.background_color = (.55, .58, .62)
    s.render.resolution_x, s.render.resolution_y, s.render.resolution_percentage = width, int(width * 1.15), 100
    s.view_settings.view_transform = "Standard"
    bpy.context.view_layer.update()
    return skin, board, ground, cam


def shoot(move, skeleton, james, times, views, out, width):
    skin, board, ground, cam = scene(james, skeleton.rest, width)
    lying = np.linalg.inv(TO_BLENDER) @ np.array(board.matrix_world)
    for i, t in enumerate(times):
        body = rig.Body(skeleton)
        deck = move.pose(body, float(t))
        rise = move.root(float(t))
        world = {}
        for n in skeleton.names:
            up = skeleton.parent[n]
            m = np.eye(4)
            if n in body.turns:
                m[:3, :3], m[:3, 3] = body.turns[n] @ skeleton.rest[n][:3, :3], body.places[n]
            else:
                m = world[up] @ skeleton.bind[n]
            world[n] = m
        skin.pose(world)
        m = np.eye(4)
        m[:3, :3], m[:3, 3] = deck.turned, deck.place
        board.matrix_world = Matrix((TO_BLENDER @ m @ lying).tolist())
        ground.location = (0, (move.ground(float(t)) % .25), 0)
        for view in views:
            at, to, lens = VIEWS[view]
            follow = np.array([0, rise if view in ("feet", "nose", "heel") else rise * .55, 0])
            at, to = (Vector((TO_BLENDER[:3, :3] @ (np.array(p) + follow)).tolist()) for p in (at, to))
            cam.location = at
            cam.rotation_euler = (to - at).to_track_quat("-Z", "Y").to_euler()
            cam.data.lens = lens
            bpy.context.scene.render.filepath = os.path.join(os.path.abspath(out), f"{move.name}_{view}", f"{i:03d}.png")
            bpy.ops.render.render(write_still=True)
