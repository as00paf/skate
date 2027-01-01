# SCR-95: Music and Effects volumes from scripts, and the pitch of an audio source (testing)

## What changed

- `ctx.game.musicVolume`, `effectsVolume` and `uiVolume` (Kotlin, Lua, TypeScript): the player's volume of each mixer
  bus, 0 to 1 on top of the project's mix, kept in `game.settings.json` like `masterVolume`. The sounds the engine plays
  itself (footsteps, sliding, landings) follow `effectsVolume`.
- `pitch` on an audio source, in scripts and in the Audio Source inspector.
- Fixed: an exported game forgot the saved master volume when its first scene opened, until the next scene load.

## Automated checks (headless)

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.ScriptVolumesTest" \
  --tests "com.pafoid.skate.engine.EngineScriptGameTest" \
  --tests "com.pafoid.skate.engine.ecs.systems.AudioSurfaceSoundsTest"
```

## By ear, in the Feature Showcase

1. Open a Feature Showcase project and the scene `FeatureShowcase`. Create `Assets/Scripts/Volumes.lua`:
   ```lua
   function onCreate(ctx)
     ctx.log.info("music " .. ctx.game.musicVolume .. " effects " .. ctx.game.effectsVolume)
   end
   function onUpdate(ctx, dt)
     local g = ctx.game
     if ctx.input.isKeyPressed(55) then g.musicVolume = 0.2 end
     if ctx.input.isKeyPressed(56) then g.effectsVolume = 0 end
     if ctx.input.isKeyPressed(57) then g.musicVolume = 1; g.effectsVolume = 1 end
   end
   ```
   Add an empty object with a Script component on that file.
2. Press Play and, in the legend, click **Audio**. The song plays. Press `7`: it gets much quieter. Press `9`: it is back.
3. Press **T** to take control of `[Audio] Walker` and hold **W**: its footsteps play. Press `8` and walk on: the
   footsteps are silent, the song is not. Press `9`: they are back.
4. Press `7`, press Stop, then Play again. The console's Engine tab says `music 0.2`, and the song is quiet from the
   start. Press `9` before you stop.
5. Stop. Select `[Audio] Emitter3D`: the Audio Source has **Pitch** (1). Set it to 2, press Play, fly to **Audio**: the
   song is an octave higher and twice as fast.

## In an exported game

1. Export the project, start it, press Escape and set the pause menu's Volume to a quarter. Close the game.
2. Start it again. Expected: it is quiet from the first scene on.
