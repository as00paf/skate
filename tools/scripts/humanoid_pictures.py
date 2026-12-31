"""The pictures of the default humanoid beside James (AST-130): writes a skate batch file that builds a throw-away scene and captures it.

    skate create Looks --folder <folder>            then humanoid.py -- <folder>/Looks/Assets/Models/humanoid.glb
    copy assets/Animations/{Skate,Parkour,Combat,Swim} of this repo to <folder>/Looks/Assets/Animations
    python3 tools/scripts/humanoid_pictures.py out.jsonl [idle] [close] [run] [moves] [accent] [worn] [clips]
    skate batch <folder>/Looks out.jsonl --dry-run  the pictures land in Looks/Captures/<name>/"""
import json
import sys

SCENE = "MainScene"
SUN = 13.6
BLUE = (.10, .42, .95)
WHO = {"James": "engine:Models/james.glb", "Humanoid": "Assets/Models/humanoid.glb"}
CLIPS = "Assets/Animations/"
CHECKED = [f"Parkour/Mixamo/parkour_{n}.skanim" for n in ("balance", "braced_hop_right", "climb_up", "crawl", "hang", "jump_down", "ladder", "ledge_drop", "ledge_grab", "monkey_bars", "roll_to_run", "rope_swing",
           "run_and_swing", "run_slide", "shimmy_left", "shimmy_right", "step_up", "vault", "vault_2", "wall_down", "wall_run_climb", "wall_run_left", "wall_run_right", "wall_up")]
CHECKED += [f"Parkour/{n}.skanim" for n in ("ParkourClimbUp1m", "ParkourIdle", "ParkourJumpLand", "ParkourJumpLoop", "ParkourJumpStart", "ParkourRoll", "parkour_crouch_idle", "parkour_crouch_walk")]
CHECKED += [f"Combat/combat_{n}.skanim" for n in ("aim_down", "aim_neutral", "aim_up", "death", "fire", "hit", "melee")]
CHECKED += [f"Swim/Mixamo/swim_{n}.skanim" for n in ("dive_in", "surface", "tread", "under", "under_idle")] + [f"Skate/skate_{n}.skanim" for n in ("ollie", "push", "ride")]
FAR = ("ParkourRoll", "parkour_roll_to_run", "parkour_run_and_swing", "parkour_vault", "parkour_vault_2", "parkour_wall_run_climb", "swim_dive_in")          # they travel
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
        accent(name, BLUE)


def accent(name, tint):
    op("component.set", entity=name, component="AppearanceComponent", fields={"skinMaterial": "humanoid_accent", "skinTint": dict(zip("xyzw", (*tint, 1)))})


def shot(name, view, yaw=0.0, pitch=0.0, fov=30, size=(1600, 900), at="30"):
    op("scene.capture", view=",".join(map(str, view)), yaw=yaw, pitch=pitch, fov=fov, width=size[0], height=size[1], at=at, ui=False, sheet=False, out=f"Captures/{name}")


def row(clip, turn=0.0, gap=1.15):
    for i, who in enumerate(WHO):
        person(f"P_{who}", who, (i - .5) * gap, clip, turn)


def clear():
    for who in WHO:
        op("entity.delete", entity=f"P_{who}")


def main():
    want = sys.argv[2:] or ["idle", "close", "run", "moves", "accent", "worn", "clips"]
    op("environment.applyPreset", preset="CLEAR_DAY")
    op("environment.set", property="timeOfDay", value=SUN)
    op("entity.createPrimitive", type="CUBE", name="Ground", halfExtents="30,0.05,30")
    op("entity.transform", entity="Ground", position="0,-0.05,0", rotation="0,0,0", scale="30,0.05,30")
    op("material.assign", entity="Ground", kind="override")
    op("material.edit", entity="Ground", values={"baseColor": [.46, .48, .50, 1], "roughness": .95, "metallic": 0})
    if "idle" in want:
        for name, turn in (("front", 0), ("side", 90), ("back", 180), ("angle", 35)):
            row("idle_0.fbx", turn)
            shot(f"idle-{name}", (0, .97, 6.6), pitch=1, fov=18, size=(1000, 1000))
            clear()
    if "close" in want:
        person("P_Humanoid", "Humanoid", 0, "idle_0.fbx", 25)
        shot("close-head", (0, 1.60, 2.4), fov=14, size=(1200, 1000))
        shot("close-chest", (0, 1.25, 3.0), fov=18, size=(1200, 1000))
        shot("close-legs", (0, .42, 3.4), pitch=4, fov=17, size=(1200, 1000))
        op("entity.delete", entity="P_Humanoid")
        person("P_Humanoid", "Humanoid", 0, "Combat/combat_aim_neutral.skanim", 20)
        shot("close-hands", (.35, 1.45, 2.4), fov=13, size=(1200, 1000), at="10")
        op("entity.delete", entity="P_Humanoid")
    if "run" in want:
        for name, turn in (("side", 90), ("angle", 35), ("back", 145)):
            row("running.fbx", turn, 1.5)
            shot(f"run-{name}", (0, 1.0, 7.6), pitch=1, fov=17, size=(1200, 860), at="8,14,20,26")
            clear()
    if "moves" in want:
        for name, clip, at, turn in (("climb", "Parkour/Mixamo/parkour_climb_up.skanim", "20,45,70,95", 140), ("aim", "Combat/combat_aim_neutral.skanim", "10", 40), ("skate", "Skate/skate_ride.skanim", "30", 50),
                                     ("crouch", "Parkour/parkour_crouch_walk.skanim", "15", 50)):
            row(clip, turn, 1.4)
            up = .75 if name == "climb" else 0
            shot(f"move-{name}", (0, 1.0 + up, 7.6), pitch=1, fov=18 + up * 10, size=(1200, 900), at=at)
            clear()
    if "accent" in want:
        for i, tint in enumerate((BLUE, (.94, .50, .12), (.60, .82, .20), (.88, .18, .30))):
            person(f"P_{i}", "Humanoid", (i - 1.5) * .8, "idle_0.fbx", 25)
            accent(f"P_{i}", tint)
        shot("accent", (0, .97, 6.6), pitch=1, fov=18, size=(1600, 1000))
        for i in range(4):
            op("entity.delete", entity=f"P_{i}")
    if "worn" in want:
        for name, turn in (("front", 25), ("back", 205)):
            row("idle_0.fbx", turn, .62)
            for who in WHO:
                op("component.add", entity=f"P_{who}", type="EquipmentComponent")
                op("component.set", entity=f"P_{who}", component="EquipmentComponent", fields={"equipped": {"HEAD": {"itemId": "skate.hat", "count": 1}, "EYES": {"itemId": "skate.glasses", "count": 1}}})
            shot(f"worn-{name}", (0.03, 1.62, 3.0), fov=14, size=(1400, 760))
            clear()
    if "clips" in want:
        for clip in CHECKED:
            name = clip.split("/")[-1].split(".")[0]
            far = name in FAR
            row(clip, 40, 1.6)
            shot("clip-" + name, (2.6, 1.2, 15) if far else (0, 1.0, 8.4), pitch=1, fov=30 if far else 22, size=(640, 480), at="8,24,40,56")
            clear()
    with open(sys.argv[1], "w") as out:
        out.write("".join(json.dumps(q) + "\n" for q in lines))


if __name__ == "__main__":
    main()
