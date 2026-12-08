# EDT-93: copy or replace engine assets in the Asset Browser

The Asset Browser lists the engine's default assets whether they are copied into the project or not (EDT-69). You can now:
- copy an engine default into the project (**Copy into Project**);
- put a copy back to the engine's file (**Replace with Engine Version**);
- update every unedited copy at once when the engine's files changed.

Every one of these can be undone with **Ctrl+Z**.

## Setup

Create a new project from the **Empty** template with **Copy engine default assets** **off**. Most engine defaults then stay in the engine, with a blue **Engine** badge. Open the **Asset Browser**.

## A. Copy into Project

1. In the **Textures** tab, right-click **metal.png** (badge **Engine**). The menu ends with **Copy into Project**. Hover it: its tooltip explains that the copy replaces the engine's file everywhere.
2. Click it.
   - The Console reads `Copied metal.png into the project as Assets/Textures/metal.png.`
   - The tile's badge becomes **Engine copy**.
   - **Show in Folder** now opens the project's `Assets/Textures` folder.
3. Press **Ctrl+Z**. The tile is back to **Engine**, and `metal.png` and `metal.png.meta` are gone from the project folder. Press **Ctrl+Y**: the copy is back.
4. The same item exists in the **Models**, **Animations**, **Sounds**, **Materials** and other tabs on any **Engine** entry. It is not offered on the project's own files.

## B. Replace with Engine Version

1. Open the project's `Assets/Textures/metal.png` (the copy from A) in a paint program, draw on it and save.
2. In the Asset Browser, click the refresh button. The tile shows **Engine copy** and **Modified**.
3. Right-click it › **Replace with Engine Version**. Hover first: the tooltip warns that your edits are replaced and that Undo brings them back. Click it.
   - The Console reads `Replaced metal.png with the engine version.`
   - **Modified** disappears, and the file is the engine's again.
4. Press **Ctrl+Z**: your drawing is back, with **Modified**.
5. An unedited copy (just **Engine copy**) has no **Replace with Engine Version** item, since there is nothing to replace.

## C. Newer engine versions (banner and Console)

You need an engine file that changed after the project copied it. You can simulate that in the engine checkout.

1. Every project copies `Assets/Data/skater.character.json`, even with copying off. With the editor closed, open the engine checkout's `assets/Data/skater.character.json` and add an empty line at its end. Save.
2. Start the editor and open the project.
   - The Console reads `1 engine default(s) have newer versions: Update them from the Asset Browser.`
   - In the Asset Browser's **Data** tab, `skater.character.json` shows **Engine copy** and **Update available**.
   - At the top of the Asset Browser, a yellow line reads "1 engine default(s) have newer versions." with **Update** and **Dismiss**. Hover each: tooltips explain them.
3. Click **Dismiss**: the line hides, and the badges stay.
4. Click the refresh button, then reopen the project. The line is back. Click **Update**.
   - The Console reads `Replaced skater.character.json with the engine version.`
   - The badge and the line disappear.
   - **Ctrl+Z** brings back the older copy, and the line returns.
5. Edit the project's copy of `skater.character.json` (any change), so it shows **Modified** and **Update available**. The yellow line does **not** list it: an edited copy is only replaced from its own menu (step B).
6. **Undo the engine change:** in the engine checkout, run `git checkout -- assets/Data/skater.character.json`.

## Covered by tests

`EngineAssetActionHandlerTest` uses a real project and the engine's real `skater.character.json`. It checks:
- Copy into Project makes the override: `engine:` resolves to the copy. Undo removes the copy and its `.meta`; redo restores the same GUID.
- Copying twice, or without a project, is reported in the Console.
- Replace drops the edits, and Undo brings them and the `.meta` back.
- An outdated, unedited copy is announced on project open. The real listing badges it, the banner lists it, and one Update replaces it in one undo step.
- Menu and banner rules: edited copies and shaders are never in the bulk Update.
- EN/FR strings.
