# Achievements

The Achievements window edits the game's achievements, saved in `Assets/Data/game.achievements` (one file per game). Open it from **View > Windows > Project > Achievements**.

## Edit achievements

**Add Achievement** adds one. Open it to set:

- **Id**: the name scripts use. Change it in the scripts too when you rename it.
- **Title key** and **Description key**: keys of the game's strings. The text shows below the field when it exists.
- **Goal**: the progress that unlocks it; 1 for an achievement that unlocks at once.
- **Counter**: the name of a counter whose total is the progress, if any.
- **Points**, **Icon** and **Hidden**: what it is worth, the image of its unlock message, and whether lists hide its text until it is unlocked.
- **Steam achievement**: the Steam name that unlocks with it. Add the names in **Project Settings > Steam**, as they are in Steamworks.

**Up**, **Down** and **Remove** reorder and delete achievements. Each edit is **one step you can undo** with Ctrl+Z.

## Unlock from a script

`ctx.achievements.unlock("id")` unlocks an achievement at once. `ctx.achievements.report("id")` adds 1 to its progress. `ctx.achievements.goal("id")` reads its goal.

## Try an achievement

**Unlock** unlocks it as game code would, and **Reset** clears its progress. **Reset All** resets every achievement. These are undoable too. The window and **Play** share this progress, so reset an achievement to unlock it again in the next Play. It lasts until you close the editor and is not saved with the project. When Steam is running, the linked Steam achievement changes on your account as well.

## From the command line

The same actions exist as operations for the CLI and MCP: `achievements.list`, `achievements.define`, `achievements.unlock` and `achievements.reset`.
