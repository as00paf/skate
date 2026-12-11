# GPL-78: Play uses the saved `.nav` instead of baking

A **Navigation** component's **Baked Navigation** field (AST-74) names a baked `.nav` asset. When Play starts, a navigation
with no grid in memory now loads that asset. If the asset was baked from the current level (same static colliders,
same settings), Play uses it and does not bake. Otherwise, or when the field is blank or the asset is missing or
unreadable, Play bakes as before.

The editor's **Bake** button, which writes the `.nav` and fills **Nav Data**, is a later slice (GPL-74 §8, editor).
Until it lands, no `.nav` can be made in the editor, so only the fallback can be checked by hand.

## Steps (Feature Showcase)

1. Open **FeatureShowcase**. Create an empty object named Navigation at the **Gameplay** area's centre, add
   **Navigation** and set **Bake Size** to 30, 8, 30 (as in `docs/testing/GPL-76.md` step 1).
   - Expected: **Baked Navigation** is empty and has a tooltip.
2. Press **Play** and select the Navigation object.
   - Expected: the read-only **Walkable Cells** shows a non-zero count and **Bake Time (ms)** a duration above 0 (it
     baked, as before GPL-78).
3. Stop Play, then delete the Navigation object (or close the scene without saving).

## Headless checks

- `NavigationSavedGridTest`, on a temporary project with the `.nav` registered by GUID:
  - a `.nav` baked from the current level is used at Play: no rays cast, the same source hash, Walkable Cells set;
  - after a settings change (cell size) the `.nav` is stale and Play bakes;
  - an unknown GUID, or no asset paths (no project), bakes;
  - a fresh grid already in memory is kept on the next Play, and no bake runs.
- `NavigationSystemTest` and `NavAgentSystemTest` are unchanged and still pass (no Baked Navigation: Play bakes).
