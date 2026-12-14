#!/usr/bin/env python3
"""
Builds assets/Animations/Parkour/QuaterniusParkour.glb (ANI-48) from the free "Standard" editions of Quaternius'
Universal Animation Library 1 and 2 (CC0 1.0, https://quaternius.com). Run it again when the clip list changes:

    python3 -I tools/scripts/quaternius_parkour.py UAL1_Standard_RM.glb UAL2_Standard_RM.glb out.glb

Inputs are the root-motion ("_RM") GLB exports from the zips' Unreal-Godot folders. The output keeps the mannequin
mesh and skin (the retargeter needs the source skeleton) and only the clips in CLIPS, and changes two things so the
engine's loader reads it like a Mixamo file:

- The bones get Mixamo-style names (pelvis -> Hips, spine_01 -> Spine, upperarm_l -> LeftArm, ...). The engine's
  bone-name cleanup would otherwise fold spine_01/02/03 into one name.
- The movement of the `root` bone is folded into the hips (pelvis global = root * pelvis, rest and every key), and
  the hips hang straight under the armature. The loader keeps a clip's authored movement only on the hips.

Joint world transforms are unchanged, so the mesh's inverse bind matrices stay valid.
"""
import json
import struct
import sys

# (source file index, clip name): 0 = UAL1, 1 = UAL2.
CLIPS = [
    (1, "ClimbUp_1m"),
    (0, "Jump_Start"),
    (0, "Jump_Loop"),
    (0, "Jump_Land"),
    (0, "Roll"),
    (0, "Idle_Loop"),
]

CENTER = {"pelvis": "Hips", "spine_01": "Spine", "spine_02": "Spine1", "spine_03": "Spine2", "neck_01": "Neck",
          "Head": "Head", "root": "Root"}
LIMB = {"clavicle": "Shoulder", "upperarm": "Arm", "lowerarm": "ForeArm", "hand": "Hand", "thigh": "UpLeg",
        "calf": "Leg", "foot": "Foot", "ball": "ToeBase", "ball_leaf": "Toe_End"}
FINGERS = {"index": "Index", "middle": "Middle", "pinky": "Pinky", "ring": "Ring", "thumb": "Thumb"}


def rename(name):
    if name in CENTER:
        return CENTER[name]
    base, side = name.rsplit("_", 1)
    side = {"l": "Left", "r": "Right"}[side]
    if base in LIMB:
        return side + LIMB[base]
    finger, number = base.split("_")[0], base.split("_")[1]
    return side + "Hand" + FINGERS[finger] + str(int(number))


def read_glb(path):
    b = open(path, "rb").read()
    n = struct.unpack("<I", b[12:16])[0]
    j = json.loads(b[20:20 + n])
    m = struct.unpack("<I", b[20 + n:24 + n])[0]
    return j, b[28 + n:28 + n + m]


def accessor(j, data, index):
    a = j["accessors"][index]
    v = j["bufferViews"][a["bufferView"]]
    comps = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}[a["type"]]
    assert a["componentType"] == 5126, "float accessors only"
    off = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    stride = v.get("byteStride", 4 * comps)
    return [struct.unpack_from("<%df" % comps, data, off + stride * i) for i in range(a["count"])]


# ---- quaternion / transform maths (x, y, z, w) ----
def qmul(a, b):
    ax, ay, az, aw = a
    bx, by, bz, bw = b
    return (aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx,
            aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz)


def qrot(q, v):
    p = qmul(qmul(q, (v[0], v[1], v[2], 0.0)), (-q[0], -q[1], -q[2], q[3]))
    return p[:3]


def qnorm(q):
    s = sum(c * c for c in q) ** 0.5
    return tuple(c / s for c in q)


def compose(parent, child):
    """(t, r) of parent * child, ignoring scale (both are unit scale here)."""
    pt, pr = parent
    ct, cr = child
    t = qrot(pr, ct)
    return (pt[0] + t[0], pt[1] + t[1], pt[2] + t[2]), qnorm(qmul(pr, cr))


def sample(times, values, t):
    if t <= times[0]:
        return values[0]
    for i in range(1, len(times)):
        if t <= times[i]:
            f = (t - times[i - 1]) / (times[i] - times[i - 1])
            a, b = values[i - 1], values[i]
            if len(a) == 4:
                if sum(x * y for x, y in zip(a, b)) < 0:
                    b = tuple(-c for c in b)
                return qnorm(tuple(x + (y - x) * f for x, y in zip(a, b)))
            return tuple(x + (y - x) * f for x, y in zip(a, b))
    return values[-1]


def build(paths, clips, out, generator, bind_relative=False):
    """
    [clips] are (index in [paths], clip name). The rig, mesh and skin come from the last file.

    [bind_relative] writes each rotation key as `rest⁻¹ * key`: the engine plays a key as `bindLocal * key`
    (`Animation.update`), which applies the mannequin's rest rotations twice otherwise.
    """
    sources = [read_glb(p) for p in paths]
    j, data = sources[-1]
    nodes = j["nodes"]
    index = {n["name"]: i for i, n in enumerate(nodes)}
    root, pelvis, armature = index["root"], index["pelvis"], index["Armature"]
    for sj, _ in sources:
        assert [n["name"] for n in sj["nodes"]] == [n["name"] for n in nodes], "the two libraries share one rig"

    def rest(i):
        n = nodes[i]
        return tuple(n.get("translation", (0, 0, 0))), tuple(n.get("rotation", (0, 0, 0, 1)))

    # Rest: the hips under the armature, root a leaf.
    t, r = compose(rest(root), rest(pelvis))
    nodes[pelvis]["translation"], nodes[pelvis]["rotation"] = list(t), list(r)
    nodes[root]["children"] = [c for c in nodes[root].get("children", []) if c != pelvis]
    if not nodes[root]["children"]:
        del nodes[root]["children"]
    nodes[armature]["children"].append(pelvis)

    out_bin = bytearray()
    views, accessors = [], []

    def add_floats(values, comps, kind, with_minmax=False):
        while len(out_bin) % 4:
            out_bin.append(0)
        off = len(out_bin)
        for v in values:
            out_bin.extend(struct.pack("<%df" % comps, *v))
        views.append({"buffer": 0, "byteOffset": off, "byteLength": len(out_bin) - off})
        acc = {"bufferView": len(views) - 1, "componentType": 5126, "count": len(values), "type": kind}
        if with_minmax:
            acc["min"] = [min(v[c] for v in values) for c in range(comps)]
            acc["max"] = [max(v[c] for v in values) for c in range(comps)]
        accessors.append(acc)
        return len(accessors) - 1

    def copy_accessor(sj, sdata, i):
        a = sj["accessors"][i]
        v = sj["bufferViews"][a["bufferView"]]
        while len(out_bin) % 4:
            out_bin.append(0)
        off = len(out_bin)
        start = v.get("byteOffset", 0)
        out_bin.extend(sdata[start:start + v["byteLength"]])
        nv = {k: val for k, val in v.items() if k != "buffer"}
        nv.update({"buffer": 0, "byteOffset": off})
        views.append(nv)
        na = dict(a)
        na["bufferView"] = len(views) - 1
        accessors.append(na)
        return len(accessors) - 1

    # Mesh and skin, copied as they are.
    for mesh in j["meshes"]:
        for prim in mesh["primitives"]:
            prim["attributes"] = {k: copy_accessor(j, data, a) for k, a in prim["attributes"].items()}
            if "indices" in prim:
                prim["indices"] = copy_accessor(j, data, prim["indices"])
            prim.pop("targets", None)
    for skin in j["skins"]:
        skin["inverseBindMatrices"] = copy_accessor(j, data, skin["inverseBindMatrices"])

    animations = []
    for src, name in clips:
        sj, sdata = sources[src]
        anim = next(a for a in sj["animations"] if a["name"] == name)
        tracks = {}
        for ch in anim["channels"]:
            s = anim["samplers"][ch["sampler"]]
            assert s.get("interpolation", "LINEAR") == "LINEAR"
            tracks[(ch["target"]["node"], ch["target"]["path"])] = ([x[0] for x in accessor(sj, sdata, s["input"])],
                                                                    accessor(sj, sdata, s["output"]))
        channels, samplers = [], []

        def emit(node, path, times, values):
            if bind_relative and path == "rotation":
                rest_inverse = tuple(-c for c in nodes[node].get("rotation", (0, 0, 0, 1))[:3]) + (nodes[node].get("rotation", (0, 0, 0, 1))[3],)
                values = [qnorm(qmul(rest_inverse, v)) for v in values]
            comps = len(values[0])
            inp = add_floats([(x,) for x in times], 1, "SCALAR", with_minmax=True)
            outp = add_floats(values, comps, "VEC4" if comps == 4 else "VEC3")
            samplers.append({"input": inp, "output": outp, "interpolation": "LINEAR"})
            channels.append({"sampler": len(samplers) - 1, "target": {"node": node, "path": path}})

        # The hips first (folded with the root), so the loader finds them at once.
        keyed = sorted({x for k, (ts, _) in tracks.items() if k[0] in (root, pelvis) and k[1] != "scale" for x in ts})
        rt, rr = rest(root)
        pt0, pr0 = sources[src][0]["nodes"][pelvis].get("translation", [0, 0, 0]), sources[src][0]["nodes"][pelvis].get("rotation", [0, 0, 0, 1])

        def at(node, path, t, default):
            tr = tracks.get((node, path))
            return sample(tr[0], tr[1], t) if tr else default

        folded = [compose((at(root, "translation", t, rt), at(root, "rotation", t, rr)),
                          (at(pelvis, "translation", t, tuple(pt0)), at(pelvis, "rotation", t, tuple(pr0)))) for t in keyed]
        emit(pelvis, "translation", keyed, [f[0] for f in folded])
        emit(pelvis, "rotation", keyed, [f[1] for f in folded])
        for (node, path), (times, values) in sorted(tracks.items()):
            if node in (root, pelvis) or path == "scale":
                continue
            emit(node, path, times, values)
        animations.append({"name": name, "channels": channels, "samplers": samplers})

    for n in nodes:
        if n["name"] not in ("Armature", "Mannequin"):
            n["name"] = rename(n["name"])
    j["animations"] = animations
    j["accessors"] = accessors
    j["bufferViews"] = views
    j["buffers"] = [{"byteLength": len(out_bin)}]
    j.setdefault("asset", {})["generator"] = generator
    j.pop("images", None)
    j.pop("textures", None)
    j.pop("samplers", None)

    text = json.dumps(j, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    while len(out_bin) % 4:
        out_bin.append(0)
    total = 12 + 8 + len(text) + 8 + len(out_bin)
    with open(out, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(out_bin), 0x004E4942) + bytes(out_bin))


def main(ual1, ual2, out):
    build([ual1, ual2], CLIPS, out, "tools/scripts/quaternius_parkour.py (ANI-48) from Quaternius UAL 1+2 Standard, CC0 1.0")


if __name__ == "__main__":
    main(*sys.argv[1:4])
