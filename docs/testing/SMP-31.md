# SMP-31: Feature Showcase demo objects under their area

UX audit `docs/audit/ux/hierarchy.md` U8: the showcase hierarchy was one flat list of about 260 rows, so Collapse All
changed nothing. Each `[Area] Area` is now a group (an empty at the origin) holding its pad `[Area] Pad` and the area's
objects. Objects the engine only drives at the scene root stay there (`FeatureShowcase.ROOT_ONLY_COMPONENTS`): animated
characters, players and the Walker, vehicles, ragdolls, skaters and their boards, the co-op cubes, audio emitters,
reverb zones and water. With them and the `[UI]` objects, Collapse All folds the scene to **82 rows** (not the ~30
the audit hoped for: the rest needs the engine to drive nested objects, reported to the lead).

The agent ran steps 1 to 4 (run-lane editor screenshot, headless scenarios on a new project). No hardware needed.

1. Create a new project from the **Feature Showcase** template (or `skate sample --dir <folder>`) and open it.
   In **Scene Hierarchy**, right-click any row > **Collapse All**. Expected: `Sun`, `Camera`, `Floor`, then the 24
   area groups `[Lights] Area` ... `[Online] Area`, each with an expand arrow, then the root-only objects
   (`[Physics] Ragdoll`, `[Vehicle] Car`, `[Audio] Emitter3D`, the `[Animation] ...` characters, ...) and the `[UI] ...`
   rows: about 82 rows instead of about 260.
2. Expand `[Physics] Area`. Expected: `[Physics] Pad` first, then `[Physics] Box_0` ... and the other Physics demos.
   Select `[Physics] Area`: its Transform is at 0, 0, 0 with scale 1 (moving it moves every object of the area).
   Select `[Physics] Pad`: the coloured ground pad highlights in the viewport, as `[Physics] Area` did before.
3. Press **Play**. Expected: every area behaves as before: the Physics boxes fall and settle, the Joints slider drops,
   the Nature crates float, the car drives with I/J/K/L, the Walker walks, the legend buttons fly the camera to each pad.
4. `skate test <project>`. Expected: all 30 scenarios pass (the overview shot baseline now includes the Online
   station, which SMP-20 had added without refreshing it). Scenario positions, `--track` and `entity.*` paths now
   name grouped objects as `[Area] Area/[Area] <name>`, for example `[Physics] Area/[Physics] Box_0`.
