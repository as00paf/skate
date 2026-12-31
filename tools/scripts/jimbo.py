"""Builds Jimbo, the engine's default humanoid, a jointed mannequin (AST-130), on the default skeleton, and his jacket. Our own work, no outside mesh.

    blender --background --factory-startup --python-exit-code 1 --python tools/scripts/jimbo.py -- assets/Models/jimbo.glb
    the same with -- jacket src/main/resources/templates/showcase/models/ShowcaseJacket.glb

Usage: the lines above. Needs Blender 5 (its python brings numpy) and jimbo_kit.py. The mesh names are the default character's part names, the bones are
jimbo_rig.json's. Every ball sits exactly on its bone's joint, so it stays whole however far the joint bends. The accent is the material
jimbo_accent, blue in the file; an AppearanceComponent's tint replaces the colour of a material whose name ends in _accent."""
import os
import sys

import numpy as np

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from jimbo_kit import J, NAMES, Mesh, Model, colour, frame, outline, smooth, unit, write_glb

UP = (np.array((1.0, 0, 0)), np.array((0, 0, 1.0)), np.array((0, 1.0, 0)))                # a block that stands: across, front, along
AHEAD = (np.array((1.0, 0, 0)), np.array((0, 1.0, 0)), np.array((0, 0, 1.0)))               # a plate that faces the front
FINGERS = ("Index", "Middle", "Ring", "Pinky")
HEAD = 1.5                                   # it is looked at from close by: more of the atlas
EDGE = 1.18                                  # worn edges are this much brighter than the faces


def tall(m, rings, bone, part, look="shell", count=0, **more):
    """A block given by heights: (y, half width, half depth, corner radius, middle z)."""
    r = smooth(rings, count) if count else np.array(rings, float)
    m.block((0, 0, 0), UP, [(y, w, d, c, 0, z) for y, w, d, c, z in r], bone, part, look, **more)


def plate(m, at, half, r, thick, bone, part, look="shell", tilt=0.0, turn=0.0, narrow=1.0, bevel=.0025, **more):
    """A thin panel facing the front at `at`; tilt: degrees its top leans back, turn: degrees to the side; narrow: its lower width against the upper."""
    a, b = np.radians(tilt), np.radians(turn)
    out = np.array((np.sin(b) * np.cos(a), np.sin(a), np.cos(b) * np.cos(a)))
    up = unit(np.array((0, 1.0, 0)) - out * out[1])
    across = np.cross(up, out)
    # A block along the panel's height, so that its width may change on the way.
    w, h = half
    m.block(np.array(at, float), (across, out, up), [(-h, w * narrow, thick, r), (h, w, thick, r)], bone, part, look, bevel=min(bevel, thick * .8), **{"corners": 1, **more})


def disc(m, at, out, r, thick, bone, part, look="accent"):
    axes = frame(np.array(at, float), np.array(at, float) + out, (0, 0, 1) if abs(unit(out)[2]) < .9 else (0, 1, 0))
    m.block(at, axes, [(-thick, r, r, r), (thick, r, r, r)], bone, part, look, bevel=thick * .5, corners=3)


def limb(m, a, b, start, stop, rings, front, bone, part, count=7, **more):
    """A block along a bone from `start` metres after a to `stop` metres before b; rings: (share of the way 0..1, half across, half front, radius[, across, front])."""
    axes = frame(a, b, front)
    long = np.linalg.norm(b - a) - start - stop
    r = smooth([[*q, 0, 0][:6] for q in rings], count)
    r[:, 0] = start + r[:, 0] * long
    more.setdefault("bevel", .007)
    more.setdefault("corners", 3)
    m.block(a, axes, r, bone, part, **more)
    return axes, long


def hand(m, side, k, s, thick):
    """Palm and fingers of rigid pieces, each on its own bone, with a small ball on every knuckle."""
    part = f"hand_{side.lower()}"
    at = lambda n: J[side + "Hand" + n]
    wrist, own = J[side + "Hand"], side + "Hand"
    middle = np.mean([at(f + "1") for f in FINGERS], axis=0)
    axes = frame(wrist, middle + (0, .001, 0), (0, 1, 0))
    long = np.linalg.norm(middle - wrist)
    m.block(wrist, axes, [(s["wrist"] * .62, .0235 * thick, .0135 * thick, .008, 0, .001), (long * .45, .0385 * thick, .0160 * thick, .009, 0, .001), (long - .006, .0415 * thick, .0135 * thick, .008, 0, .001)],
            own, part, bevel=.004, worn=EDGE)
    m.block(wrist, axes, [(long * .30, .0265 * thick, .0040, .003, 0, .0170 * thick), (long * .82, .0315 * thick, .0040, .003, 0, .0155 * thick)], own, part, bevel=.0020, corners=1)
    for f, r in zip(("Thumb", *FINGERS), (.0112, .0098, .0102, .0096, .0086)):
        r *= thick
        for i in (1, 2, 3):
            a, b, bone = at(f"{f}{i}"), at(f"{f}{i + 1}"), f"{side}Hand{f}{i}"
            front = (0, 1, 0) if f != "Thumb" else (0, .6, .8)
            q = r * (1.0, .94, .86)[i - 1]
            m.ball(a, q * .93, bone, part, sides=6, detail=.8)
            grow = 1.18 if f == "Thumb" and i == 1 else 1.0
            long_ = np.linalg.norm(b - a)
            m.block(a, frame(a, b, front), [(q * .42, q * .96 * grow, q * .92 * grow, q * .45), (long_ * .55, q * 1.0 * grow, q * .96, q * .45), (long_ - (q * .50 if i < 3 else -.001), q * .92, q * .84, q * .45)],
                    bone, part, bevel=q * .30, corners=1, slack=.002, worn=EDGE)


def foot(m, side, k, s):
    """A shaped shoe: sole, upper, toe cap line, heel tab. It bends at the ball of the foot."""
    part, a = f"foot_{side.lower()}", J[side + "Foot"]
    toe = J[side + "ToeBase"][2]
    heel, tip, wide, high = s["shoe"]
    turn = lambda z: k * np.interp(z, (-.08, .12, .21), (.098, .110, .114))

    def bend(v):
        t = np.clip((v[:, 2] - toe + .022) / .044, 0, 1)
        t = t * t * (3 - 2 * t)
        return {side + "Foot": 1 - t, side + "ToeBase": t}
    long = tip - heel
    r = lambda rows: [(heel + q[0] * long, q[1] * wide, q[2], q[3], turn(heel + q[0] * long), q[4]) for q in rows]
    fine = lambda rows, n: r(smooth(rows, n))
    bends = (toe - .022, toe, toe + .022)
    m.block((0, 0, 0), AHEAD, fine([(0, .66, .0110, .006, .0115), (.10, .80, .0110, .006, .0115), (.35, .74, .0110, .006, .0115), (.70, 1.0, .0110, .006, .0115), (.88, .88, .0110, .006, .0125), (1.0, .50, .0100, .006, .0150)], 12), bend, part, "joint", bevel=.004, corners=1, keep=bends)
    top = fine([(.015, .62, .042 * high, .022, .063 * high), (.10, .80, .050 * high, .030, .070 * high), (.27, .80, .049 * high, .030, .070 * high), (.42, .78, .040 * high, .027, .061 * high), (.58, .88, .031 * high, .024, .052 * high),
                (.76, .98, .0265 * high, .022, .0470 * high), (.90, .90, .0235 * high, .020, .0440 * high), (.992, .56, .0160 * high, .014, .0380 * high)], 17)
    m.block((0, 0, 0), AHEAD, top, bend, part, bevel=.010, keep=bends, slack=.0018, worn=EDGE, grooves=(heel + .74 * long,))
    tab = frame(np.array((0, 0, 0.0)), np.array((0, 1.0, 0)), (0, 0, -1))
    m.block((turn(heel), 0, heel + .012), tab, [(.034, .015, .010, .004), (.096 * high, .013, .010, .004, 0, -.002)], side + "Foot", part, "accent", bevel=.003, corners=1, detail=.8)
    m.ball(a, s["ankle"], side + "Foot", part, sides=14, up=(1, 0, 0), seam=.06)


def body(m, s):
    """What all variants share: the skeleton's chain of blocks and balls. s holds the sizes."""
    ink = dict(worn=EDGE)
    tall(m, s["chest"], "Spine2", "torso", count=9, bevel=.014, corners=4, grooves=s.get("chest_seams", ()), **ink)
    m.ball(J["Spine1"], s["upper_waist"], "Spine1", "torso", sides=20)
    if "belly" in s:
        tall(m, s["belly"], "Spine", "torso", count=4, bevel=.008, corners=3, **ink)
    m.ball(J["Spine"], s["waist"], "Spine", "hips", sides=20, seam=.02)
    tall(m, s["pelvis"], "Hips", "hips", count=9, bevel=.012, corners=4, grooves=s.get("pelvis_seams", ()), **ink)
    m.ball(J["Neck"], s["neck"], "Neck", "torso", sides=16)
    m.ball(J["Head"], s["neck"] * .90, "Head", "head", sides=12)
    m.block(J["Neck"], frame(J["Neck"], J["Head"], (0, 0, 1)), [(-.005, s["neck"] * .80, s["neck"] * .80, 1), (.055, s["neck"] * .76, s["neck"] * .76, 1)], "Neck", "torso", "joint", bevel=.003)
    for side, k in (("Left", 1), ("Right", -1)):
        low = side.lower()
        u, e, w = J[side + "Arm"], J[side + "ForeArm"], J[side + "Hand"]
        h, n, a = J[side + "UpLeg"], J[side + "Leg"], J[side + "Foot"]
        out = np.array((k, 0.0, 0))
        m.ball(u, s["shoulder"], side + "Arm", f"upper_arm_{low}", sides=20, up=out, seam=.05)
        m.block(u - out * .125, frame(u - out * .125, u, (0, 0, 1)), [(0, .022, .024, .020, 0, 0), (.095, s["shoulder"] * .50, s["shoulder"] * .50, .026, 0, 0)], side + "Shoulder", "torso", "joint", bevel=.004)
        limb(m, u, e, s["shoulder"] * .74, s["elbow"] * .72, s["upper_arm"], (0, 0, 1), side + "Arm", f"upper_arm_{low}", **ink)
        m.ball(e, s["elbow"], side + "ForeArm", f"forearm_{low}", sides=16, up=(0, 1, 0), seam=.05)
        limb(m, e, w, s["elbow"] * .72, s["wrist"] * .70, s["forearm"], (0, 0, 1), side + "ForeArm", f"forearm_{low}", grooves=s.get("cuff", ()), **ink)
        m.ball(w, s["wrist"], side + "Hand", f"hand_{low}", sides=10, up=out)
        hand(m, side, k, s, s["fingers"])
        m.ball(h, s["hip"], side + "UpLeg", f"thigh_{low}", sides=20, up=out, seam=.04)
        limb(m, h, n, s["hip"] * .62, s["knee"] * .74, [[*q[:4], q[4] * -k, *q[5:]] if len(q) > 4 else q for q in s["thigh"]], (0, 0, 1), side + "UpLeg", f"thigh_{low}", count=8, bevel=.010, **{**ink, "grooves": s.get("thigh_seams", ())})
        m.ball(n, s["knee"], side + "Leg", f"shin_{low}", sides=16, up=out, seam=.05)
        axes, long = limb(m, n, a, s["knee"] * .74, s["ankle"] * .72, s["shin"], (0, 0, 1), side + "Leg", f"shin_{low}", count=9, bevel=.008, **ink)
        r = smooth([[*q, 0, 0][:6] for q in s["shin"]], 9)
        face = lambda x: np.interp(x, r[:, 0], r[:, 2] + r[:, 5])
        t0, t1 = .10, .74
        rows = [(s["knee"] * .74 + t * long, np.interp(t, r[:, 0], r[:, 1]) * .62 * (1.0 - .25 * (t - t0)), .005, .004, 0, face(t) + .0015) for t in np.linspace(t0, t1, 6)]
        m.block(n, axes, rows, side + "Leg", f"shin_{low}", bevel=.003, corners=1, slack=.003, worn=EDGE)
        foot(m, side, k, s)


CROWN = 1.722                                # a worn hat hides what is above: the part `headwear`; a small dome is under it


def skull(m, rings, count, bevel):
    """The head in two pieces with a thin seam between them: the lower one stays, the crown makes room for a hat."""
    q = smooth(rings, count)
    at = lambda y: np.array([y, *(np.interp(y, q[:, 0], q[:, i]) for i in range(1, 5))])
    tall(m, [*(x for x in q if x[0] < CROWN - .004), at(CROWN - .0008)], "Head", "head", bevel=(bevel, .0022), corners=4, detail=HEAD, worn=EDGE)
    tall(m, [at(CROWN + .0008), *(x for x in q if x[0] > CROWN + .004)], "Head", "headwear", bevel=(.0022, bevel), corners=4, detail=HEAD, worn=EDGE)
    m.ball((0, CROWN - .004, .002), (.0700, .0800, .0820), {"Head": .5, "HeadTop_End": .5}, "head", sides=10, detail=.3)


LOOKS = {"shell": ("B9B1A4", 1.0, "body"), "joint": ("41444A", .80, "body"), "accent": ("FFFFFF", .85, "accent")}
MATERIALS = {"body": "FFFFFF", "accent": "1A6BF2"}


def head(m):
    """A rounded square block: a face panel with a dark slot and an accent line, a disc on each side. It says where the front is and shows no human feature."""
    m.scale = (np.array((0, 1.690, .004)), np.array((.94, .95, .94)))
    skull(m, [(1.592, .060, .078, .028, .020), (1.630, .076, .086, .034, .018), (1.690, .084, .0905, .040, .0155), (1.755, .084, .0915, .046, .0115), (1.812, .075, .082, .042, .006)], 9, .018)
    plate(m, (0, 1.6660, .1035), (.0680, .0490), .010, .0065, "Head", "head", tilt=1.5, narrow=.80, bevel=.0035, corners=2, detail=HEAD, worn=EDGE)
    plate(m, (0, 1.6880, .1095), (.0540, .0145), .003, .0030, "Head", "head", "joint", tilt=1.5, detail=HEAD)
    plate(m, (0, 1.6880, .1120), (.0430, .0036), .002, .0022, "Head", "head", "accent", tilt=1.5, bevel=.001)
    for k in (1, -1):
        disc(m, (k * .0870, 1.688, .000), np.array((k, 0.0, 0)), .0235, .0060, "Head", "head", "joint")
    m.scale = None


def jimbo(out):
    m = Model("Jimbo", LOOKS, MATERIALS)
    body(m, dict(
        chest=[(1.222, .080, .064, .032, -.010), (1.29, .108, .085, .040, -.012), (1.385, .164, .108, .048, -.018), (1.460, .180, .102, .048, -.028), (1.536, .096, .068, .036, -.034)],
        upper_waist=(.080, .074, .064), belly=[(1.106, .076, .062, .034, -.008), (1.196, .080, .064, .034, -.012)], waist=(.082, .078, .066),
        pelvis=[(.836, .034, .046, .020, -.004), (.882, .056, .074, .028, -.006), (.940, .108, .092, .038, -.010), (.992, .120, .095, .044, -.010), (1.054, .098, .074, .038, -.008)],
        neck=.044, shoulder=.057, elbow=.0400, wrist=.0270, hip=.070, knee=.0460, ankle=.0350, fingers=1.0,
        upper_arm=[(0, .040, .040, .020), (.35, .050, .048, .023), (1, .035, .035, .017)], forearm=[(0, .035, .037, .018), (.26, .046, .044, .021), (1, .026, .029, .013)],
        thigh=[(0, .052, .066, .030, .008, .004), (.28, .066, .082, .034, .008, .006), (1, .040, .045, .021, 0, .004)], shin=[(0, .039, .043, .019, 0, .004), (.26, .050, .058, .025, 0, -.016), (.62, .043, .046, .020, 0, -.008), (1, .032, .035, .015, 0, -.002)],
        shoe=(-.100, .212, .050, .98)))
    head(m)
    for k in (1, -1):
        plate(m, (k * .0700, 1.4130, .0880), (.0530, .0440), .016, .0060, "Spine2", "torso", tilt=3, turn=k * 6, narrow=.70, bevel=.004, worn=EDGE)
        plate(m, (k * .0330, 1.3180, .0835), (.0200, .0290), .006, .0050, "Spine2", "torso", tilt=-10, turn=k * 5, narrow=.85, bevel=.003, worn=EDGE)
    plate(m, (0, 1.4180, .0905), (.0045, .0340), .002, .0030, "Spine2", "torso", "accent", tilt=4, bevel=.001)
    tall(m, [(1.300, .016, .012, .005, -.1015), (1.350, .019, .012, .005, -.1130), (1.440, .024, .012, .005, -.1240), (1.490, .024, .012, .005, -.1130)], "Spine2", "torso", "accent", bevel=.004)
    m.save(out)



def tube(rows, corners=5):
    """A surface through rounded rectangles: rows of (centre, across, front, half across, half front, corner radius, {bone: share}). Its ends stay open."""
    n = 4 * (corners + 1)
    v, faces, share = [], [], []
    for at, across, front, w, d, r, bones in rows:
        o = outline(w, d, r, corners)
        v += list(at + across * o[:, :1] + front * o[:, 1:])
        s = np.zeros(len(NAMES))
        for b, q in bones.items():
            s[NAMES.index(b)] = q
        share += [s] * n
    for i in range(len(rows) - 1):
        faces += [(i * n + k, i * n + (k + 1) % n, (i + 1) * n + (k + 1) % n, (i + 1) * n + k) for k in range(n)]
    return Mesh(v, faces, flat=70), np.array(share)


def between(x, marks):
    """Shares at x between (place, bone) marks, with a soft change from one to the next."""
    for (a, one), (b, two) in zip(marks, marks[1:]):
        if x <= b:
            t = np.clip((x - a) / (b - a), 0, 1)
            t = t * t * (3 - 2 * t)
            return {one: 1 - t, two: t} if one != two else {one: 1.0}
    return {marks[-1][1]: 1.0}


def jacket(out):
    """A plain jacket cut to his body, with room for the balls of his shoulders and elbows: torso with collar and hem, two sleeves with cuffs, a zip."""
    x, y, z = np.eye(3)
    spine = [(1.00, "Hips"), (J["Spine"][1] + .02, "Spine"), (J["Spine1"][1] + .02, "Spine1"), (J["Spine2"][1] + .02, "Spine2"), (1.54, "Spine2"), (1.60, "Neck")]
    sizes = smooth([(.985, .137, .114, .055, -.010), (1.10, .131, .106, .055, -.010), (1.24, .140, .108, .055, -.012), (1.385, .186, .130, .062, -.018), (1.460, .212, .126, .066, -.028), (1.505, .196, .104, .066, -.031),
                    (1.540, .128, .084, .058, -.031), (1.560, .080, .074, .058, -.029), (1.592, .069, .072, .062, -.024)], 30)
    body = [(np.array((0, h, c)), x, z, w, d, r, between(h, spine)) for h, w, d, r, c in sizes]
    inside = lambda row, up, by: (row[0] + y * up, row[1], row[2], row[3] - by, row[4] - by, max(row[5] - by, .01), row[6])
    hem = [inside(body[0], .040, .016), inside(body[0], .004, .010), inside(body[0], -.002, .004)]
    collar = [inside(body[-1], .003, .004), inside(body[-1], -.001, .009), inside(body[-1], -.030, .012)]
    parts = [("jacket", 0, tube(hem + body + collar))]
    for side, k in (("Left", 1), ("Right", -1)):
        u, e, w = J[side + "Arm"], J[side + "ForeArm"], J[side + "Hand"]
        rows = []
        across, front, along = frame(u, e, z)
        low_across, low_front, low_along = frame(e, w, z)
        upper, lower = np.linalg.norm(e - u), np.linalg.norm(w - e)
        for q in np.radians(np.linspace(-80, 0, 6)):       # a dome about the shoulder's joint, so it stays whole when the arm turns
            size = .065 * np.cos(q) + .002
            rows.append((u + along * .065 * np.sin(q), across, front, size, size, 1.0, {side + "Arm": 1.0}))
        for s, size in smooth([(.035, .0655), (.12, .061), (upper - .03, .060), (upper + .03, .061), (upper + .10, .055), (upper + lower - .030, .043)], 15):
            over = s - upper
            at = u + along * s if over <= 0 else e + low_along * over
            t = np.clip(over / .08 + .5, 0, 1)
            rows.append((at, unit(across * (1 - t) + low_across * t), unit(front * (1 - t) + low_front * t), size, size, size * .62, between(s, [(upper - .022, side + "Arm"), (upper + .022, side + "ForeArm")])))
        last = rows[-1]
        rows += [(last[0] + low_along * q, last[1], last[2], last[3] - by, last[4] - by, last[5] - by, last[6]) for q, by in ((.003, .004), (.001, .008), (-.030, .010))]
        parts.append(("jacket", 0, tube(rows)))
        cap = [(e + low_along * .053 * np.sin(q), low_across, low_front, .053 * np.cos(q) + .001, .053 * np.cos(q) + .001, 1.0, {side + "ForeArm": 1.0}) for q in np.radians(np.linspace(-85, 40, 9))]
        parts.append(("jacket", 0, tube(cap)))            # the elbow of a bent arm, where the sleeve's bend goes flat
    zip_rows = [(np.array((0, h, c + d + .0005)), x, z, .0055, .0026, .002, between(h, spine)) for h, w, d, r, c in sizes if .99 < h < 1.585]
    parts.append(("jacket_zip", 1, tube(zip_rows, 1)))
    merged = {}
    for name, look, (m, share) in parts:
        merged.setdefault((name, look), []).append((m.v[m.t].reshape(-1, 3), m.normal.reshape(-1, 3), share[m.t].reshape(-1, len(NAMES))))
    plain = lambda name, tint, rough: {"name": name, "pbrMetallicRoughness": {"baseColorFactor": colour(tint) + [1.0], "metallicFactor": 0.0, "roughnessFactor": rough}}
    write_glb(out, "JimboJacket", [(name, look, *(np.concatenate([c[i] for c in chunks]) for i in (0, 1)), None, None, np.concatenate([c[2] for c in chunks])) for (name, look), chunks in merged.items()],
              [plain("jacket", "CC5214", .85), plain("jacket_zip", "2B2D31", .6)])


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    jacket(args[1]) if args[0] == "jacket" else jimbo(args[0])
