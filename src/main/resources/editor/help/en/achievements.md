# Achievements

The Achievements window lists the project's achievements and whether each one is unlocked. Open it from **View > Windows > Project > Achievements**. Define the achievements in **Project Settings > Steam**.

## Unlock and reset

Click the star on a row to unlock that achievement, as game code would. Click the arrow on an unlocked row to lock it again. **Reset All** locks every achievement. Each click is **one step you can undo** with Ctrl+Z.

## Where the state lives

When Steam is running, the state is the one on your Steam account. Otherwise it is kept in memory for this editor session only, so nothing is saved with the project.

## From the command line

The same actions exist as operations for the CLI and MCP: `achievements.list`, `achievements.unlock` and `achievements.reset`.
