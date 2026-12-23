# SCR-69: player settings from scripts (`ctx.game.masterVolume`, `frameRate`, `fullscreen`)

What changed:

- `PlayerSettings` (engine-runtime, `engine/ui`) is the one place that reads, applies and saves the player's volume,
  frame rate, display mode and game options. `Engine.playerSettings` is shared by the pause menu and `ctx.game`, so both
  use the same values in `game.settings.json`.
- `ctx.game.masterVolume` set by a script is now saved, and is kept in headless runs.
- New in Kotlin, Lua and TypeScript: `ctx.game.frameRate`, `ctx.game.frameRates` (read-only) and `ctx.game.fullscreen`.

## Covered by headless tests (run by the agent)

- `PlayerSettingsTest`: a script's choices are applied, saved, read by the next start and shown by the pause menu, and
  the pause menu's are read by the script; bad values and repeated values write nothing.
- `EngineScriptGameTest`: the engine gives the pause menu and `ctx.game` the same instance; a second engine on the same
  file reads the values.
- `ScriptGameTest` (Lua), `ScriptSavesTest` (TypeScript), `SceneRunOpTest` (a Lua script in a headless `scene.run`).

## Manual check in an exported game

1. Open any project whose scene has a `PauseMenu` object and some sound. Add an empty object with a Script component
   pointing to a new file `Assets/Scripts/Settings.lua`:
   ```lua
   function onCreate(ctx)
     local g = ctx.game
     ctx.log.info("start " .. g.masterVolume .. " " .. g.frameRate .. " " .. tostring(g.fullscreen))
   end
   function onUpdate(ctx, dt)
     local g = ctx.game
     if ctx.input.isKeyPressed(49) then g.masterVolume = 0.25 end
     if ctx.input.isKeyPressed(50) then g.frameRate = "30" end
     if ctx.input.isKeyPressed(51) then g.fullscreen = not g.fullscreen end
   end
   ```
2. Export the game and start it. Press `1`: the sound gets quieter. Press `2`: the game runs at 30 frames per second.
   Press `3`: it switches between fullscreen and a window.
3. Press Escape. Expected: the pause menu's Volume slider is at a quarter, Frame rate shows 30, and Display shows the
   mode you are in.
4. Close the game and start it again. Expected: same volume, 30 frames per second, same display mode, and the pause menu
   shows the same values.
5. In the pause menu, change the Frame rate row, resume, close and start again. Expected: the new value is kept.
