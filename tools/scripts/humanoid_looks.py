"""Three variants of the engine's default humanoid, a jointed mannequin (AST-130, step 1b), on one skeleton. Our own work, no outside mesh.

    blender --background --factory-startup --python-exit-code 1 --python tools/scripts/humanoid_looks.py -- <output folder> [block] [runner] [buddy]

Usage: the line above. Needs Blender 5 (its python brings mathutils and numpy) and humanoid_kit.py. Writes <variant>.glb. The mesh names are the default character's
part names, the bones are humanoid_rig.json's. Every ball sits exactly on its bone's joint, so it stays whole however far the joint bends.
Materials: humanoid_shell, humanoid_joint, humanoid_accent. The accent is white here, because an AppearanceComponent's tint multiplies: that tint is the one colour to change."""
import os
import sys

import numpy as np

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from humanoid_kit import J, Model, frame, smooth, unit

UP = (np.array((1.0, 0, 0)), np.array((0, 0, 1.0)), np.array((0, 1.0, 0)))                # a block that stands: across, front, along
AHEAD = (np.array((1.0, 0, 0)), np.array((0, 1.0, 0)), np.array((0, 0, 1.0)))               # a plate that faces the front
FINGERS = ("Index", "Middle", "Ring", "Pinky")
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
    m.block(np.array(at, float), (across, out, up), [(-h, w * narrow, thick, r), (h, w, thick, r)], bone, part, look, bevel=min(bevel, thick * .8), **more)


def disc(m, at, out, r, thick, bone, part, look="accent"):
    axes = frame(np.array(at, float), np.array(at, float) + out, (0, 0, 1) if abs(unit(out)[2]) < .9 else (0, 1, 0))
    m.block(at, axes, [(-thick, r, r, r), (thick, r, r, r)], bone, part, look, bevel=thick * .5, corners=5, steps=1)


def limb(m, a, b, start, stop, rings, front, bone, part, count=7, **more):
    """A block along a bone from `start` metres after a to `stop` metres before b; rings: (share of the way 0..1, half across, half front, radius[, across, front])."""
    axes = frame(a, b, front)
    long = np.linalg.norm(b - a) - start - stop
    r = smooth([[*q, 0, 0][:6] for q in rings], count)
    r[:, 0] = start + r[:, 0] * long
    more.setdefault("bevel", .007)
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
    m.block(wrist, axes, [(long * .30, .0265 * thick, .0040, .003, 0, .0170 * thick), (long * .82, .0315 * thick, .0040, .003, 0, .0155 * thick)], own, part, bevel=.0020, steps=1, corners=2)
    for f, r in zip(("Thumb", *FINGERS), (.0112, .0098, .0102, .0096, .0086)):
        r *= thick
        for i in (1, 2, 3):
            a, b, bone = at(f"{f}{i}"), at(f"{f}{i + 1}"), f"{side}Hand{f}{i}"
            front = (0, 1, 0) if f != "Thumb" else (0, .6, .8)
            q = r * (1.0, .94, .86)[i - 1]
            m.ball(a, q * .93, bone, part, sides=8)
            grow = 1.18 if f == "Thumb" and i == 1 else 1.0
            long_ = np.linalg.norm(b - a)
            m.block(a, frame(a, b, front), [(q * .42, q * .96 * grow, q * .92 * grow, q * .45), (long_ * .55, q * 1.0 * grow, q * .96, q * .45), (long_ - (q * .50 if i < 3 else -.001), q * .92, q * .84, q * .45)],
                    bone, part, bevel=q * .30, corners=2, steps=1, worn=EDGE)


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
    m.block((0, 0, 0), AHEAD, fine([(0, .66, .0110, .006, .0115), (.10, .80, .0110, .006, .0115), (.35, .74, .0110, .006, .0115), (.70, 1.0, .0110, .006, .0115), (.88, .88, .0110, .006, .0125), (1.0, .50, .0100, .006, .0150)], 12), bend, part, "joint", bevel=.004, corners=2, steps=1)
    top = fine([(.015, .62, .042 * high, .022, .063 * high), (.10, .80, .050 * high, .030, .070 * high), (.27, .80, .049 * high, .030, .070 * high), (.42, .78, .040 * high, .027, .061 * high), (.58, .88, .031 * high, .024, .052 * high),
                (.76, .98, .0265 * high, .022, .0470 * high), (.90, .90, .0235 * high, .020, .0440 * high), (.992, .56, .0160 * high, .014, .0380 * high)], 17)
    m.block((0, 0, 0), AHEAD, top, bend, part, bevel=.010, corners=3, steps=2, worn=EDGE, grooves=(heel + .74 * long,))
    tab = frame(np.array((0, 0, 0.0)), np.array((0, 1.0, 0)), (0, 0, -1))
    m.block((turn(heel), 0, heel + .012), tab, [(.034, .015, .010, .004), (.096 * high, .013, .010, .004, 0, -.002)], side + "Foot", part, "accent", bevel=.003, corners=2, steps=1)
    m.ball(a, s["ankle"], side + "Foot", part, up=(1, 0, 0), seam=.06)


def body(m, s):
    """What all variants share: the skeleton's chain of blocks and balls. s holds the sizes."""
    ink = dict(worn=EDGE)
    tall(m, s["chest"], "Spine2", "torso", count=9, bevel=.014, grooves=s.get("chest_seams", ()), **ink)
    m.ball(J["Spine1"], s["upper_waist"], "Spine1", "torso", sides=20)
    if "belly" in s:
        tall(m, s["belly"], "Spine", "torso", count=4, bevel=.008, **ink)
    m.ball(J["Spine"], s["waist"], "Spine", "hips", sides=20, seam=.02)
    tall(m, s["pelvis"], "Hips", "hips", count=9, bevel=.012, grooves=s.get("pelvis_seams", ()), **ink)
    m.ball(J["Neck"], s["neck"], "Neck", "torso", sides=16)
    m.ball(J["Head"], s["neck"] * .90, "Head", "head", sides=16)
    m.block(J["Neck"], frame(J["Neck"], J["Head"], (0, 0, 1)), [(-.005, s["neck"] * .80, s["neck"] * .80, 1), (.055, s["neck"] * .76, s["neck"] * .76, 1)], "Neck", "torso", "joint", bevel=.003, corners=3, steps=1)
    for side, k in (("Left", 1), ("Right", -1)):
        low = side.lower()
        u, e, w = J[side + "Arm"], J[side + "ForeArm"], J[side + "Hand"]
        h, n, a = J[side + "UpLeg"], J[side + "Leg"], J[side + "Foot"]
        out = np.array((k, 0.0, 0))
        m.ball(u, s["shoulder"], side + "Arm", f"upper_arm_{low}", sides=20, up=out, seam=.05)
        m.block(u - out * .125, frame(u - out * .125, u, (0, 0, 1)), [(0, .030, .036, .012, 0, 0), (.095, s["shoulder"] * .60, s["shoulder"] * .60, .014, 0, 0)], side + "Shoulder", "torso", "joint", bevel=.004, corners=3, steps=1)
        disc(m, u + out * (s["shoulder"] - .0010), out, s["shoulder"] * .30, .0035, side + "Arm", f"upper_arm_{low}")
        limb(m, u, e, s["shoulder"] * .74, s["elbow"] * .72, s["upper_arm"], (0, 0, 1), side + "Arm", f"upper_arm_{low}", **ink)
        m.ball(e, s["elbow"], side + "ForeArm", f"forearm_{low}", up=(0, 1, 0), seam=.05)
        limb(m, e, w, s["elbow"] * .72, s["wrist"] * .70, s["forearm"], (0, 0, 1), side + "ForeArm", f"forearm_{low}", grooves=s.get("cuff", ()), **ink)
        m.ball(w, s["wrist"], side + "Hand", f"hand_{low}", sides=12, up=out)
        hand(m, side, k, s, s["fingers"])
        m.ball(h, s["hip"], side + "UpLeg", f"thigh_{low}", sides=20, up=out, seam=.04)
        limb(m, h, n, s["hip"] * .62, s["knee"] * .74, [[*q[:4], q[4] * -k, *q[5:]] if len(q) > 4 else q for q in s["thigh"]], (0, 0, 1), side + "UpLeg", f"thigh_{low}", count=8, bevel=.010, **{**ink, "grooves": s.get("thigh_seams", ())})
        m.ball(n, s["knee"], side + "Leg", f"shin_{low}", up=out, seam=.05)
        axes, long = limb(m, n, a, s["knee"] * .74, s["ankle"] * .72, s["shin"], (0, 0, 1), side + "Leg", f"shin_{low}", count=9, bevel=.008, **ink)
        r = smooth([[*q, 0, 0][:6] for q in s["shin"]], 9)
        face = lambda x: np.interp(x, r[:, 0], r[:, 2] + r[:, 5])
        t0, t1 = .10, .74
        rows = [(s["knee"] * .74 + t * long, np.interp(t, r[:, 0], r[:, 1]) * .62 * (1.0 - .25 * (t - t0)), .005, .004, 0, face(t) + .0015) for t in np.linspace(t0, t1, 6)]
        m.block(n, axes, rows, side + "Leg", f"shin_{low}", bevel=.003, corners=2, steps=1, worn=EDGE)
        foot(m, side, k, s)


CROWN = 1.722                                # a worn hat hides what is above: the part `headwear`; a small dome is under it


def skull(m, rings, count, bevel, corners):
    """The head in two pieces with a thin seam between them: the lower one stays, the crown makes room for a hat."""
    q = smooth(rings, count)
    at = lambda y: np.array([y, *(np.interp(y, q[:, 0], q[:, i]) for i in range(1, 5))])
    tall(m, [*(x for x in q if x[0] < CROWN - .004), at(CROWN - .0008)], "Head", "head", bevel=(bevel, .0022), corners=corners, worn=EDGE)
    tall(m, [at(CROWN + .0008), *(x for x in q if x[0] > CROWN + .004)], "Head", "headwear", bevel=(.0022, bevel), corners=corners, worn=EDGE)
    m.ball((0, CROWN - .004, .002), (.0700, .0800, .0820), {"Head": .5, "HeadTop_End": .5}, "head", sides=16)
    return q


LOOKS = {"shell": ("B9B1A4", 1.0), "joint": ("41444A", .80), "accent": ("FFFFFF", .85)}


def block(out):
    """1: chunky and square: a rounded block for a head, with a face panel and a lit-looking slot."""
    m = Model("Block", LOOKS)
    body(m, dict(
        chest=[(1.232, .104, .078, .030, -.012), (1.30, .140, .097, .036, -.014), (1.39, .182, .114, .042, -.020), (1.460, .188, .110, .044, -.028), (1.532, .118, .078, .036, -.034)],
        chest_seams=(1.292,), upper_waist=(.106, .078, .080), belly=[(1.112, .098, .074, .034, -.008), (1.190, .108, .080, .034, -.012)], waist=(.106, .078, .080),
        pelvis=[(.838, .040, .054, .022, -.004), (.885, .066, .082, .028, -.006), (.945, .130, .102, .036, -.008), (1.000, .146, .106, .040, -.008), (1.058, .126, .088, .036, -.008)],
        neck=.050, shoulder=.068, elbow=.0510, wrist=.0340, hip=.082, knee=.0620, ankle=.0470, fingers=1.14,
        upper_arm=[(0, .054, .054, .016), (.35, .063, .062, .019), (1, .049, .049, .015)], forearm=[(0, .047, .048, .015), (.30, .057, .056, .017), (1, .038, .040, .012)], cuff=(.170,),
        thigh=[(0, .068, .080, .022, .008, .002), (.30, .083, .092, .026, .008, .004), (1, .062, .066, .020, 0, .004)], shin=[(0, .058, .061, .018, 0, .002), (.28, .069, .072, .021, 0, -.008), (1, .047, .050, .015, 0, -.002)],
        shoe=(-.106, .213, .060, 1.12)))
    skull(m, [(1.592, .060, .066, .024, .032), (1.630, .076, .082, .028, .022), (1.690, .086, .098, .032, .008), (1.755, .087, .103, .036, .001), (1.812, .078, .092, .036, -.004)], 9, .018, 3)
    plate(m, (0, 1.6660, .1035), (.0680, .0490), .010, .0065, "Head", "head", tilt=1.5, narrow=.80, bevel=.0035, worn=EDGE)
    plate(m, (0, 1.6880, .1095), (.0540, .0145), .003, .0030, "Head", "head", "joint", tilt=1.5)
    plate(m, (0, 1.6880, .1120), (.0430, .0036), .002, .0022, "Head", "head", "accent", tilt=1.5, bevel=.001)
    for k in (1, -1):
        disc(m, (k * .0870, 1.688, .000), np.array((k, 0.0, 0)), .0235, .0060, "Head", "head", "joint")
    for k in (1, -1):
        plate(m, (k * .0800, 1.4080, .0915), (.0600, .0480), .014, .0055, "Spine2", "torso", tilt=2, turn=k * 5, narrow=.80, bevel=.004, worn=EDGE)
    plate(m, (0, 1.4080, .0945), (.0060, .0440), .002, .0040, "Spine2", "torso", "accent", tilt=2, bevel=.001)
    tall(m, [(1.300, .070, .012, .006, -.114), (1.455, .100, .014, .006, -.122)], "Spine2", "torso", bevel=.005, worn=EDGE)
    m.save(out)


def runner(out):
    """2: lean and athletic: a wedge of a head whose whole front is one dark face plane, broad shoulders, long calves."""
    m = Model("Runner", LOOKS)
    body(m, dict(
        chest=[(1.222, .080, .064, .032, -.010), (1.29, .108, .085, .040, -.012), (1.385, .164, .108, .048, -.018), (1.460, .180, .102, .048, -.028), (1.536, .096, .068, .036, -.034)],
        upper_waist=(.080, .074, .064), belly=[(1.106, .076, .062, .034, -.008), (1.196, .080, .064, .034, -.012)], waist=(.082, .078, .066),
        pelvis=[(.836, .034, .046, .020, -.004), (.882, .056, .074, .028, -.006), (.940, .108, .092, .038, -.010), (.992, .120, .095, .044, -.010), (1.054, .098, .074, .038, -.008)],
        neck=.044, shoulder=.057, elbow=.0400, wrist=.0270, hip=.070, knee=.0460, ankle=.0350, fingers=1.0,
        upper_arm=[(0, .040, .040, .020), (.35, .050, .048, .023), (1, .035, .035, .017)], forearm=[(0, .035, .037, .018), (.26, .046, .044, .021), (1, .026, .029, .013)],
        thigh=[(0, .052, .066, .030, .008, .004), (.28, .066, .082, .034, .008, .006), (1, .040, .045, .021, 0, .004)], shin=[(0, .039, .043, .019, 0, .004), (.26, .050, .058, .025, 0, -.016), (.62, .043, .046, .020, 0, -.008), (1, .032, .035, .015, 0, -.002)],
        shoe=(-.100, .212, .050, .98)))
    skull(m, [(1.584, .040, .044, .020, .052), (1.624, .060, .068, .028, .030), (1.690, .077, .094, .036, .006), (1.752, .080, .104, .044, -.008), (1.814, .062, .082, .042, -.022)], 10, .014, 4)
    m.block((0, 0, 0), UP, [(1.594, .0300, .010, .004, 0, .0925), (1.640, .0450, .012, .005, 0, .0920), (1.700, .0590, .012, .006, 0, .0925), (1.7185, .0600, .012, .006, 0, .0915)], "Head", "head", "joint", bevel=.004, corners=2, worn=EDGE)
    m.block((0, 0, 0), UP, [(1.7235, .0660, .0160, .007, 0, .0910), (1.7480, .0640, .0160, .007, 0, .0850)], "Head", "headwear", bevel=.004, corners=2, worn=EDGE)
    plate(m, (0, 1.6900, .1055), (.0460, .0030), .002, .0026, "Head", "head", "accent", bevel=.001)
    tall(m, [(1.735, .0100, .010, .004, -.1070), (1.785, .0090, .010, .004, -.1040)], "Head", "headwear", "accent", bevel=.003, corners=2, steps=1)
    for k in (1, -1):
        plate(m, (k * .0700, 1.4130, .0880), (.0530, .0440), .016, .0060, "Spine2", "torso", tilt=3, turn=k * 6, narrow=.70, bevel=.004, worn=EDGE)
        plate(m, (k * .0330, 1.3180, .0835), (.0200, .0290), .006, .0050, "Spine2", "torso", tilt=-10, turn=k * 5, narrow=.85, bevel=.003, worn=EDGE)
    plate(m, (0, 1.4180, .0905), (.0045, .0340), .002, .0030, "Spine2", "torso", "accent", tilt=4, bevel=.001)
    tall(m, [(1.300, .016, .012, .005, -.1015), (1.350, .019, .012, .005, -.1130), (1.440, .024, .012, .005, -.1240), (1.490, .024, .012, .005, -.1130)], "Spine2", "torso", "accent", bevel=.004, corners=2)
    m.save(out)


def buddy(out):
    """3: round and sturdy: a big soft head with a visor band sunk into its front, big hands and shoes, thick shins; pale balls."""
    m = Model("Buddy", LOOKS | {"shell": ("9E978C", 1.0), "joint": ("D6D1C8", .80), "dark": ("2E3136", .60)})
    body(m, dict(
        chest=[(1.226, .110, .088, .060, -.010), (1.29, .142, .106, .070, -.012), (1.38, .174, .118, .076, -.018), (1.455, .174, .108, .072, -.026), (1.526, .100, .074, .058, -.034)],
        upper_waist=(.108, .078, .086), belly=[(1.108, .108, .086, .058, -.008), (1.192, .114, .090, .060, -.012)], waist=(.108, .078, .086),
        pelvis=[(.834, .044, .056, .034, -.004), (.880, .068, .084, .046, -.006), (.940, .138, .106, .064, -.008), (.996, .150, .110, .070, -.008), (1.056, .126, .092, .062, -.008)],
        neck=.050, shoulder=.066, elbow=.0480, wrist=.0350, hip=.080, knee=.0590, ankle=.0460, fingers=1.20,
        upper_arm=[(0, .045, .045, .028), (.45, .053, .053, .034), (1, .043, .043, .028)], forearm=[(0, .044, .044, .028), (.45, .055, .054, .034), (1, .042, .042, .027)], cuff=(.165,),
        thigh=[(0, .064, .074, .040, .006, .002), (.35, .076, .084, .048, .006, .002), (1, .056, .058, .036, 0, .002)], shin=[(0, .054, .056, .034, 0, 0), (.50, .064, .066, .040, 0, -.006), (1, .051, .053, .032, 0, -.002)],
        shoe=(-.106, .215, .063, 1.16)))
    q = skull(m, [(1.586, .054, .060, .046, .024), (1.616, .078, .088, .064, .012), (1.690, .094, .108, .076, .002), (1.745, .092, .107, .078, -.003), (1.790, .076, .090, .070, -.005), (1.822, .044, .054, .043, -.006)], 18, .012, 5)
    at = lambda y, i: np.interp(y, q[:, 0], q[:, i])
    band = [(y, at(y, 1) + .0020, at(y, 2) - .0360, at(y, 3) - .030, at(y, 4) + .0390) for y in (1.654, 1.668, 1.685, 1.702, 1.717)]
    tall(m, band, "Head", "head", "dark", bevel=.004, corners=5)
    disc(m, (0, 1.6860, .1130), np.array((0, 0, 1.0)), .0135, .0035, "Head", "head")
    for k in (1, -1):
        disc(m, (k * .0935, 1.686, -.010), np.array((k, 0.0, 0)), .0300, .0080, "Head", "head", "shell")
        disc(m, (k * .1020, 1.686, -.010), np.array((k, 0.0, 0)), .0170, .0040, "Head", "head", "accent")
    plate(m, (0, 1.4050, .0970), (.0820, .0520), .022, .0070, "Spine2", "torso", tilt=2, narrow=.82, bevel=.005, worn=EDGE)
    plate(m, (0, 1.4260, .1035), (.0420, .0060), .003, .0030, "Spine2", "torso", "accent", tilt=2, bevel=.0015)
    tall(m, [(1.300, .078, .020, .014, -.112), (1.450, .096, .022, .014, -.118)], "Spine2", "torso", bevel=.007, worn=EDGE)
    m.save(out)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    os.makedirs(args[0], exist_ok=True)
    for name in args[1:] or ("block", "runner", "buddy"):
        {"block": block, "runner": runner, "buddy": buddy}[name](os.path.join(args[0], name + ".glb"))
