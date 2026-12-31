"""The block-outs of the engine's default humanoid (AST-130, step 1): three looks on one skeleton, our own work, no outside mesh.

    blender --background --factory-startup --python-exit-code 1 --python tools/scripts/humanoid_looks.py -- <output folder> [mannequin] [street] [scout]

Usage: the line above. Needs Blender 5 (its python brings bpy, bmesh, numpy and openvdb) and humanoid_kit.py. Writes <look>.glb. The mesh names are the default character's part names; the bones are humanoid_rig.json's."""
import os
import sys

import numpy as np

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from humanoid_kit import J, Model, ball, blend, box, carve, rope, stack, torus

SIDES = (("Left", 1), ("Right", -1))
FINGERS = ("Index", "Middle", "Ring", "Pinky")
SPINE = ["Hips", "Spine", "Spine1", "Spine2"]
X, Y, Z = 0, 1, 2


def fingers(side):
    return [side + "Hand"] + [f"{side}Hand{f}{i}" for f in ("Thumb", *FINGERS) for i in (1, 2, 3)]


def arm_part(side):
    """Which part of the arm a place belongs to."""
    s, (elbow, wrist) = side.lower(), (abs(J[side + "ForeArm"][0]), abs(J[side + "Hand"][0]) - .008)
    return lambda m: np.select([np.abs(m[:, 0]) < .245, np.abs(m[:, 0]) < elbow, np.abs(m[:, 0]) < wrist], ["torso", f"upper_arm_{s}", f"forearm_{s}"], f"hand_{s}")


def arm_cuts(side, m):
    return [(X, m * .245), (X, J[side + "ForeArm"][0]), (X, J[side + "Hand"][0] - m * .008)]


def leg_part(side):
    s = side.lower()
    return lambda m: np.select([m[:, 1] > .84, m[:, 1] > .49, m[:, 1] > .150], ["hips", f"thigh_{s}", f"shin_{s}"], f"foot_{s}")


LEG_CUTS = [(Y, .84), (Y, .49), (Y, .150)]


def hand(m, side, look, thick=1.0, triangles=1500, start=0.0, cuts=(), palm=True):
    """The hand with its five fingers, each on its own three bones."""
    k = 1 if side == "Left" else -1
    at = lambda n: J[side + "Hand" + n]
    wrist = J[side + "Hand"]

    def f(p):
        knuckles = [at(q + "1") for q in FINGERS]
        back = [rope(p, [(wrist + (k * .012, 0, .012 - .012 * i), .0195 * thick), (q + (-k * .006, 0, 0), .0135 * thick)], (1, .95, 1)) for i, q in enumerate(knuckles)]
        d = blend(.016, *back, rope(p, [(wrist - (k * (.045 + start), 0, 0), .0275 * thick), (wrist + (k * .012, 0, 0), .0265 * thick)], (1, .86, 1)))
        for q, r in zip(FINGERS, (.0100, .0104, .0098, .0086)):
            tip = at(q + "4") - (k * .004, 0, 0)
            d = blend(.006, d, rope(p, [(at(q + "1"), r * 1.06 * thick), (at(q + "2"), r * thick), (at(q + "3"), r * .94 * thick), (tip, r * .84 * thick)]))
        thumb = [(wrist + (k * .018, -.004, .012), .0165 * thick), (at("Thumb2"), .0128 * thick), (at("Thumb3"), .0118 * thick), (at("Thumb4"), .0098 * thick)]
        return blend(.012, d, rope(p, thumb))
    low, high = (wrist[0] - k * (.09 + start), 1.39, -.115), (wrist[0] + k * .225, 1.52, .070)
    lo, hi = np.minimum(low, high), np.maximum(low, high)
    m.piece(f, lo, hi, .0026, triangles, [side + "ForeArm"] + fingers(side), arm_part(side), look, soft=.0045, cuts=[*arm_cuts(side, k)[2:], *cuts])


def sole_line(k, grow=0.0, low=.026):
    return [((k * .099, low, -.052), .039 + grow), ((k * .108, low, .050), .041 + grow), ((k * .115, low, .118), .048 + grow), ((k * .117, low, .163), .042 + grow)]


# ---- 1: the jointed mannequin --------------------------------------------------------------------------------------------------------------
def mannequin(out):
    m = Model("Mannequin", {"shell": ("DAD6CD", .55, 0.0), "joint": ("33373E", .5, 0.0), "mark": ("F08A24", .5, 0.0)})
    mid = lambda n, up, z: (0, J[n][1] + up, J[n][2] + z)

    def add(f, low, high, triangles, bone, part, look="shell", step=.005):
        m.piece(f, low, high, step, triangles, [bone], part, look)
    add(lambda p: stack(p, [(1.265, .105, .080, .078, -.012), (1.31, .140, .104, .092, -.014), (1.40, .165, .110, .096, -.022), (1.47, .150, .092, .088, -.030), (1.525, .080, .058, .060, -.034)]),
        (-.22, 1.24, -.16), (.22, 1.56, .13), 900, "Spine2", "torso")
    add(lambda p: ball(p, mid("Spine2", 0, .012), (.105, .075, .078)), (-.13, 1.28, -.12), (.13, 1.47, .1), 240, "Spine1", "torso", "joint")
    add(lambda p: stack(p, [(1.125, .098, .076, .070, -.002), (1.17, .118, .090, .080, -.006), (1.245, .122, .092, .082, -.010), (1.28, .100, .074, .068, -.012)]),
        (-.16, 1.10, -.12), (.16, 1.30, .11), 600, "Spine1", "torso")
    add(lambda p: ball(p, mid("Spine", .02, .008), (.098, .085, .074)), (-.12, 1.0, -.1), (.12, 1.2, .1), 240, "Spine", "torso", "joint")
    add(lambda p: carve(.02, blend(.05, stack(p, [(.90, .110, .085, .092, -.006), (.96, .152, .100, .106, -.006), (1.02, .148, .098, .098, -.004), (1.075, .112, .080, .080, -.002)]), ball(p, (0, .885, -.004), (.060, .060, .075))),
                                np.minimum(ball(p, (.115, .862, 0), .083), ball(p, (-.115, .862, 0), .083))), (-.2, .80, -.15), (.2, 1.1, .13), 900, "Hips", "hips")
    add(lambda p: rope(p, [((0, 1.50, -.034), .044), ((0, 1.62, -.012), .040)]), (-.08, 1.44, -.1), (.08, 1.68, .05), 160, "Neck", "torso", "joint")
    skull = lambda p: blend(.05, ball(p, (0, 1.713, .004), (.080, .096, .094)), ball(p, (0, 1.640, .030), (.056, .066, .058)))
    add(skull, (-.11, 1.55, -.12), (.11, 1.84, .13), 1100, "Head", "head", step=.004)
    groove = lambda p: np.maximum(skull(p) - .0012, np.minimum(np.abs(p[..., 0]) - .0016, np.maximum(np.abs(p[..., 1] - 1.695) - .0016, -(p[..., 2] - .02))))
    add(lambda p: np.maximum(groove(p), -(p[..., 2] - .03)), (-.11, 1.55, .0), (.11, 1.84, .13), 900, "Head", "head", "joint", .0016)
    add(lambda p: np.maximum(np.hypot(p[..., 0], p[..., 1] - 1.40) - .024, np.maximum(p[..., 2] - .0915, .05 - p[..., 2])), (-.04, 1.36, .04), (.04, 1.44, .105), 220, "Spine2", "torso", "mark", .0025)
    for side, k in SIDES:
        s = side.lower()
        u, e, w = J[side + "Arm"], J[side + "ForeArm"], J[side + "Hand"]
        h, n, a = J[side + "UpLeg"], J[side + "Leg"], J[side + "Foot"]
        span = lambda *q, r=.1: (np.min(q, axis=0) - r, np.max(q, axis=0) + r)
        add(lambda p: ball(p, u - (k * .014, 0, 0), .056), *span(u, r=.08), 260, side + "Shoulder", "torso", "joint")
        add(lambda p: rope(p, [(u + (k * .040, 0, 0), .047), (u + (k * .10, 0, 0), .050), (e - (k * .048, 0, 0), .038)]), *span(u, e), 420, side + "Arm", f"upper_arm_{s}")
        add(lambda p: ball(p, e, .0395), *span(e, r=.06), 220, side + "ForeArm", f"forearm_{s}", "joint")
        add(lambda p: rope(p, [(e + (k * .046, 0, 0), .037), (e + (k * .09, 0, 0), .040), (w - (k * .040, 0, 0), .028)]), *span(e, w), 420, side + "ForeArm", f"forearm_{s}")
        add(lambda p: ball(p, w - (k * .004, 0, 0), .0290), *span(w, r=.05), 180, side + "Hand", f"hand_{s}", "joint", .004)
        hand(m, side, "shell", triangles=1300, start=-.037)
        add(lambda p: ball(p, h - (0, .004, 0), .078), *span(h, r=.1), 260, side + "UpLeg", "hips", "joint")
        add(lambda p: rope(p, [(h - (-k * .003, .070, 0), .070), (h - (-k * .004, .15, 0), .074), (n + (0, .062, 0), .050)]), *span(h, n), 560, side + "UpLeg", f"thigh_{s}")
        add(lambda p: ball(p, n, .052), *span(n, r=.07), 240, side + "Leg", f"shin_{s}", "joint")
        add(lambda p: rope(p, [(n - (0, .058, 0), .047), (n - (0, .12, .010), .054), (a + (0, .052, 0), .034)]), *span(n, a), 500, side + "Leg", f"shin_{s}")
        add(lambda p: ball(p, a + (0, .004, 0), .038), *span(a, r=.06), 200, side + "Foot", f"foot_{s}", "joint")
        foot = lambda p: np.maximum(blend(.03, rope(p, sole_line(k)), rope(p, [(a - (0, .045, .0), .040), ((k * .110, .045, .09), .030)])), -p[..., 1] + .001)
        m.piece(foot, (k * .108 - .08, -.01, -.12), (k * .108 + .08, .16, .24), .004, 760, [side + "Foot", side + "ToeBase"], f"foot_{s}", "shell", soft=.006)
    m.save(out)


# ---- 2: the street kid ---------------------------------------------------------------------------------------------------------------------
def face(m, skin, hair):
    """A friendly plain face: the eyes sit where the default character's eyes are."""
    ey, ez, ex = 1.697, .0695, .0335

    def head(p):
        a = np.stack([np.abs(p[..., 0]), p[..., 1], p[..., 2]], -1)
        d = blend(.055, ball(p, (0, 1.718, .000), (.0820, .091, .098)), ball(p, (0, 1.634, .032), (.062, .058, .060)))
        d = blend(.03, d, rope(p, [((0, 1.50, -.036), .050), ((0, 1.63, -.012), .047)]))
        d = blend(.02, d, ball(a, (.043, 1.663, .064), (.027, .022, .022)))                      # cheeks
        d = carve(.016, d, ball(a, (ex, ey + .001, ez + .031), (.0275, .0230, .018)))                # eye sockets
        d = blend(.012, d, rope(p, [((0, 1.692, .091), .0058), ((0, 1.668, .108), .0098)], (1.12, 1, 1)))      # nose
        d = blend(.008, d, rope(a, [((0, 1.6355, .0885), .0056), ((.018, 1.6395, .0825), .0040)], (1, .8, 1)))
        ear = carve(.006, ball(a, (.0860, 1.690, -.004), (.0105, .029, .019)), ball(a, (.0965, 1.692, .001), (.008, .018, .010)))
        return blend(.008, d, ear)
    m.piece(head, (-.12, 1.46, -.13), (.12, 1.85, .14), .0032, 3600, ["Head", "Neck", "Spine2"], "head", skin, soft=.010)
    line = lambda x: 1.6345 + 9.5 * x * x                        # the smile
    m.piece(lambda p: np.maximum(np.maximum(np.abs(head(p) - .0002) - .0011, np.hypot(np.maximum(np.abs(p[..., 0]) - .027, 0), p[..., 1] - line(p[..., 0])) - .0017), .05 - p[..., 2]), (-.036, 1.62, .06), (.036, 1.655, .11), .0009, 300, ["Head"], "head", "lips")
    for k in (1, -1):
        eye = np.array((k * ex, ey, ez))
        add = lambda f, look, triangles, step=.0012: m.piece(f, eye - .034, eye + .034, step, triangles, ["Head"], "head", look)
        add(lambda p: ball(p, eye, .0245), "white", 260)
        add(lambda p: ball(p, eye + (-k * .001, 0, .0120), (.0140, .0140, .0135)), "iris", 180)
        add(lambda p: ball(p, eye + (-k * .001, 0, .0208), (.0068, .0068, .0056)), "dark", 90, .0008)
        lid = lambda p: np.maximum(np.abs(ball(p, eye, .0258)) - .0013, -(p[..., 1] - eye[1] - .0125 + .16 * k * (p[..., 0] - eye[0])))
        add(lid, skin, 260, .0010)
        add(lambda p: np.maximum(np.abs(ball(p, eye, .0254)) - .0012, p[..., 1] - eye[1] + .0140), skin, 160, .0010)
        m.piece(lambda p: rope(p, [((k * .017, 1.7400, .0990), .0032), ((k * .036, 1.7430, .0935), .0036), ((k * .056, 1.7330, .0765), .0020)], (1, 1.15, 1)), (min(k * .008, k * .066), 1.720, .060), (max(k * .008, k * .066), 1.755, .115),
                .0014, 160, ["Head"], "head", hair)


def tousled(p, lift):
    """Short hair about the skull: lift is how far it stands off."""
    a = np.arctan2(p[..., 0], p[..., 2] + .01)
    y = p[..., 1]
    wave = .0045 * np.sin(5 * a + 26 * y) + .0030 * np.sin(11 * a - 40 * y + 1.3)
    d = ball(p, (0, 1.718, -.002), (.0820, .092, .099)) - lift - wave * min(1, lift / .012)
    line = np.interp(np.abs(a), (0, .55, .95, 1.25, 1.75, 2.3, 3.2), (1.772, 1.766, 1.735, 1.700, 1.672, 1.612, 1.596))
    return np.maximum(d, .7 * (line - y))


def street(out):
    m = Model("Street", {"hoodie": ("DE6A3F", .9, 0.0), "lining": ("F1E7D6", .9, 0.0), "trousers": ("2C364B", .9, 0.0), "skin": ("C68A64", .62, 0.0), "lips": ("8E4F3E", .6, 0.0), "hair": ("33241E", .8, 0.0),
                         "white": ("F3F0EA", .45, 0.0), "iris": ("5B3A22", .3, 0.0), "dark": ("16161A", .4, 0.0)})
    face(m, "skin", "hair")
    m.piece(lambda p: tousled(p, .002), (-.12, 1.56, -.14), (.12, 1.86, .13), .0034, 700, ["Head"], "head", "hair")
    top = lambda p: np.maximum(blend(.03, tousled(p, .017), *(rope(p, q) for q in (
        [((.045, 1.815, .055), .016), ((.010, 1.832, .086), .015), ((-.030, 1.815, .108), .009)],
        [((.060, 1.800, .030), .016), ((.052, 1.806, .078), .013), ((.022, 1.795, .106), .008)],
        [((-.020, 1.835, .020), .018), ((-.052, 1.822, .060), .014), ((-.068, 1.790, .080), .008)]))), 1.712 - p[..., 1])
    m.piece(top, (-.14, 1.69, -.15), (.14, 1.88, .15), .0036, 1300, ["Head"], "headwear", "hair")

    def body(p):
        a = np.stack([np.abs(p[..., 0]), p[..., 1], p[..., 2]], -1)
        d = stack(p, [(.925, .148, .112, .116, -.004), (.955, .152, .116, .120, -.004), (.975, .166, .130, .130, -.004), (1.08, .160, .126, .118, -.004), (1.22, .164, .128, .118, -.012),
                      (1.36, .176, .130, .120, -.022), (1.44, .156, .108, .110, -.030), (1.50, .098, .080, .084, -.034), (1.56, .062, .058, .060, -.030)])
        sleeve = [((.10, 1.440, -.032), .070), ((.19, 1.450, -.032), .067), ((.250, 1.462, -.032), .063), ((.350, 1.466, -.032), .058), ((.461, 1.466, -.032), .054), ((.60, 1.467, -.032), .049), ((.645, 1.467, -.032), .047)]
        d = blend(.060, d, rope(a, sleeve))
        d = d + .0022 * np.sin(np.abs(p[..., 0]) * 150) * np.exp(-((np.abs(p[..., 0]) - .461) / .05) ** 2)            # folds at the elbow
        d = blend(.012, d, blend(.004, rope(a, [((0, 1.012, .109), .024), ((.074, 1.012, .101), .022)], (1, 1.5, .9)), rope(a, [((0, 1.062, .109), .022), ((.052, 1.062, .104), .021)], (1, 1.5, .9))))                                     # the pocket
        cuff = rope(a, [((.648, 1.467, -.032), .0385), ((.682, 1.467, -.032), .0365)])
        return blend(.006, d, cuff)

    def worn(q):
        x, y = np.abs(q[:, 0]), q[:, 1]
        return np.select([x > .657, (y < .955) & (x < .3)], ["lining", "lining"], "hoodie")
    chest = ["Hips", "Spine", "Spine1", "Spine2", "Neck"] + [s + b for s, _ in SIDES for b in ("Shoulder", "Arm", "ForeArm")]
    s_part, c_part = arm_part("Left"), arm_part("Right")
    m.piece(body, (-.74, .90, -.19), (.74, 1.60, .17), .0058, 5200, chest, lambda q: np.where((q[:, 1] < 1.07) & (np.abs(q[:, 0]) < .3), "hips", np.where(q[:, 0] > 0, s_part(q), c_part(q))), worn, soft=.022,
            cuts=[(X, .245), (X, -.245), (X, .461), (X, -.461), (X, .657), (X, -.657), (X, .688), (X, -.688), (Y, 1.07), (Y, .955)])
    hood = lambda p: blend(.03, torus(p, (0, 1.545, -.026), .082, .078, .023, 14), carve(.02, ball(p, (0, 1.487, -.118), (.098, .082, .050)), ball(p, (0, 1.578, -.088), (.066, .058, .040))))
    m.piece(hood, (-.15, 1.38, -.20), (.15, 1.63, .11), .0045, 1500, ["Spine2", "Neck"], "torso", "hoodie", soft=.03)
    for k in (1, -1):
        m.piece(lambda p: rope(p, [((k * .030, 1.515, .066), .0044), ((k * .036, 1.45, .100), .0040), ((k * .037, 1.385, .1155), .0040), ((k * .037, 1.36, .1155), .0062)]), (min(k * .015, k * .055), 1.34, .05), (max(k * .015, k * .055), 1.53, .13), .0020, 220,
                ["Spine2"], "torso", "lining")
    legs(m, "trousers", hips=[(.86, .108, .100, .108, -.004), (.92, .152, .112, .122, -.004), (.98, .146, .108, .112, -.004), (1.02, .13, .095, .10, -.004)], thigh=(.086, .076, .062), shin=(.059, .064, .046), folds=.0028)
    for side, k in SIDES:
        hand(m, side, "skin")
        a, s = J[side + "Foot"], side.lower()
        cuff = lambda p: np.maximum(rope(p, [(a + (0, .038, -.004), .0445), (a + (0, .006, -.002), .0435)]), a[1] - .012 - p[..., 1])
        m.piece(cuff, (a[0] - .07, .10, -.10), (a[0] + .07, .24, .07), .0040, 260, [side + "Leg", side + "Foot"], lambda q: np.where(q[:, 1] > .150, f"shin_{s}", f"foot_{s}"), "trousers", soft=.02, cuts=[(Y, .150)])
        shoe(m, side, k, "white", "lining", "hoodie", "dark")
    m.save(out)


def legs(m, look, hips, thigh, shin, folds=0.0, colours=None, cuts=()):
    def f(p):
        a = np.stack([np.abs(p[..., 0]), p[..., 1], p[..., 2]], -1)
        d = stack(p, hips)
        d = blend(.045, d, rope(a, [((.092, .885, -.002), thigh[0]), ((.103, .70, .010), thigh[1]), ((.105, .49, .014), thigh[2])]))
        leg = rope(a, [((.105, .49, .014), shin[0]), ((.104, .36, -.008), shin[1]), ((.099, .175, -.024), shin[2])])
        d = blend(.02, d, leg)
        y = p[..., 1]
        return d + folds * (np.sin(y * 170 + 9 * p[..., 0]) * np.exp(-((y - .47) / .055) ** 2) + np.sin(y * 190 - 12 * p[..., 0]) * np.exp(-((y - .20) / .04) ** 2))
    bones = ["Hips", "Spine"] + [s + b for s, _ in SIDES for b in ("UpLeg", "Leg", "Foot")]
    l, r = leg_part("Left"), leg_part("Right")
    m.piece(f, (-.24, .12, -.17), (.24, 1.05, .16), .0056, 3600, bones, lambda q: np.where(q[:, 0] > 0, l(q), r(q)), colours or look, soft=.012, cuts=LEG_CUTS + [(X, 0.0), *cuts])


def shoe(m, side, k, upper, sole, stripe, laces, high=.0):
    a, s = J[side + "Foot"], side.lower()
    bones, low, up = [side + "Foot", side + "ToeBase"], (k * .108 - .085, -.012, -.125), (k * .108 + .085, .20 + high, .245)
    body = lambda p: blend(.028, rope(p, sole_line(k, -.003, .034)), rope(p, [(a + (0, .000 + high, -.004), .0400), (a - (0, .05, -.004), .0420), ((k * .109, .062, .055), .0330), ((k * .113, .040, .120), .030)]))
    shut = lambda p: np.maximum(body(p), np.maximum(p[..., 1] - .152 - high, .012 - p[..., 1]))
    m.piece(shut, low, up, .0036, 900, bones + [side + "Leg"], f"foot_{s}", upper, soft=.008)
    m.piece(lambda p: np.maximum(np.maximum(rope(p, sole_line(k, .0045, .030)), p[..., 1] - .031), .001 - p[..., 1]), low, up, .0036, 420, bones, f"foot_{s}", sole, soft=.006)
    band = lambda p: np.maximum(body(p) - .0022, np.abs(p[..., 2] - .012 + .55 * (p[..., 1] - .06)) - .0085)
    m.piece(lambda p: np.maximum(band(p), np.maximum(.030 - p[..., 1], p[..., 1] - .088)), low, up, .0030, 260, bones, f"foot_{s}", stripe, soft=.006)
    for i in range(4):
        z = .046 + .022 * i
        c = lambda p: np.maximum(body(p) - .0032, np.maximum(np.abs(p[..., 2] - z + .5 * (p[..., 1] - .08)) - .0038, np.maximum(np.abs(p[..., 0] - k * .110) - .021, .058 - p[..., 1])))
        m.piece(c, low, up, .0026, 90, bones, f"foot_{s}", laces, soft=.006)


# ---- 3: the scout --------------------------------------------------------------------------------------------------------------------------
def scout(out):
    m = Model("Scout", {"suit": ("3B4657", .85, 0.0), "shell": ("ECE8DF", .5, 0.0), "accent": ("F2B32C", .55, 0.0), "dark": ("1C2027", .6, 0.0), "visor": ("0E1420", .12, 0.0), "eyes": ("BFF3FF", .4, 0.0, "8FE6F7")})
    core = lambda p: blend(.05, ball(p, (0, 1.716, .000), (.086, .100, .102)), ball(p, (0, 1.640, .026), (.060, .064, .064)))
    m.piece(lambda p: blend(.03, core(p), rope(p, [((0, 1.50, -.036), .054), ((0, 1.63, -.012), .050)])), (-.12, 1.45, -.13), (.12, 1.85, .13), .0045, 900, ["Head", "Neck", "Spine2"], "head", "suit", soft=.010)
    window = lambda p, grow=0.0: box(p, (0, 1.694, .10), (.074 + grow, .037 + grow, .110), .030 + grow)
    m.piece(lambda p: np.maximum(core(p) - .0085, np.maximum(window(p), .012 - p[..., 2])), (-.12, 1.62, 0), (.12, 1.77, .14), .0030, 700, ["Head"], "head", "visor")
    for k in (1, -1):
        eye = lambda p: np.maximum(core(p) - .0105, rope(p, [((k * .0300, 1.683, .1), .0095), ((k * .0300, 1.705, .1), .0095)], (1, 1, 9)))
        m.piece(eye, (k * .030 - .02, 1.66, .06), (k * .030 + .02, 1.73, .13), .0016, 160, ["Head"], "head", "eyes")
    shell = lambda p: ball(p, (0, 1.722, -.006), (.105, .110, .121))
    helmet = lambda p: carve(.006, np.maximum(blend(.03, shell(p), ball(p, (0, 1.640, .010), (.080, .055, .090))), 1.612 + .10 * p[..., 2] - p[..., 1]), window(p, .006))
    ridge = lambda q: np.where((np.abs(q[:, 0]) < .013) & (q[:, 1] > 1.70), "accent", "shell")
    m.piece(helmet, (-.14, 1.58, -.16), (.14, 1.86, .15), .0040, 1700, ["Head"], "headwear", ridge, cuts=[(X, .013), (X, -.013)])
    for k in (1, -1):
        m.piece(lambda p: np.maximum(np.hypot(p[..., 1] - 1.690, p[..., 2] + .016) - .029, np.abs(p[..., 0] - k * .101) - .012) - .003, (min(k * .08, k * .125), 1.64, -.07), (max(k * .08, k * .125), 1.74, .04), .0030, 200, ["Head"], "headwear", "accent")

    def body(p):
        a = np.stack([np.abs(p[..., 0]), p[..., 1], p[..., 2]], -1)
        d = stack(p, [(.94, .136, .100, .108, -.004), (1.02, .130, .098, .096, -.004), (1.12, .126, .098, .090, -.006), (1.24, .144, .108, .098, -.012), (1.37, .162, .112, .104, -.022), (1.45, .146, .096, .098, -.030),
                      (1.51, .090, .072, .076, -.034), (1.575, .062, .060, .062, -.028)])
        sleeve = [((.13, 1.456, -.032), .064), ((.235, 1.466, -.032), .056), ((.330, 1.467, -.032), .052), ((.461, 1.467, -.032), .044), ((.53, 1.467, -.032), .045), ((.68, 1.467, -.032), .034)]
        return blend(.055, d, rope(a, sleeve))
    s_part, c_part = arm_part("Left"), arm_part("Right")
    chest = ["Hips", "Spine", "Spine1", "Spine2", "Neck"] + [s + b for s, _ in SIDES for b in ("Shoulder", "Arm", "ForeArm")]
    band = lambda q: np.where((np.abs(q[:, 0]) > .352) & (np.abs(q[:, 0]) < .378), "accent", "suit")
    m.piece(body, (-.74, .92, -.17), (.74, 1.61, .14), .0058, 4200, chest, lambda q: np.where((q[:, 1] < 1.07) & (np.abs(q[:, 0]) < .3), "hips", np.where(q[:, 0] > 0, s_part(q), c_part(q))), band, soft=.022,
            cuts=[(X, .245), (X, -.245), (X, .461), (X, -.461), (X, .688), (X, -.688), (Y, 1.07), (X, .352), (X, -.352), (X, .378), (X, -.378)])
    shape = lambda p: np.maximum(np.abs(p[..., 0]) - (.118 + .35 * np.minimum(p[..., 1] - 1.33, 0)), np.maximum(1.205 - p[..., 1], p[..., 1] - 1.462))
    m.piece(lambda p: np.maximum(body(p) - .014, shape(p)), (-.16, 1.17, -.17), (.16, 1.49, .14), .0044, 1500, ["Spine1", "Spine2"], "torso", lambda q: np.where((np.abs(q[:, 1] - 1.300) < .011) & (q[:, 2] > 0), "accent", "shell"), soft=.02, cuts=[(Y, 1.289), (Y, 1.311)])
    m.piece(lambda p: np.maximum(body(p) - .010, np.abs(p[..., 1] - 1.005) - .021), (-.2, .96, -.17), (.2, 1.05, .14), .0040, 500, ["Hips", "Spine"], "hips", "dark", soft=.02)
    m.piece(lambda p: box(p, (0, 1.005, .108), (.026, .018, .010), .005), (-.04, .97, .08), (.04, 1.04, .13), .0025, 120, ["Hips"], "hips", "accent")
    m.piece(lambda p: torus(p, (0, 1.560, -.026), .066, .064, .017, 10), (-.1, 1.5, -.12), (.1, 1.62, .07), .0040, 500, ["Neck", "Spine2"], "torso", "dark", soft=.02)
    legs(m, "suit", hips=[(.86, .100, .092, .102, -.004), (.92, .144, .104, .116, -.004), (.98, .138, .101, .108, -.004), (1.02, .128, .094, .096, -.004)], thigh=(.082, .070, .054), shin=(.051, .056, .040))
    for side, k in SIDES:
        s = side.lower()
        u, e, n, a = J[side + "Arm"], J[side + "ForeArm"], J[side + "Leg"], J[side + "Foot"]
        pad = lambda p: np.maximum(ball(p, u + (k * .022, .010, 0), (.082, .072, .078)), 1.462 - p[..., 1] - .5 * k * (p[..., 0] - u[0] - k * .02))
        m.piece(pad, u - .11, u + .11, .0042, 420, [side + "Arm", side + "Shoulder"], "torso", "shell", soft=.02)
        elbow = lambda p: np.maximum(ball(p, e + (0, 0, -.014), (.056, .046, .050)), p[..., 2] - e[2] + .004)
        m.piece(elbow, e - .08, e + .08, .0038, 240, [side + "Arm", side + "ForeArm"], lambda q: np.where(np.abs(q[:, 0]) < abs(e[0]), f"upper_arm_{s}", f"forearm_{s}"), "shell", soft=.03, cuts=[(X, e[0])])
        knee = lambda p: np.maximum(ball(p, n + (0, 0, .018), (.056, .074, .056)), n[2] + .006 - p[..., 2])
        m.piece(knee, n - .1, n + .1, .0040, 320, [side + "UpLeg", side + "Leg"], lambda q: np.where(q[:, 1] > .49, f"thigh_{s}", f"shin_{s}"), "shell", soft=.03, cuts=[(Y, .49)])
        guard = lambda p: np.maximum(rope(p, [((k * .104, .36, .000), .060), ((k * .100, .23, -.012), .053)]), np.maximum(.018 - p[..., 2], np.maximum(p[..., 1] - .385, .215 - p[..., 1])))
        m.piece(guard, (k * .1 - .09, .19, -.02), (k * .1 + .09, .42, .09), .0040, 260, [side + "Leg"], f"shin_{s}", "shell")
        hand(m, side, lambda q: np.where(np.abs(q[:, 0]) < abs(J[side + "Hand"][0]) - .012, "shell", "dark"), thick=1.10, triangles=1500, start=.020, cuts=[(X, k * (abs(J[side + "Hand"][0]) - .012))])
        boot = lambda p: np.maximum(rope(p, [(a + (0, .095, -.004), .0525), (a + (0, .0, -.002), .0460)]), np.maximum(p[..., 1] - .222, .12 - p[..., 1]))
        m.piece(boot, (a[0] - .08, .09, -.11), (a[0] + .08, .26, .07), .0040, 260, [side + "Leg", side + "Foot"], lambda q: np.where(q[:, 1] > .150, f"shin_{s}", f"foot_{s}"), "dark", soft=.02, cuts=[(Y, .150)])
        shoe(m, side, k, "dark", "shell", "accent", "shell")
    m.save(out)


if __name__ == "__main__":
    args = sys.argv[sys.argv.index("--") + 1:]
    os.makedirs(args[0], exist_ok=True)
    for name in args[1:] or ("mannequin", "street", "scout"):
        {"mannequin": mannequin, "street": street, "scout": scout}[name](os.path.join(args[0], name + ".glb"))
