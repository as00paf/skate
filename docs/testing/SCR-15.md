# SCR-15: save slots from scripts (`ctx.saves`)

Nothing to test by hand yet. Scripts get `ctx.saves` (`save`, `load`, `exists`, `slots`, `delete`) in Kotlin, Lua and
TypeScript. In the editor and in exported games every call returns false until the engine gives the scripting system
a `GameSaves` (`ScriptServices.saves`, in `Engine.kt`), which is a follow-up outside scripting. Once that is wired, a
quick check:

1. Attach `Saver.lua` to any entity in a scene with a terrain that scatters props:
   ```lua
   function onUpdate(ctx, dt)
     if ctx.input.isKeyPressed(290) then ctx.log.info("saved " .. tostring(ctx.saves.save("quick"))) end  -- F1
     if ctx.input.isKeyPressed(291) then ctx.log.info("loaded " .. tostring(ctx.saves.load("quick"))) end -- F2
   end
   ```
2. Press Play, destroy or move a prop, press F1. Expected: the console Engine tab shows `saved true`.
3. Stop Play, press Play, press F2. Expected: `loaded true`, and the prop is gone or moved again.
4. Press F2 with `"quick"` replaced by `"bad name!"`. Expected: `loaded false` and a warning naming the slot; the script
   keeps running.

Covered headlessly by `ScriptSavesTest` (Kotlin API, Lua and TypeScript round trips, failures, missing service).
