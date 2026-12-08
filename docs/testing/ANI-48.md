# ANI-48 test steps (CC0 parkour clips, parkour slice i8)

The engine now ships parkour animations from Quaternius' **Universal Animation Library** (free editions, CC0 1.0):
a 1 m climb-up, a jump (start, loop, land), a forward roll and an idle. They are retargeted onto James and saved as
editable clips in `engine:Animations/Parkour/`. The climb has two warp windows (`ledge`, `top`) and IK weight curves
for both hands. The roll has a `land` window. Gameplay (GPL-55, GPL-56) will use them.

The free editions have **no vault, hang, shimmy, drop or step-up** clip, so those moves keep their procedural
placeholders. The details are in `docs/design/ANI-33.md` §9.1.

This change also fixes two earlier showcase demos. The scene is generated without loading any asset, so the
**IK weight curve** walk (ANI-32) and the **motion warp** walk (ANI-47) used to be saved empty. Both clips are now
engine files too, copied into the new project's `Assets/Animations/`.

Scene: **Feature Showcase**, Animation area, right of the stairs: two rows of three behind the first characters
(ANI-50 moved them off the stairs), left to right, near row first:

- `[Animation] Parkour clip: ClimbUp_1m`
- `[Animation] Parkour clip: Jump_Start`
- `[Animation] Parkour clip: Jump_Loop`
- `[Animation] Parkour clip: Jump_Land`
- `[Animation] Parkour clip: Roll`
- `[Animation] Parkour clip: Idle_Loop`

A Feature Showcase project made before this change does not have them: create a new one.

## A. The clips play

1. Create a new Feature Showcase project, open its scene and press **Play**.
   - Check: each parkour character loops its clip on the spot (root motion is off on them):
     - the climber reaches up and pulls itself over a ledge;
     - the jumpers crouch and push off, hang in the air, and land;
     - the roller dives forward and rolls;
     - the idle stands breathing.
   - Check: no clip has twisted limbs, and no feet or hands point backwards. The fingers move.
2. Watch the climb and the roll closely.
   - Check: the body rises (climb) and travels (roll) during the clip, then snaps back when it loops. That is expected
     with root motion off: the movement is waiting for gameplay.

## B. The clips in the Animation editor

1. Open the **Animation** editor, click **Open...** and pick `ParkourClimbUp1m.skanim` in the engine folder's
   `assets/Animations/Parkour/`. Do not **Save** it: that file is the engine's copy (to try edits, copy it into the
   project's `Assets/Animations/` first and open the copy).
   - Check: the clip plays on the preview character.
   - Check: the **Warp** row has a `ledge` window (first 30 %) and a `top` window (30 % to 80 %).
   - Check: the **IK Weights** tab has `Left hand` and `Right hand` curves, at 0 at the start, 1 through the middle and
     back to 0 at the end.
2. Click the `top` window.
   - Check: the preview draws the hips' path: it rises about 1 m and goes about 1.7 m forward. **Up and down** is
     ticked on both windows, so the ghost target can be moved up and the path follows.
3. Open `ParkourRoll.skanim`.
   - Check: one `land` window over the first 70 %, and the path goes about 5 m forward.

## C. The fixed demos (ANI-32, ANI-47)

1. In the new project, open `Assets/Animations/ShowcaseIkWeights.skanim`.
   - Check: it is the walk (it plays and is about a second long), with a `Left foot` IK weight curve. Before this fix
     it was empty.
2. Press **Play** and watch `[Animation] IK weight curve (Play: left foot reaches mid-step)`.
   - Check: the left foot reaches its target mid-step only.
3. Watch `[Animation] Motion warp (Play: first step lands on the marker)`.
   - Check: in its first cycle it drifts sideways and lands on the warp target, turned like it (the ANI-47 test steps).

## D. Licence and credit

1. Open `THIRD_PARTY_NOTICES.md`.
   - Check: there is a "Universal Animation Library 1 and 2 (Quaternius)" section with the source pages, the zip names
     and SHA-256, the licence (CC0 1.0) and the credit line.
   - Check: no Mixamo file was added (`assets/Animations/Parkour/` holds only `QuaterniusParkour.glb` and the `.skanim`
     files).

## E. Exported game

1. Export the new Feature Showcase project (File > Export, default options) and run the exported game.
   - Check: the parkour characters animate there too.

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.ParkourClipsTest"`: the source file has every clip
  in order on a fully humanoid rig; the shipped clips decode with their windows and curves; the climb rises 1 m and
  moves 1.68 m; the roll goes 5 m forward; the climb's hand curves.
- `ShowcaseClipsGoldenTest`: every shipped clip equals what its generator builds (it rewrites and fails when not).
- `FeatureShowcaseSmokeTest.Showcase_Animation_ParkourClipCharactersPlayTheShippedClips`,
  `ExportedGameModelsTest` (the exported pack loads every clip).
- Regenerating the trimmed source: `python3 -I tools/scripts/quaternius_parkour.py UAL1_Standard_RM.glb
  UAL2_Standard_RM.glb assets/Animations/Parkour/QuaterniusParkour.glb`, then run `ShowcaseClipsGoldenTest` twice.
