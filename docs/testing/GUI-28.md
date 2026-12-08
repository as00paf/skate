# GUI-28 test steps: the pause menu and scripts share one save store

The pause menu's Save and Load (GUI-27) now use the engine's `gameSaves`, the store `ProjectManager` opens with the
project (EDT-148) and scripts reach through `ctx.saves` (SCR-15, SCR-17). A quick save written by a script in slot
`quicksave` is the one the menu's Load reads, and the other way round. With no project open, Save and Load are greyed
out. Saves stay in `%APPDATA%\<project name>\Saves`.

1. `.\gradlew.bat run`, create a new Feature Showcase project (File > New Project > Feature Showcase).
2. Attach `Saver.lua` to any entity:
   ```lua
   function onUpdate(ctx, dt)
     if ctx.input.isKeyPressed(290) then ctx.log.info("saved " .. tostring(ctx.saves.save("quicksave"))) end  -- F1
     if ctx.input.isKeyPressed(291) then ctx.log.info("loaded " .. tostring(ctx.saves.load("quicksave"))) end -- F2
   end
   ```
3. Press Play, then F1: the console's Engine tab shows `saved true`.
4. Press Esc, click **Load**: the menu closes and the game resumes (the script's save was found; with none, the button
   would read "No save").
5. Delete `%APPDATA%\Feature Showcase\Saves\quicksave.sksave`, press Play, Esc, **Save** ("Saved"), close the menu and
   press F2: the console shows `loaded true`.
6. File > Close Project, then open the project again: Save and Load in the pause menu work again (the store follows
   the open project).

Covered headlessly by `PauseMenuSharedSavesTest` (script save → menu load, menu save → script load, no project open).
