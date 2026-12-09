# EDT-95: edited terrain chunks stay loaded until saved; reroll warning

On a streamed terrain, the chunks you sculpt or paint are **pinned**: streaming never unloads them, so the edits can't be lost, until the terrain asset is saved. Each stroke saves the asset when you release the mouse, which unpins its chunks. Chunks therefore stay pinned only while you drag, or when the save failed.

The terrain inspector also gains a memory note, and **Reroll** now warns first when the terrain has edits.

## A. Memory note (streamed terrain)

1. Add a **Terrain** and set **Streaming** to **On**, or use a large terrain on **Auto**.
2. With the default settings there is no note.
3. Make the terrain very large with a small **Sample Spacing**, so a detail ring of chunks no longer fits the memory budget. A line appears under the settings: "Detail radius reduced from 512 m to N m to fit the terrain memory budget (256 MB)." Hover it for the explanation.
4. Unsaved edits: a stroke whose save fails (for example, the asset folder is read-only) keeps its chunks loaded. The inspector then shows "N edited chunks (X MB) stay loaded until the terrain is saved." with a **Save Terrain** button. Fix the cause, click **Save Terrain**, and the line goes.
5. Sculpt a hill, then fly the editor camera far away (past the detail radius) and back. The hill is still there.

## B. Reroll warning

1. On a terrain you have **not** sculpted or painted, **Reroll** rerolls at once, as before.
2. Sculpt a hill, then click **Reroll**. A **Reroll Terrain** dialog explains that edited chunks keep their heights on the new ground and leave seams.
   - **Cancel** (or Esc) does nothing.
   - **Reroll, Keep Edits** (or Enter): the ground changes, and the hill's chunks stay as they were, with visible steps at their edges. **Ctrl+Z** gives back the old ground.
   - **Discard Edits and Reroll**: the ground changes and the hill is gone, with no seams. Close and reopen the scene: it is still gone, and the asset has no `regions/` files. **Ctrl+Z** brings back the old ground and the hill.
3. Switch to French: the dialog reads **Relancer le terrain**, with **Relancer en gardant les modifications** and **Abandonner les modifications et relancer**.

## Covered by tests

- `TerrainPinsTest`:
  - a stroke pins the chunks it touches, and undo/redo pin the chunks they write back;
  - chunks outside the terrain are not pinned;
  - the streaming planner never evicts a pinned chunk;
  - a successful save unpins, while a failed save or one that wrote nothing keeps the pins;
  - the note covers the reduced detail radius and the pinned chunks.
- `RerollTerrainCommandTest`:
  - discard removes the chunk records and the in-memory edits and writes the new seed into the asset; undo restores the records byte for byte and the old seed;
  - keep saves with the new seed;
  - a terrain without an asset works;
  - each choice of the dialog is one undo step through the handler.
- `TerrainInspectorRenderTest`: the note, the **Save Terrain** button and the dialog draw headless.

Note: without a project (no asset) the edits live only in memory. Discard can then not be undone for the edits, only for the seed.
