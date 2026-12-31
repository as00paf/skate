"""The pictures of the humanoid block-outs beside the default character (AST-130): writes a skate batch file that builds a throw-away scene and captures it.

    skate create Looks --folder <folder>            then humanoid_looks.py -- <folder>/Looks/Assets/Models
    copy assets/Animations/{Skate,Parkour,Combat} of this repo to <folder>/Looks/Assets/Animations
    python3 tools/scripts/humanoid_pictures.py out.jsonl [idle] [run] [moves] [face] [hands] [accent] [worn]
    skate batch <folder>/Looks out.jsonl --dry-run  the pictures land in Looks/Captures/<name>/"""
import json
import sys

SCENE = "MainScene"
SUN = 13.6
ORANGE = (.94, .50, .12)
WHO = {"James": "engine:Models/james.glb", "Block": "Assets/Models/block.glb", "Runner": "Assets/Models/runner.glb", "Buddy": "Assets/Models/buddy.glb"}
CLIPS = "Assets/Animations/"
lines = []


def op(name, /, **args):
    lines.append({"op": name, "args": {"scene": SCENE, **args}})


def person(name, who, x, clip, turn=0.0, z=0.0):
    op("entity.createPrimitive", type="CUBE", name=name, halfExtents="1,1,1", body="NONE")
    op("entity.transform", entity=name, position=f"{x},0,{z}", rotation=f"0,{turn},0", scale="1,1,1")
    op("material.setModel", entity=name, model=WHO[who])
    op("material.assign", entity=name, kind="removeOverride")
    op("animation.apply", entity=name, animation=CLIPS + clip, skipMissingBones=True)
    op("component.set", entity=name, component="Animator", fields={"isPlaying": True})
    if who != "James":
        op("component.add", entity=name, type="AppearanceComponent")
        accent(name, ORANGE)


def accent(name, tint):
    op("component.set", entity=name, component="AppearanceComponent", fields={"skinMaterial": "humanoid_accent", "skinTint": dict(zip("xyzw", (*tint, 1)))})


def shot(name, view, yaw=0.0, pitch=0.0, fov=30, size=(1600, 900), at="30"):
    op("scene.capture", view=",".join(map(str, view)), yaw=yaw, pitch=pitch, fov=fov, width=size[0], height=size[1], at=at, ui=False, sheet=False, out=f"Captures/{name}")


def row(clip, turn=0.0, gap=1.15):
    for i, who in enumerate(WHO):
        person(f"P_{who}", who, (i - 1.5) * gap, clip, turn)


def clear():
    for who in WHO:
        op("entity.delete", entity=f"P_{who}")


def main():
    want = sys.argv[2:] or ["idle", "run", "moves", "face", "hands", "accent", "worn"]
    op("environment.applyPreset", preset="CLEAR_DAY")
    op("environment.set", property="timeOfDay", value=SUN)
    op("entity.createPrimitive", type="CUBE", name="Ground", halfExtents="30,0.05,30")
    op("entity.transform", entity="Ground", position="0,-0.05,0", rotation="0,0,0", scale="30,0.05,30")
    op("material.assign", entity="Ground", kind="override")
    op("material.edit", entity="Ground", values={"baseColor": [.46, .48, .50, 1], "roughness": .95, "metallic": 0})
    if "idle" in want:
        for name, turn in (("front", 0), ("side", 90), ("back", 180), ("angle", 35)):
            row("idle_0.fbx", turn)
            shot(f"idle-{name}", (0, 1.05, 6.6), pitch=1.5, fov=21, size=(1800, 860))
            clear()
    if "run" in want:
        for name, turn in (("side", 90), ("angle", 35), ("back", 145)):
            row("running.fbx", turn, 1.5)
            shot(f"run-{name}", (0, 1.05, 7.6), pitch=1.5, fov=20, size=(1800, 700), at="8,14,20,26")
            clear()
    if "face" in want:
        row("idle_0.fbx", 0, .62)
        shot("face", (0.03, 1.62, 3.0), fov=17, size=(1800, 640))
        clear()
    if "moves" in want:
        for name, clip, at, turn in (("skate", "Skate/skate_ride.skanim", "30", 50), ("crouch", "Parkour/parkour_crouch_walk.skanim", "15", 50), ("aim", "Combat/combat_aim_neutral.skanim", "10", 40)):
            row(clip, turn)
            shot(f"move-{name}", (0, .95, 6.6), pitch=1.5, fov=19, size=(1800, 760), at=at)
            clear()
    if "hands" in want:
        row("Combat/combat_aim_neutral.skanim", 0, .62)
        shot("hands", (-.12, 1.50, 2.9), fov=17, size=(1800, 560), at="10")
        clear()
    if "accent" in want:
        row("idle_0.fbx", 25, 1.0)
        for who, tint in zip(list(WHO)[1:], ((.12, .62, .90), (.60, .82, .20), (.88, .18, .30))):
            accent(f"P_{who}", tint)
        shot("accent", (0, 1.05, 6.6), pitch=1.5, fov=20, size=(1800, 800))
        clear()
    if "worn" in want:
        row("idle_0.fbx", 25, .62)
        for who in WHO:
            op("component.add", entity=f"P_{who}", type="EquipmentComponent")
            op("component.set", entity=f"P_{who}", component="EquipmentComponent", fields={"equipped": {"HEAD": {"itemId": "skate.hat", "count": 1}, "EYES": {"itemId": "skate.glasses", "count": 1}}})
        shot("worn", (0.03, 1.62, 3.0), fov=17, size=(1800, 640))
        clear()
    with open(sys.argv[1], "w") as out:
        out.write("".join(json.dumps(q) + "\n" for q in lines))


if __name__ == "__main__":
    main()
