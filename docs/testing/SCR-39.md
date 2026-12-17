# SCR-39: ctx.scene.load works in the exported game for every scene (BUG-039)

What changed (found by QA-53, G7):

- An exported game opens only its start scene, but the pack holds every scene. `ctx.scene.load("Level")` looked the
  name up among the open scenes only, so it returned false for any scene but the start scene. The export was not the
  cause: it already packs every scene.
- The exported game (desktop and Android, through `ProjectRuntime`) now gives the scripts the pack's scenes. A scene
  that is not open is read from the pack and replaces the current one once the frame is done, so a level loaded again
  starts fresh. An open scene is switched to as before. Editor Play is unchanged.
- Lua scripts had no `ctx.scene.load`; they now have it (Kotlin and TypeScript already did).
- `docs/scripting-api.md` documents `ctx.scene.load(name)`.

## Covered by headless tests (run by the agent)

- `ScriptSceneLoadTest` (engine-runtime): a Lua script in the open Menu loads `Level`, which only the scene source (the pack) has. It
  returns true, Level becomes the current scene and the Menu is closed. An unknown name returns false and keeps the
  Menu. An open scene is switched to without reading the pack. Without a source (editor) only open scenes load. A pack
  that cannot read the scene logs "Could not load scene 'Level'" and keeps the Menu. `PackedScenes` names scenes by
  file name (`Assets\Scenes\Level 1.scene` is `Level 1`).

## Run on a packed game (run by the agent)

A temporary probe exported a new `empty` project (PACK_ONLY) with two scenes: `MainScene` (blue sky, a Lua script
that calls `ctx.scene.load("Level")` after 2 s) and `Level` (red sky). `build.sh run game --bin …/game.bin` with
shots at 2, 3, 4, 5 and 9 s: 2 s shows the blue start scene, 3 s onwards the red Level.

## Manual check (not run by the agent)

1. In the editor, create a project with two scenes: `Menu` (the default scene) and `Level`. Give `Level` something
   you can recognise (another sky color in its Environment, or an object).
2. In `Menu`, add an empty object with a Script component pointing to `Assets/Scripts/Menu.kts`:
   ```kotlin
   var t = 0f
   onUpdate { ctx, dt ->
       t += dt
       if (t > 2f && t - dt <= 2f) ctx.log.info("load Level: ${ctx.scene.load("Level")}")
   }
   ```
3. File > Export Project, then start the exported game.
4. Expected: the Menu shows for about 2 s, then the game switches to `Level`. Before the fix it stayed on the Menu.
5. Optional: point a second script in `Level` back at `Menu` with `ctx.scene.load("Menu")`. Expected: the game goes
   back to the Menu, which starts fresh.

Known limit (reported to TLG): after a script switched scenes in the exported game, the pause menu's Restart and
`ctx.scene.restart()` still restore the start scene's launch snapshot (`GameMain.installGameUi`).
