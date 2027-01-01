---
name: skate-animation
description: "Animation: clips, controllers and state machines, blend trees, layers and masks, root motion, IK targets, foot IK and animation LOD. Use for animation clips, controllers, masks, root motion and IK. Not for audio (skate-audio), gameplay code (skate-scripting) or placing characters in a level (skate-scenes)."
---

# Skate Animation

Characters animate through an `Animator` component on an entity that has a skeleton (a rigged model: `.fbx`,
`.glb`). The Animator either plays one clip, or runs an **animator controller**: a state machine file
(`Assets/Animations/<name>.controller.json`) whose states play clips and whose transitions fire on parameters.
Gameplay decides *which* state a character should be in; the controller decides *how* it blends there.

## Files

| File | What it is | Operations |
|---|---|---|
| `.fbx`, `.glb`, `.gltf` | Imported animations (and rigs). Read-only: convert one to edit it. | `animation.apply`, `animation.createClip` with `--source` |
| `.skanim` | The engine's clip format (JSON): `name`, `fps`, `duration` (s), `loop`, `tracks`, `events`, `ikCurves`, `warpWindows`. | `animation.createClip`, `animation.editClip`, `animation.saveClip` |
| `.controller.json` | Animator controller: states, transitions, parameters, blend trees, layers. | `animation.createController`, `animation.editController`, `animation.saveController`, `animation.setController` |

Paths are project-relative. Engine animations (`engine:Animations/walking.fbx`, `idle_0`, `running`, `jump`, ...)
must be copied into the project first with `asset.copyEngineAsset` (skate-project), because the animation
operations read files from the project folder.

## Putting animation on a character

1. Place a rigged model (skate-scenes). Check it has a skeleton: `skate op entity.get . --scene <scene> --path <entity>`
   lists its `bones`.
2. Add its clips: `animation.apply --entity <path> --animation Assets/Animations/run.fbx` once per clip. The first
   call adds the `Animator`. A file with one animation gives a clip named after the file; the clips of a file with
   several keep their own names, and `--name` picks one: `--animation Assets/Models/kid.glb --name wave`.
   A clip that moves bones the character lacks (the fingers of a Mixamo clip on a simple rig) is refused, and the
   message lists those bones. `--skipMissingBones true` applies it without their tracks.
3. One looping clip and no logic: turn playback on with `component.set --component Animator --fields
   '{"isPlaying": true}'`. The Animator plays its first clip. It plays nothing while `isPlaying` is off.
4. Otherwise write a controller (below) and assign it with `animation.setController`.
5. Optional: `animation.setMask`, `animation.setRootMotion`, `animation.setLod`, an `IkSetup` with
   `animation.createIkTarget`, a `FootIkComponent` (fields in `references/components.md`).

## The controller format

```json
{
  "name": "hero",
  "defaultState": "idle",
  "parameters": [{"name": "speed", "type": "FLOAT"}, {"name": "jump", "type": "TRIGGER"}],
  "states": [
    {"name": "idle", "motion": "idle", "loop": true},
    {"name": "move", "motion": "locomotion", "loop": true},
    {"name": "jump", "motion": "jump", "loop": false, "events": [{"time": 0.1, "name": "jump_takeoff"}]}
  ],
  "motions": {
    "locomotion": {"type": "blend1d", "parameter": "speed", "children": [
      {"threshold": 0.0, "motion": {"type": "clip", "clip": "idle"}},
      {"threshold": 2.0, "motion": {"type": "clip", "clip": "walk"}},
      {"threshold": 6.0, "motion": {"type": "clip", "clip": "run"}}]}
  },
  "transitions": [
    {"from": "idle", "to": "move", "conditions": [{"parameter": "speed", "op": "GREATER", "threshold": 0.1}], "duration": 0.2},
    {"from": "move", "to": "idle", "conditions": [{"parameter": "speed", "op": "LESS", "threshold": 0.1}], "duration": 0.25},
    {"from": null, "to": "jump", "conditions": [{"parameter": "jump", "op": "TRIGGER"}], "duration": 0.1},
    {"from": "jump", "to": "idle", "hasExitTime": true, "exitTime": 0.9, "duration": 0.2}
  ]
}
```

- **States** play a `motion`: a key of `motions` (a blend tree), else a clip name on the Animator. An empty motion
  plays the rest pose. `speed` scales playback; `pinRoot` keeps baked root movement out (climbs, dives). `mirrorBy`
  names a bool parameter: while it is true the state plays with left and right swapped (the skater's `goofy`).
- **Clip names** are the animation names on the Animator (`entity.get` lists them). `clips` (a list of project paths
  or asset GUIDs) loads extra clips with the controller. The operations save each project clip as its GUID, so renaming
  a clip keeps the controller working. Of a file with several clips, `clips` loads only the first: put the others on
  the Animator with `animation.apply --name`.
- **Transitions:** `from: null` is "any state" (`exceptFrom` lists states it must not leave). Conditions all hold
  at once. Ops: `GREATER`, `LESS`, `EQUALS` (float, with `threshold`), `TRUE`, `FALSE` (bool), `TRIGGER` (fires once,
  then resets). `duration` is the crossfade in seconds. `hasExitTime` waits until normalized time `exitTime` (0..1).
- **Parameters** may be declared with a `default`; undeclared ones are inferred from their conditions.
- **Blend trees:** `blend1d` (one parameter, children by `threshold`, sorted) and `blend2d` (`parameterX`,
  `parameterY`, children with `x` and `y`), nested freely.
- **Events:** `{"time": t, "name": n}` with `t` normalized 0..1 in the state. A name starting with `footstep`
  plays a footstep sound for the surface under the character and stamps a footprint, with no code. The `events` of a
  `.skanim` clip are sent too, by every state that plays it: put an event in the clip or in the state, not in both.
- **Layers** (`layers`): each has `name`, `defaultState`, `states`, `transitions`, a `mask`, `blend` (`OVERRIDE` or
  `ADDITIVE`) and `weight` 0..1. An upper-body layer (`"mask": {"preset": "UPPER_BODY"}`) aims or waves over the
  base layer's walk.
- Run `animation.saveController --path <file>` after editing a file by hand: it validates and rewrites it.

`animation.createController` writes a new file and fails when it exists; `animation.editController` replaces the
whole content of an existing one. Both take the full JSON, so read the file first, change it and send it back.

## Who sets the parameters

- The engine's character systems (walking, swimming, combat, the skater) set their own parameters on the
  `CharacterAnimationComponent`. Copy `engine:Animations/humanoid.controller.json` and keep its parameter names to
  get locomotion for free; add states and layers around them. `blendTimes` there overrides fades per state.
- Scripts set them with `ScriptAnimator` (`ctx.entity.getComponent("Animator")`): `setFloat`, `setBool`, `setTrigger`,
  `play`. They receive the controller's events with `ctx.events.on("animation.event")` (skate-scripting).

## Masks, root motion, LOD, IK

- `animation.setMask --mask '{"preset": "UPPER_BODY"}'`: presets `FULL_BODY`, `UPPER_BODY`, `LOWER_BODY`, `SUBTREE`
  (with `rootBone`, a bone or humanoid name such as `LeftArm`). Bones outside the mask keep the base pose.
- `animation.setRootMotion --rootMotion '{"enabled": true}'`: fields `rootBone` (blank: hips), `horizontal`,
  `vertical` (climbs), `yaw`, `applyToObject` (move the entity itself when no gameplay controller does it).
- **Hips:** with root motion off, a clip from an `.fbx`, `.glb` or `.gltf` plays in place. Its hips turn and go up and
  down, but their sideways and forward movement is dropped, a lean or a side step included. Turn root motion on with
  `applyToObject`, or move the entity from a script. A `.skanim` made with `animation.createClip --source` never has that
  movement, with root motion on or off.
- `animation.setLod --lod '{"nearDistance": 15, "farDistance": 40, "midRate": 30, "farRate": 10, "offscreenRate": 4}'`:
  update rates per distance. Lower rates for crowds; never for the player.
- IK: add an `IkSetup` with `chains`, then `animation.createIkTarget --chain <name>` makes a target child at the
  chain's end bone. Move that child (skate-scenes) and the limb follows. `FootIkComponent` plants feet on slopes and
  stairs; its fields are tuned for humanoids already.
- **Which object an IK chain reaches for:** its `target` is a name, and the nearest object of that name wins: first under
  the character, then under its parent, then under that one's parent, up to the whole scene. So two sleds can each hold a
  rider and a steering with a `GripL`, and each rider holds its own. Inside another character (an entity with its own
  `IkSetup`) nothing is found. A hidden object still counts, so give the grips of a spare steering other names.
- **Another target while the game runs:** a script moves the rider under the other sled with
  `rider.setParent(otherSled, false)`, or the steering with its targets under the rider's sled. The chains then reach for
  the nearest target again, at once. For another place on the same object, move the target itself
  (`transform.position`). When no target is found, the limb goes back to the clip over `rampSeconds`.
- **A target that moves:** the limbs reach for where a target, or a goal set by code, is in the frame that is drawn, also
  on a vehicle at full speed. Put the target where the hand belongs; never move it ahead to make up for a delay.
- `WarpTarget` lands a clip's warp window on an object (vaults, ledge grabs).
- `BoneAttachment` keeps an entity on a bone: a hat on the head, a sword in a hand, or an empty entity that marks a place.
  The entity must be a direct child of the entity with the skeleton. `socket` is one of `head`, `eyes`, `neck`, `torso`,
  `hips`, `leftHand` and `rightHand` (upper and lower case count), or a socket of the character's own skeleton config.
  Another name moves nothing: the log then says so once and lists the sockets this skeleton has.

## Worked example

A character that idles and waves now and then, with no parameters (only exit-time transitions). First write and
validate the controller (`skate batch . hero.jsonl`):

```jsonl
{"op": "animation.createController", "args": {"path": "Assets/Animations/hero.controller.json", "controller": {"name": "hero", "defaultState": "idle", "states": [{"name": "idle", "motion": "idle"}, {"name": "wave", "motion": "wave", "loop": false}], "transitions": [{"from": "idle", "to": "wave", "hasExitTime": true, "exitTime": 1.0, "duration": 0.2}, {"from": "wave", "to": "idle", "hasExitTime": true, "exitTime": 0.95, "duration": 0.3}]}}}
{"op": "animation.saveController", "args": {"path": "Assets/Animations/hero.controller.json"}}
```

Then, on the rigged character `Hero` with the clip files in `Assets/Animations/`:

```
skate op animation.apply . --scene MainScene --entity Hero --animation Assets/Animations/idle.fbx
skate op animation.apply . --scene MainScene --entity Hero --animation Assets/Animations/wave.fbx
skate op animation.setController . --scene MainScene --entity Hero --controller Assets/Animations/hero.controller.json
skate op entity.get . --scene MainScene --path Hero
```

The last command shows the Animator with both clips and its `controllerPath`.

## Common mistakes

- Applying an animation to an entity without a skeleton: `animation.apply` refuses. Apply it to the rigged model.
- `animation.setController` before the clips: it refuses a controller whose states name clips the Animator does not
  have (and any controller on an entity without a skeleton). Apply the clips first, or list them in `clips`.
- Event times in seconds: controller events are normalized (0..1); `.skanim` events are in seconds.
- Editing a `.controller.json` while the editor has it open in the Animator window: the window overwrites it.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
