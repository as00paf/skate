# Achievements

The Achievements window edits the game's achievements, saved in `Assets/Data/game.achievements` (one file per game). Open it from **View > Windows > Project > Achievements**.

## Edit achievements

**Add Achievement** adds one. Open it to set:

- **Id**: the name scripts use. Change it in the scripts too when you rename it.
- **Title key** and **Description key**: keys of the game's strings. The text of each is below it.
- **Goal**: the progress that unlocks it; 1 for an achievement that unlocks at once.
- **Counter**: the name of a counter whose total is the progress, if any.
- **Points**, **Icon** and **Hidden**: what it is worth, the image of its unlock message, and whether lists hide its text until it is unlocked.
- **Steam achievement**: the Steam name that unlocks with it. Add the names in **Project Settings > Steam**, as they are in Steamworks.

**Up**, **Down** and **Remove** reorder and delete achievements. Each edit is **one step you can undo** with Ctrl+Z.

## Unlock from a script

`ctx.achievements.unlock("id")` unlocks an achievement at once. `ctx.achievements.report("id")` adds 1 to its progress. `ctx.achievements.goal("id")` reads its goal.

## Try an achievement

**Unlock** unlocks it as game code would, and **Reset** clears its progress. **Reset All** resets every achievement. These are undoable too. The window and **Play** share this progress, so reset an achievement to unlock it again in the next Play. It lasts until you close the editor and is not saved with the project. When Steam is running, the linked Steam achievement changes on your account as well.

## Write the texts

The **Text** field under a key holds what the player reads, in the game's current language. While a key has no text, a yellow line says that the player sees `!!key!!`: write the text there. It is saved at once in `Assets/strings.properties`, or in `strings_fr.properties` when the game is in French and that file exists. You can undo it with Ctrl+Z.

## From the command line

The same actions exist as operations for the CLI and MCP: `achievements.list`, `achievements.define`, `achievements.unlock` and `achievements.reset`. `text.list` lists these texts and those that are missing, and `text.set` writes one.
