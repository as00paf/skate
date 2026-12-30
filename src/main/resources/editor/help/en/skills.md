# Skills

The Skills window edits the game's skill trees, saved in `Assets/Data/game.skills` (one file per game). Open it from **View > Windows > Project > Skills**.

## Build a tree

**Add Tree** adds a tree; each tree is a tab. **Add Skill** puts a skill in the first empty cell, and a double-click on an empty cell puts one there. **Drag** a skill to move it; dropped on another skill, the two change places. Click a skill to edit it in the **Skill** tab:

- **ID:** the name that scripts use. When you change it, the skills that need or exclude it follow, and so do the **Skills** components in scenes and prefabs. Scripts do not: the Console names those that still use the old id. Stop the game first.
- **To unlock it:** its ranks, its cost in skill points, and the level, quests and skills it needs first. An arrow goes from a required skill to the one that needs it. A red line joins two skills that exclude each other.
- **Permanent bonuses:** changes to the stats of the character, once for each rank. The object needs a **Stats** component with that stat. The engine itself reads the stats `moveSpeed` and `jumpHeight`; declare them with a base of 1.
- **When used:** turn on **Active skill** for one the player triggers. Each use can cost a stat and give bonuses for a time. The effect itself, such as a dash, is a script that listens to `skill.activated`.

The **Tree** tab renames or removes the tree. The **Levels** tab sets the XP curve, the points and whether players can take skills back. Each edit is **one step you can undo** with Ctrl+Z. An edit the game could not use (a repeated id, circular requirements) is refused and the reason is shown at the top of the window.

## Try the tree

The **Progress** tab gives XP, points or a free rank to a profile, unlocks and refunds the selected skill, and resets the profile. The colors of the grid follow that profile. These actions can be undone too.

## Give skills to a character

Add a **Skills** component to the object. Its slots choose the active skill each input uses, and **Starting Skills** lists the ones it has from the start.

## Write the texts

The **Text** field under a key holds what the player reads, in the game's current language. While a key has no text, a yellow line says that the player sees `!!key!!`: write the text there. It is saved at once in `Assets/strings.properties`, or in `strings_fr.properties` when the game is in French and that file exists. You can undo it with Ctrl+Z.

## From the command line

The same actions exist as operations for the CLI and MCP: `skills.list`, `skills.define`, `skills.rename`, `skills.unlock`, `skills.refund`, `skills.reset` and `skills.grant`. `text.list` lists these texts and those that are missing, and `text.set` writes one.
