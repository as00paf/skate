# ANI-57: enemy combat clips in the humanoid controller (GPL-74 slice)

The engine now ships seven combat clips from Quaternius' **Universal Animation Library** (free edition, CC0 1.0),
retargeted onto James and saved as editable clips in `engine:Animations/Combat/`:

| Clip | What it is |
|---|---|
| `combat_aim_neutral`, `combat_aim_up`, `combat_aim_down` | pistol held out, level, up, down (static poses) |
| `combat_fire` | one pistol shot's kick |
| `combat_melee` | a punch (cross) |
| `combat_hit` | a flinch from a hit to the chest |
| `combat_death` | a fall to the ground |

The generic `humanoid.controller.json` uses them (the skater's controller is unchanged):

- **Layer "upper body"** (override, spine and up): `aim` (bool) holds the aim, blended between up, level and down
  by `aimPitch` (degrees, + down; -69 is full up, 79 full down). The `melee` trigger swings the punch once, then the
  layer goes back to aiming (or off if `aim` is off). The legs keep playing the base state (walk, run, idle).
- **Layer "recoil"** (additive, spine and up): the `fire` trigger adds the shot's kick on top of the aim, so a pitched
  aim keeps its pitch while firing.
- **Layer "hit"** (additive, whole body): the `hit` trigger adds a flinch over whatever plays.
- **Base state `death`** (the `death` bool, or gameplay requesting the `death` state): plays the fall once, feet IK
  off, and turns the three layers off. Gameplay uses it only when the enemy's ragdoll is off (GPL-74).

Gameplay sets these through `CharacterAnimationComponent.setBool` / `trigger` / `setFloat`. The enemy AI that does
it is GPL-74's job. Until then, you can drive them by hand from the **Animator** window, as in the steps below.

## What the agent checked headlessly

`CombatClipsTest` and `CombatControllerTest` load the real files (`assets/Models/james.glb`, the shipped clips and
`humanoid.controller.json`) and check:

- the shipped clips match a fresh retarget of `QuaterniusCombat.glb`, and the controller has no issues;
- with no combat input the layers stay off and the walk plays alone;
- aim overrides the spine, arms and head with the aim pose while the legs and hips keep the walk;
- `aimPitch` blends the up, level and down poses (half way up is half the arm's rotation);
- fire adds the recoil over a pitched aim, then fades out without stopping the aim;
- hit adds the flinch over the walk, then fades back to the plain walk;
- melee swings once, then goes back to aiming;
- death plays the clip, turns the layers off, and a shot while dead does nothing.

The steps below need the editor and were **not run by the agent**.

## Setup

The humanoid controller is not in the Animator inspector's controller list yet (see ANI-53's known limits), so use a
project copy:

1. Create a **new project** from the Skate game template and open **MainScene**.
2. Copy `assets/Animations/humanoid.controller.json` from the engine folder into the project's `Assets/Animations/`.
3. Select the skater. In the **Animator** inspector, pick `humanoid` in the controller list.
4. Press **Play** and stay on foot (do not get on the board).
5. Open the **Animator** window and click **Use Selected** with the skater selected.
   - Check: the window shows **Live**, and the **Parameters** list has `aim`, `aimPitch`, `fire`, `melee`, `hit`
     and `death` with live values (checkbox, number, **Fire** buttons).

## A. Aim

1. Tick `aim`.
   - Check: in about 0.2 s the arms come up into a pistol aim, level. The upper body leans into it.
2. Walk around (**W**, turn).
   - Check: the legs walk normally under the aiming upper body; the arms stay up.
3. Drag `aimPitch` to about **-69**, then to about **79**, then back to **0**.
   - Check: the arms point up, then down, then level, smoothly in between. No twisted wrists or elbows.
4. Untick `aim`.
   - Check: the arms fade back into the walk or idle in about a quarter of a second.

## B. Fire and melee

1. Tick `aim`, set `aimPitch` to about 40 (aiming down), then click **Fire** on `fire` a few times.
   - Check: each click kicks the arms and shoulders back once, and they settle back to the same downward aim.
2. Click **Fire** on `melee`.
   - Check: one punch, then the arms go back to the aim. With `aim` unticked, they go back to
     the walk or idle.

## C. Hit

1. Walk forward and click **Fire** on `hit`.
   - Check: the whole body flinches back once (chest and head), the legs keep walking, then it is a plain walk again
     within half a second.

## D. Death

1. Tick `aim`, then tick `death`.
   - Check: the character falls to the ground once and stays down. The arms drop the aim (the layers turn off).
   - Check: clicking **Fire** on `fire` or `hit` now does nothing.
2. Stop Play. (There is no way back from `death` by design: a dead enemy is removed by gameplay.)

## E. The clips in the Animation editor

1. Open the **Animation** editor, click **Open...** and pick `combat_melee.skanim` in the engine folder's
   `assets/Animations/Combat/`. Do not **Save** it: it is the engine's copy.
   - Check: the punch plays on the preview character with no twisted limbs.
2. Open `combat_death.skanim`.
   - Check: the character falls and ends lying on the ground.

Known limits:

- There is one punch and one pistol shot; the free library has no rifle or left-handed variant.
- The aim is a pistol pose. Holding a weapon in the hand is GPL-74's job.
