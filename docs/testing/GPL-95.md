# GPL-95: gameplay cleanup (QA-50 rows) and the traversal debug draw

What changed for a player: nothing, except one new inspector option. The rest is dead or test-only code removed (row
list in `docs/audit/GPL-95.md`).

New: **Traversal → Debug Draw** (off by default). In Play it draws what the traversal sensor reads ahead of the
character: a line from the feet to the edge (blue a step, orange a vault, green a ledge, grey when refused), a short
line along the wall normal, a cross on the edge, and in yellow the line and cross of a vault's landing. Nothing is
drawn while a move (vault, hang, climb, ...) plays.

## Steps

1. Create a project from the **Feature Showcase** template and open its scene.
2. Select `[Gameplay] Walker (engine components only)` (Animation area). In Properties, under **Traversal**, there is
   a **Debug Draw** checkbox (FR: *Affichage de débogage*) with a tooltip. Tick it.
3. Press Play. On the Walker set **Input State → Source** to **Local** (or press T), and walk (WASD) toward the vault
   box beside it:
   - before the box, an **orange** line runs from the feet to the box's top edge, with a cross there, and a **yellow**
     line and cross where the vault would land;
   - walk at the ledge wall: the line turns **green**; at a knee-high step it is **blue**;
   - approach a box at a sharp angle: the line is **grey** (refused);
   - while the vault or a hang plays, the lines disappear; they come back once the move ends.
4. Untick **Debug Draw** in Play: the lines stop at once.
5. Regression: vault, ledge grab, climb and step up behave as before. On the Skate template's MainScene, riding,
   tricks and the hat/glasses/jacket on the skater are unchanged.

## Covered headlessly

- `TraversalDebugDrawSystemTest`: with Debug Draw on, `TraversalSystem` draws a real vault reading (vault and landing
  colours) through the engine's debug lines; off, during a move, or with engine debug drawing off, it draws nothing.
- `TraversalSensorTest` (debug draw colours), `TraversalLedgeTest`, `TraversalClimbTest` (wall goals after the shared
  `TraversalGoal.onWall`).
- `FlickRecognizerTest` now feeds the recognizer through `InputHistory`, as the game does.
- `SkaterAccessoriesTest`, `SkaterJacketTest`, `FeatureShowcaseItemsTest`: the skate items load through `ItemSets`
  (the engine path) instead of the removed `SkateItems.load`.

Not run by the agent: steps 2 to 5 need the running editor (the lines are drawn by the GL debug renderer).
