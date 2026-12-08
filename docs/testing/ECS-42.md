# ECS-42 — The pause menu's Save and Load keep broken props: how to test

The destruction system could save broken and damaged props (PHY-55), but the engine never added it to the game's
saves, so the pause menu's Save forgot them and Load brought broken props back. The engine now adds it to the saves of
every project it opens and removes it when the project closes.

1. Open the Feature Showcase and select **[Physics] Destructible** (the brown crate in the physics area).
2. In the Inspector, set its Transform **Position Y** to `5`, and in **Destructible** set **Mode** to `Remove` and
   **Impact Threshold** to `20`.
3. Press Play. The crate falls and disappears when it hits the floor.
4. Press **Escape** to open the pause menu and click **Save**. Close the menu (Escape) and play on for a moment.
5. Stop. Set **Impact Threshold** to `1000` so the crate no longer breaks, and press Play again: the crate lands
   intact. Press **Escape** and click **Load**. **Expected:** the crate disappears at once (the save has it broken),
   with no break effects. Before this change it stayed on the floor.
6. Stop. The crate is back, unbroken, with the values you set. Undo your edits (or close the showcase without saving).

Automated check: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.core.EngineDestructionSavesTest"`.
