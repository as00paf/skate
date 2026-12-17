# SCR-40: scripts set the master volume, switch the language, quit, and keep their state in saves

What changed (found by QA-53, G6: both menu runs decompiled the engine to reach these):

- `ctx.game` (Kotlin, Lua, TypeScript): `masterVolume` (0 to 1, read and write; the pause menu's slider),
  `language` and `setLanguage("fr")` (the pause menu's Language: the UI text switches at once and the choice is kept
  in `game.settings.json` for the next run), `quit()` (the pause menu's Quit, once the frame is done: the exported game
  closes, editor Play stops). Bad values return false (or are ignored) with a console warning.
- `ctx.saves.data` (Lua and TypeScript: `ctx.saves.get(key)`, `set(key, value)`, `remove(key)`): the game's own
  values, written into every save slot (`ctx.saves.save` and the pause menu's Save) and put back by `ctx.saves.load`
  and the pause menu's Load. The `saves.loaded` event follows each load, so a level script can put the player back.
  Values: null, booleans, numbers (Int, Long, Float, Double keep their type), text, `Vector3f`, lists and maps of these.
  The map is shared by every script across scenes and emptied when Play starts.
- `docs/scripting-api.md` and the AI kit's `skate-scripting/references/script-api.md` are regenerated.

## Covered by headless tests (run by the agent)

- `ScriptGameTest` (engine-runtime): a Kotlin script and a Lua script, each in the real `ScriptingSystem` with saves
  on disk: frame 1 sets the volume to 0.25 / 0.5 and the language to `fr`, stores coins and a position and saves;
  frame 2 changes the coins and loads the slot (coins back to 7 at once); frame 3 the `saves.loaded` handler sees the
  saved values and quits (twice in Kotlin: the game quits once). Bad volumes (NaN, 3, -1) and language codes.
- `ScriptSaveDataTest`: every value type round-trips through the slot bytes with its exact type; unsupported values
  are left out with a warning; a load replaces the data; an unreadable section loads as empty data.
- `EngineScriptGameTest`: `ctx.game` drives the AudioSystem's master volume and the game locale (written to
  `game.settings.json` with `localeChosen`), quit is the pause menu's quit after the frame, the data is in every slot
  of the engine's saves, and starting Play empties it.
- `ScriptSavesTest.TypeScript_SetsVolumeAndLanguage_QuitsAndRestoresSaveData`: the same through the TypeScript host.

## Manual check in the editor (not run by the agent)

1. Open any project (e.g. a new `empty` one). In the main scene, add an empty object named `Player` with a Script
   component pointing to a new file `Assets/Scripts/Menu.lua`:
   ```lua
   local t = 0
   function onCreate(ctx)
     ctx.events.on("saves.loaded", function()
       ctx.log.info("loaded coins=" .. tostring(ctx.saves.get("coins")))
     end)
   end
   function onUpdate(ctx, dt)
     t = t + dt
     if t > 1 and t - dt <= 1 then
       ctx.game.masterVolume = 0.5
       ctx.log.info("language " .. tostring(ctx.game.setLanguage("fr")) .. " volume " .. ctx.game.masterVolume)
       ctx.saves.set("coins", 7)
       ctx.log.info("save " .. tostring(ctx.saves.save("slot1")))
     elseif t > 2 and t - dt <= 2 then
       ctx.saves.set("coins", 0)
       ctx.log.info("load " .. tostring(ctx.saves.load("slot1")) .. " coins=" .. ctx.saves.get("coins"))
     elseif t > 6 and t - dt <= 6 then
       ctx.game.quit()
     end
   end
   ```
2. Press Play. Expected in the Console (Engine tab), in order: `language true volume 0.5`, `save true`,
   `load true coins=7`, `loaded coins=7`.
3. Within the first 6 seconds press Escape: the pause menu is in French and its volume slider is at half. Close it.
4. At 6 s Play stops by itself (`ctx.game.quit()`).
5. Stop and press Play again: the pause menu is still in French (the choice was kept). To go back, use the pause
   menu's Language button.
6. Exported game: File > Export Project and start the game. At 6 s the window closes.
