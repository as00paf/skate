# SCR-36: project scripts (`Code/*.lua`, `.ts`, `.kts`) load with the project's module

Needs the editor's `Code/` wiring (EDT-197) in the same build. Until the `Code/` watcher also watches `.lua`, `.ts`
and `.kts` files (asked as NEEDS EDT), a script edit is picked up on the next `.kt` save: step 5 saves one.

1. Open a project whose `Code/` folder has a module, for example a `Code/Game.kt` made with **New Code file ›
   Module**. The console shows `Code/ loaded: <entry>`.
2. Create `Code/rules.lua` (outside the editor, or with the Script editor):

   ```lua
   function register(hooks)
     hooks.system("demo.boom", {}, function(ctx, dt) error("first version") end)
   end
   ```

   Save any `.kt` file of `Code/` (add an empty line) so the watcher reloads `Code/`.
3. Press **Play**. Expected: the console shows an error naming `rules.lua` with line `2` and `first version`; the
   module's own systems keep running, and the editor does not crash.
4. Stop Play.
5. Change the message in `rules.lua` to `"second version"` and save a `.kt` file of `Code/` again.
6. Press **Play**. Expected: the error now says `second version` (the edit replaced the script's registrations;
   the old system is gone). Stop Play: nothing of the script runs any more.
7. Delete `rules.lua`, save a `.kt` file, press **Play**: no script error.

Covered headlessly by `ProjectModuleHostScriptsTest` (a real module compiled from `Code/` plus a real Lua script:
open, Play, edit, the registrations replaced, Play stops, removal and close release everything; a failing script
names its file; a new module reloads the `.kts` scripts). The agent did not run the editor.
