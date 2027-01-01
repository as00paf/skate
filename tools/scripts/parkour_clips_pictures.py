"""One picture of a parkour clip: a row per character and view (side, front), a column per time. See parkour_clips.py.

Usage: imported by parkour_clips.py (needs Blender 5.2 with its bpy and mathutils, numpy, skate_clips_pictures.py).
"""
import os
import tempfile

import bpy
import numpy as np
from mathutils import Vector

import skate_clips_pictures as shots

TURN = shots.TO_BLENDER[:3, :3]
VIEWS = {"side": (-4.6, .35, -.35), "front": (-1.3, .6, -4.6)}
LOOK, LENS = (0., 1.2, -.1), 68


def box(name, low, high, color):
    corners = [TURN @ np.where([i & 1, i & 2, i & 4], high, low) for i in range(8)]
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([c.tolist() for c in corners], [], [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)])
    paint = bpy.data.materials.new(name)
    paint.diffuse_color = (*color, 1)
    mesh.materials.append(paint)
    bpy.context.scene.collection.objects.link(bpy.data.objects.new(name, mesh))


def scene(model, rest, move, width):
    skin, board, ground, cam = shots.scene(model, rest, width)
    for o in (board, ground):
        bpy.data.objects.remove(o)
    reach = .9 + abs(move.step[0])
    for i, (low, top) in enumerate(move.solids()):
        box(f"wall{i}", (-reach, max(low, move.edge.middle[1] - 2.2), move.edge.wall), (reach, top, move.edge.wall + .5), (.62, .5, .4))
    cam.data.lens = LENS
    bpy.context.scene.render.resolution_y = int(width * 1.3)
    return skin, cam


def shoot(skin, cam, world, view, path, follow):
    skin.pose(world)
    at, to = (Vector((TURN @ (np.array(p) + follow)).tolist()) for p in (np.add(LOOK, VIEWS[view]), LOOK))
    cam.location = at
    cam.rotation_euler = (to - at).to_track_quat("-Z", "Y").to_euler()
    bpy.context.scene.render.filepath = path
    bpy.ops.render.render(write_still=True)
    image = bpy.data.images.load(path)
    pixels = np.array(image.pixels[:], "f4").reshape(image.size[1], image.size[0], 4)
    bpy.data.images.remove(image)
    return pixels


def strips(move, skeleton, models, worlds, times, out, width):
    rows = []
    with tempfile.TemporaryDirectory() as folder:
        for model in models.values():
            skin, cam = scene(model, skeleton.rest, move, width)
            for view in VIEWS:
                row = []
                for t in times:
                    follow = np.array([.6, .85, .85]) * (move.hips(t) - move.hips(0))
                    row.append(shoot(skin, cam, worlds(move, skeleton, t)[0], view, os.path.join(folder, "one.png"), follow))
                rows.append(np.concatenate(row, 1))
    sheet = np.concatenate(rows[::-1], 0)
    image = bpy.data.images.new("strips", sheet.shape[1], sheet.shape[0])
    image.pixels = sheet.ravel()
    image.filepath_raw, image.file_format = os.path.abspath(out), "JPEG"
    image.save()
