# GUI-27 test steps: Save and Load in the pause menu

The pause menu (Esc, gamepad B, in Play) has a new row under Restart: **Save** and **Load** side by side.
Save writes the quick save (`quicksave.sksave`) of the playing scene through `GameSaves` (AST-60); Load reads it back
into the scene and resumes the game. The save folder is the project's player save folder, the same one in editor Play
and in the exported game: `%APPDATA%\<project name>\Saves` on Windows.

What a save holds today: each terrain's scatter state and clock (AST-60), plus whatever a game registers as a
`SaveParticipant`. The skater's position is **not** saved yet, so loading does not move the skater.

The button tells what happened, until the menu is reopened:

| Click | Result |
|---|---|
| Save | the button reads "Saved" (French "Sauvé"); the menu stays open |
| Load with a save | the save is loaded, the menu closes and the game resumes |
| Load with no save yet | the button reads "No save" ("Vide"); the menu stays open |
| Load of a save from another engine version | "Wrong version" ("Incompatible") |
| Save or Load that fails on disk | "Failed" ("Échec") |

1. `.\gradlew.bat run`, create a new Feature Showcase project (File > New Project > Feature Showcase) and press Play.
2. Press **Esc**: the menu shows Resume, Restart, then **Save | Load** on one row, then Language, the option rows, Quit
   and Volume. Every row, from the title to the Volume slider, is on screen (rows are slightly closer together than
   before, to make room).
3. If you never saved for this project, click **Load**: it reads "No save" and the menu stays open.
4. Click **Save**: it reads "Saved". Check that `%APPDATA%\Feature Showcase\Saves\quicksave.sksave` exists (the folder
   name is the project name).
5. Press Esc twice (close, reopen): the buttons read "Save" and "Load" again. Click **Load**: the menu closes and the
   game runs again.
6. If the showcase island terrain has breakable props (TLG-20): break one, Esc, **Save**, break another, Esc, **Load**:
   the first stays broken and the second is back.
7. Gamepad: press **B** to open the menu. The focus starts on Resume. Press down twice: the focus is on **Save** (down
   from Restart no longer skips the row). Press **A**: "Saved". Press right: **Load**. Press **A**: loaded, game resumes.
   Down from Save or Load goes to Language, up goes to Restart.
8. Switch the game language to French (Language row) and reopen the menu: "Sauver" and "Charger".
9. File > Close Project, open the project again and Play: Load still finds the save from step 4.
10. Export the game (File > Export) and run it: Esc shows the same Save | Load row, and Load finds the save made in
    editor Play (same folder), as long as the engine version is the same.
