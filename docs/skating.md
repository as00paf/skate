# Skating: a built-in engine feature

Skating is part of the engine, like swimming, traversal and locomotion. Every project has it, whatever template it
started from; nothing has to be switched on. The engine installs the skate systems at startup
(`SkateFeature`, one of the `BuiltInFeatures`), and they act only on objects that carry the skate components. A
scene without a skater runs no skate work, and its pause menu shows no skate options.

The Skate template's `MainScene` is the sample that shows every part of it (skatepark, camera spots, trails, swim
basin). The in-editor guide is the **Skating** help article (Help window, or Getting started > Where to go next).

## Add skating to a project

### With the prefabs

In the editor, open the **Asset Browser**, tab **Prefabs**, group **Player**:

- **Skater** spawns a ready skater: the James model and its animations, a rigid body and box collider, on-foot
  locomotion, swimming and climbing out of water, foot IK, an inventory and equipment, and the three skate components.
- **Jimbo** spawns the engine's default character, standing idle, for anything but skating. **Appearance > Skin Tint** is
  the colour of his markings.
- **Skateboard** spawns a board. In Play, the skater walks up to it and gets on with **E** (gamepad **Y**).

Game code spawns the same objects with `PrefabsGenerator.spawn(PrefabType.SKATER)` and
`spawn(PrefabType.SKATEBOARD)`.

### On your own character

Add the skate components from **Properties > Add Component**, group **Gameplay**:

| Component | What it holds |
|---|---|
| `SkateStateComponent` (Skate State) | the riding state machine and its tuning, in sections: Input, Push, Ride, Air, Grab, Grind, Manual, Bail, Tricks, Network Prediction, Animations |
| `SkateComboComponent` (Skate Combo) | the combo link window and the running combo |
| `SkateTrickInputComponent` (Skate Trick Input) | trick stick and button reading for the chosen control scheme |

The systems skate an object only when it is a top-level object with all three **and** `PlayerController`,
`InputStateComponent`, `GroundStateComponent` and `RigidBody3D`. An object that misses one is left alone. The Skater
prefab is the reference set-up; copy what it adds when you build a different character.

## What the engine runs

`SkateFeature.install` adds these systems once per engine:

| System | Job |
|---|---|
| `SkateIntentSystem` | reads the skate actions and writes the skater's motion intent and animation request |
| `SkateStateSystem` | the state machine: push, ride, ollie, flip, grind, manual, bail; takes part in respawns |
| `SkateLandingLookSystem` | in the air, turns the skater's head toward where it will land (look IK) |
| `SkateSurfaceSystem` | the surface under the board (or the feet while walking) |
| `SkateSurfaceAudioSystem` | the rolling sound for that surface |
| `SkateSurfaceParticlesSystem` | dust and sparks on landings, sharp turns and bails |
| `SkateBailCraterSystem` | presses a crater into sand or snow on a bail |
| `SpotCameraSystem` | camera spots for skaters (`SkateStateComponent.spotCamera`) |
| `SkateCustomizationSystem` | while the game runs, dresses the player's skater and recolours its board from the Customize options |
| `LookPreviewSystem` | while the Customize screen is open, films the skater and an upright copy of its board |

`SkateFeature.register` adds the skate input actions (`SkateActions`), the skate item set (`SkateItems`) and the
skater's network prediction model.

## Controls and game options

The controls are in [controls.md](controls.md): on the board only a gamepad plays, with the controls of EA's Skate. The
pause menu has no choice of scheme or device.

A **Customize** row of the pause menu (`SkateCustomization`) opens the player's look, shown over a scene with a skater that has a
`PlayerController`:

| Option | Values | What it changes |
|---|---|---|
| `customize.head`, `customize.eyes`, `customize.torso` | Default, None, the skate item (cap, sunglasses, jacket) | the item in the skater's `EquipmentComponent` slot `HEAD`, `EYES` or `TORSO`; Default keeps the scene's |
| `customize.deck` | Classic red, Blue, Green, Black, Pink | the colour of the deck's underside graphic |
| `customize.trucks` | Silver, Black, Gold | the trucks' colour |
| `customize.wheels` | Cream, White, Red, Blue | the wheels' colour |

While the Customize screen is open, `LookPreviewSystem` films the skater from the front with its own camera and shows
a copy of the board standing next to it, underside toward the camera; Back or resuming returns to the camera that was
active, whose settings it never changes. The skater's **Look Preview** section (`SkateStateComponent.lookPreview`)
sets the shot. The cap hides the model's own cap and headphones (James's `headwear` part).

Camera and Customize are screens of the pause menu: the panel docks to the left so the skater stays in view, Left and
Right (or the arrows of a row) step a value back and forth, **Reset to defaults** resets that screen only, and **Back**
(Escape, gamepad B or Start) returns to the pause menu.

The choices are saved with the other options in `game.settings.json` and apply while the game runs, at once behind
the paused menu. A slot is set again only when its choice changes, so an item the player equips from the inventory
stays on. The board is the one the skater's `MountRiderComponent` names; with a colour other than the board's own,
a runtime-only `Board Look` child draws it in parts (`SkateboardShape.parts`) in place of its model, never saved. In
edit mode the scene keeps its own look.

## Tuning

The tuning lives in data, not in code:

- `engine:Data/skater.character.json` (`SkateControllerConfig`): the preset a new skater's components start from;
- the skater's own `SkateStateComponent` and `SkateComboComponent` values, edited in **Properties** (every field has
  a tooltip) and saved with the scene;
- `engine:Animations/skater.controller.json`: the skater's animation controller. Built-in controllers are read-only;
  the Animator window makes a project copy to edit.

## Taking the new skate clips into an older project

A project made before ANI-105 has its own copy of the skater's controller, without the grabs; one from before ANI-104 also lacks
the throw-down and the step-off; one from
before ANI-101 also lacks the shove-its, the late tricks and the
look of fakie; one from before ANI-100 plays the old ollie for every trick. One
from before ANI-99 also has the old riding stance, without the mongo push, the lean into a turn or the foot brake. To take the
new ones:

1. Make a new project with the Skate template, only to copy from.
2. Copy its `Assets/Animations/skater.controller.json` over yours. If you changed yours, keep a copy: your changes are
   lost, make them again in the Animator window.
3. Select **Skater** in the main scene. Under **Skate State › Animations** add `PUSH_MONGO` with `push_mongo`, `BRAKE`
   with `brake`, `CROUCH` with `skate_crouch`, `OLLIE` with `ollie_pop`, `KICKFLIP` with `kickflip`, `HEELFLIP` with
   `heelflip` and `TRICK` with `ollie`, and change `AIR` to `skate_air`.
4. Add the shove-its: `SHOVE_IT` with `shove_it`, `FRONTSIDE_SHOVE_IT` with `fs_shove_it`, `THREE_SIXTY_SHOVE_IT` with
   `shove_it_360` and `FRONTSIDE_THREE_SIXTY_SHOVE_IT` with `fs_shove_it_360`. For the tricks asked for in the air add the
   six again with `LATE_` and `late_` in front: `LATE_KICKFLIP` with `late_kickflip`, and so on.
5. Change `THROW_DOWN` to `throw_down` and add `STEP_OFF` with `step_off`.
6. Add the grabs: `GRAB_MELON` with `grab_melon`, `GRAB_INDY` with `grab_indy`, `GRAB_DOUBLE` with `grab_double`, `GRAB_NOSE` with `grab_nose`,
   `GRAB_TAIL` with `grab_tail`, `GRAB_ROCKET` with `grab_rocket` and `GRAB_LET_GO` with `grab_let_go`. Save the scene.

The clips are the engine's (`engine:Animations/Skate/`); nothing else to copy. `Assets/Animations/skate riding.fbx` is no
longer used: delete it once no scene names it. The formats and marks are in
[animation/skater-controller.md](animation/skater-controller.md).

## Building your own HUD

The engine has no skate HUD. Game code reads the skate events and components and draws its own:

- `TrickCompleted` (`trick.completed`): a trick or a grab landed, with its name, score and style;
- `SkateComboComponent.lastResult` and `resultCount`: the last combo and how many have ended;
- `SkateStateComponent`: the current state, speed, trick, grab (`grabbing`) and fakie stance (the **Runtime** section in Properties).

```kotlin
engine.eventSystem.subscribe(TrickCompleted::class) { e -> showScore(e.trickName, e.score) }
```

Script bindings for engine events and hooks come with the project code module (TLG-85 S8).
