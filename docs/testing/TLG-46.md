# TLG-46: the Showcase "Destruction" corner, how to test (PHY-29 slice 29k)

The Feature Showcase has a new **Destruction** area: the nearest row, right of Surfaces, in front of Fog. Seen from
the overview camera, it holds:

- **Front:** three wooden crates, 0.8 m, 20 kg each. They start 4 m up and fall when Play starts.
  - `[Destruction] Crate: weak (breaks when it lands)`: pale wood.
  - `[Destruction] Crate: medium (cracks when it lands)`: mid brown.
  - `[Destruction] Crate: strong (holds)`: dark brown.
- `[Destruction] Explosive barrel`: a red barrel at the right of the crates.
- **Middle:**
  - `[Destruction] Glass pane`: translucent pale blue, at the left.
  - `[Destruction] Fence panel 1` and `[Destruction] Fence panel 2`: wood, at the right.
- **Back:** `[Destruction] Statue (runtime fracture)`, a 1.8 m stone figure on `[Destruction] Plinth`.

Every prop has a **Destructible** component. The crates, the glass, the fence panels and the statue **shatter**. Their
pieces are cut at runtime from two closed models that the template writes into the project:
`Assets/Models/ShowcaseBlock.obj` (the crates, the pane and the panels) and `Assets/Models/ShowcaseStatue.obj`. The
static props (the pane, the panels and the statue) leave their base standing. The barrel is **removed** when it breaks.

**Known gaps:**

- **The barrel does not explode.** The engine has `DestructionService.explode`, but nothing calls it when a prop breaks,
  and scripts can't call it. Reported to the lead as a PHY follow-up. Until then the barrel just breaks and disappears.
- **In the editor, the props may disappear instead of shattering** until AST fixes one bug. The editor looks up models'
  meshes through the project's asset registry, which does not resolve the absolute model paths a loaded scene holds.
  A prop whose mesh can't be read breaks like Remove, and the Console shows a warning. The automated test feeds the
  registry the project-relative path, as the fix will. If step 2 shows no pieces, that is this bug.

Only **new** showcase projects get the area. An existing project keeps its scene (rule 8).

## Setup

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template.
2. Open the `FeatureShowcase` scene. In the overlay legend (top left), the last button reads **Destruction: nearest row,
   right (crates, glass, fence, barrel, statue)**.
   - Expected: the legend ends above the minimap (bottom left), with no overlap.
3. In the Project window, open `Assets/Models`.
   - Expected: `ShowcaseBlock.obj` and `ShowcaseStatue.obj` are there.
4. Select each prop.
   - Expected: its **Destructible** shows mode **Shatter**, fracture source **Runtime** and "No fracture asset: pieces
     would be cut at runtime". The barrel shows mode **Remove**.

## Steps

1. Click the **Destruction** legend button. Press **Play** and watch the crates fall.
   - **Weak crate:** it shatters into pieces when it lands, with a wood break sound and a dust burst. The pieces bounce
     and settle, then shrink away after about 10 s.
   - **Medium crate:** it lands whole with a crack sound. Its **Integrity** drops from 100 to about 70.
   - **Strong crate:** it lands with no sound from the destruction system. Its integrity stays 400.
2. **Break now.** While playing, select the medium crate and click **Break Now** in its Destructible section. Do the
   same for the strong crate, the glass pane, each fence panel and the statue.
   - **Crates:** each one shatters into wooden pieces.
   - **Glass pane:** it shatters into pieces with a glass sound. Its base piece stays standing on the floor.
   - **Fence panels:** each one breaks into pieces with a wood sound. Its base stays standing.
   - **Statue:** it is cut into pieces with a stone sound and dust. The upper pieces fall off the plinth; the base
     stays on the plinth, named `[Destruction] Statue (runtime fracture) (remains)` in the Hierarchy.
   - The Destructible section's **Live Debris** count rises with each break, then falls as pieces expire.
3. Select the barrel and click **Break Now**.
   - Expected: it disappears with a metal break sound. It does not explode (see Known gaps).
4. Press **Stop**.
   - Expected: every prop is back, whole, and the crates are 4 m up again.

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseDestructionTest`:
  - Every prop is on the Destruction pad and has its mode, fracture source and surface.
  - The crates' strengths are ordered weak < medium < strong. The landing impulse from 4 m breaks the weak crate,
    cracks the medium one and does not touch the strong one.
  - The written models keep their GUIDs, are closed, and runtime fracture cuts each into at least 4 pieces.
- `FeatureShowcaseSmokeTest` creates a project, loads the saved scene and plays it with real Bullet, the destruction
  and debris systems:
  - `Showcase_Destruction_DroppedCratesBreakByStrength`: the weak crate shatters into runtime pieces on landing, the
    medium crate cracks and holds, the strong one takes no damage.
  - `Showcase_Destruction_EveryPropBreaks`: Break now on every other prop. The crates, pane, panels and statue shatter
    into pieces, the barrel is removed, and the statue's base remains.
- `FeatureShowcaseTest`: every pad is on the floor and the map, every overlay string is in the EN and FR tables, and
  the 20-row legend stays above the minimap at 1080p.
