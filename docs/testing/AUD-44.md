# AUD-44: Music goes on in the pause and across a scene load (testing)

## What changed

- While the game is paused, Music and UI sources go on; Music drops to half its volume in a quarter of a second. Other
  sounds stop and resume where they were, as before. The Audio Source has **When paused** and **Volume while paused**.
- **Keep across scenes** on an Audio Source: its sound goes on over a scene load or a Restart when a source of the new
  scene with the same option plays the same sound.
- Scripts (Kotlin, Lua, TypeScript): `position` and `fadeTo(target, seconds)` on an audio source, which also work in a
  pause for a sound that goes on.

## Automated checks (headless)

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.AudioPauseAndScenesTest" \
  --tests "com.pafoid.skate.engine.audio.StreamingPlayerTest" \
  --tests "com.pafoid.skate.engine.scripting.ScriptAudioMaterialHostsTest"
```

## By ear, in the Feature Showcase

Create a **new** Feature Showcase project (an older project keeps its old scene) and open `FeatureShowcase`.

1. Press Play and, in the legend, click **Audio** to fly to the cyan sphere. The song "Neon Arcade Nights" plays.
2. Press **Esc**. The pause menu opens; the song goes on at about half the volume, without a click.
3. Click **Resume**. The song comes back to full volume and never started over.
4. Press **Esc** again, then click **Restart**. The scene starts again; the song does not: it goes on where it was, with
   no gap while the scene loads. The camera is back at the start, so fly to **Audio** again to hear it well.
5. Press Stop. The song stops. Select `[Audio] Emitter3D`: the Audio Source shows **Keep across scenes** (on),
   **When paused** (Automatic) and **Volume while paused** (0.5), each with a tooltip.
6. Set **When paused** to **Stop and resume**, press Play, fly to **Audio**, press **Esc**: silence. **Resume**: the song
   goes on where it was.
