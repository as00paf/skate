# Quests

The Quests window edits the game's quests, saved in `Assets/Data/game.quests` (one file per game). Open it from **View > Windows > Project > Quests**.

## Edit quests

**Add Quest** adds a quest. Open a quest to set its title and description keys (strings keys, translated by your game), the quests it **Requires** (comma separated ids), and whether it is **Ordered**, **Auto start** or **Hidden**. **Add Objective** adds an objective with a goal, an optional counter name that feeds its progress, and **Optional** or **Hidden** flags. **Up**, **Down** and **Remove** reorder and delete quests. Each edit is **one step you can undo** with Ctrl+Z. An invalid set (blank or repeated ids, a goal below 1, unknown or circular requirements) is refused and the reason is logged.

## Try a quest

While you edit, **Start**, **Complete Objective**, **Fail** and **Reset** change the quest's state as game code would, so you can check the flow. **Reset All** clears every quest. These are undoable too.

## From the command line

The same actions exist as operations for the CLI and MCP: `quests.list`, `quests.define`, `quests.start`, `quests.complete`, `quests.fail` and `quests.reset`.
