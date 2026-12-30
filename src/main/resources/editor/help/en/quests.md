# Quests

The Quests window edits the game's quests, saved in `Assets/Data/game.quests` (one file per game). Open it from **View > Windows > Project > Quests**.

## Edit quests

**Add Quest** adds a quest. Open a quest to set its **Id** (what scripts call it), its title and description keys (strings keys, translated by your game), the quests it **Requires** (comma separated ids), and whether it is **Ordered**, **Auto start** or **Hidden**. **Add Objective** adds an objective with its own id, a goal, an optional counter name that feeds its progress, and **Optional** or **Hidden** flags. **Up**, **Down** and **Remove** reorder and delete quests. Each edit is **one step you can undo** with Ctrl+Z. A value that cannot be used is not saved: a yellow line under the field says why, until your next valid edit. Refused values are a blank or repeated id, a goal or a reward below 1, and unknown or circular requirements.

Quests and skills that require a quest follow a change of its **Id**. Scripts do not: the console names those that still use the old id. The same is true of objective ids. Stop the game before you change an id.

## Rewards

**Add Reward** adds what the quest gives when it is completed. The engine pays **Skill points** and **XP** by itself, to the player's skills or to the **Skill profile** you name. **Other** is for the code in your `Code` folder: give it a kind, an id and an amount, and read them from the `QuestCompleted` event.

## Try a quest

While you edit, **Start**, **Complete Objective**, **Fail** and **Reset** change the quest's state as game code would, so you can check the flow. **Reset All** clears every quest. These are undoable too.

## From the command line

The same actions exist as operations for the CLI and MCP: `quests.list`, `quests.define`, `quests.rename`, `quests.start`, `quests.complete`, `quests.fail` and `quests.reset`.
