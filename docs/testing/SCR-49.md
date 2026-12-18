# SCR-49: scripts pause and resume the game (`ctx.game.paused`, `game.pause_requested`)

What changed (GUI-44 question 3, approved 2026-12-17):

- `ctx.game.paused` (Kotlin, Lua, TypeScript), read and write: `true` freezes the game as the pause menu does
  (`Engine.setPaused`: physics, animation, particles and script updates stop; UI, input and audio keep running),
  `false` resumes it. Outside Play a pause is ignored and it reads false. Where pausing is unavailable (tools, tests)
  setting it warns in the console.
- While paused, `ScriptingSystem` now still runs, but only to call the scripts' event handlers (`game.pause_requested`,
  `ui.clicked`, `ui.focus_changed`, …) and to apply what those handlers asked (scene switch, restart, quit).
  `onUpdate`, `onFixedUpdate`, script time and native scripts stay frozen. Without this, a script that paused the game
  could never resume it. `docs/design/pause-semantics.md` is updated.
- The event `game.pause_requested` (`{source}`: `key`, `back`, `background`) already came from GUI-44. Entity scripts
  get it with `ctx.events.on`, project scripts with `hooks.on`.
- `docs/scripting-api.md` and the AI kit's `skate-scripting/references/script-api.md` are regenerated.

## Covered by headless tests (run by the agent)

- `ScriptGamePauseTest` (engine-desktop): one script per language (Kotlin, Lua, TypeScript) in the real
  `ScriptingSystem`, whose pause is the scene's `isPaused` as `SystemManager` sets it. Frame 1 updates. Escape
  (`PauseRequested(KEY)`) pauses, and that frame still updates. Two paused frames: no `onUpdate`. Android back
  (`PauseRequested(BACK)`) resumes during a paused frame, through the handler. The next frame updates again. Logs:
  `update`, `key paused true`, `update`, `back paused false`, `update`. Without an engine, setting `paused` warns and
  it stays false.
- `EngineScriptGameTest.Paused_IsThePauseMenusFreeze_OnlyInPlay` (engine-runtime): `ctx.game`'s pause is
  `Engine.setPaused`. Ignored outside Play; in Play it sets `Engine.paused` and clears it.

## Manual check in the editor (not run by the agent)

1. Open any project. In the main scene, if there is a `PauseMenu` object (the stock pause menu), delete it, so the
   only pause is the script's.
2. Add a cube with a Rigid Body a few metres above the ground (or use any object that moves), and an empty object
   named `Pauser` with a Script component pointing to a new file `Assets/Scripts/Pauser.lua`:
   ```lua
   local t = 0
   function onCreate(ctx)
     ctx.events.on("game.pause_requested", function(e)
       ctx.game.paused = not ctx.game.paused
       ctx.log.info(e.source .. " paused " .. tostring(ctx.game.paused))
     end)
   end
   function onUpdate(ctx, dt)
     t = t + dt
     if math.floor(t) ~= math.floor(t - dt) then ctx.log.info("tick " .. math.floor(t)) end
   end
   ```
3. Press Play. Expected: the Console (Engine tab) prints `tick 1`, `tick 2`, … once per second, and the cube falls.
4. Press Escape. Expected: `key paused true`; the ticks stop and the cube freezes in the air.
5. Wait a few seconds, then press Escape again. Expected: `key paused false`; the ticks continue from where they
   stopped (no jump) and the cube keeps falling.
6. Pause with Escape, then press Stop. Press Play again: the game is not paused (`tick 1` prints).
7. Same in TypeScript (`Pauser.ts`):
   ```ts
   export function onCreate(ctx: any) {
     ctx.events.on("game.pause_requested", (e: any) => {
       ctx.game.paused = !ctx.game.paused;
       ctx.log.info(e.source + " paused " + ctx.game.paused);
     });
   }
   ```
   and in Kotlin (`Pauser.kts`):
   ```kotlin
   onCreate { ctx -> ctx.events.on("game.pause_requested") { ctx.game.paused = !ctx.game.paused } }
   ```
   Expected for each: Escape pauses and resumes as in steps 4 and 5.

Not run by the agent: Android back and going to the background (source `back` / `background`) need a phone. Gamepad
Start needs a gamepad.
