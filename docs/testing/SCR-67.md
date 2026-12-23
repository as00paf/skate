# SCR-67: replays and videos from scripts (`ctx.replay`)

A script opens the Replay screen, or exports a clip of the replay to a video without it. Kotlin, Lua and TypeScript have
the same members; `docs/scripting-api.md`, *Replays and videos*, lists them with the code of each failure.

Also new: scripts no longer update while a replay shows. Before, `onUpdate` ran over the replayed scene and during each
frame of an exported video.

## Set up

1. In the editor, create a project from the **Skate** template (File › New Project). MainScene opens.
2. Create the file `Assets/Scripts/Highlight.kts`:

   ```kotlin
   fun save(ctx: ScriptContext) {
       var shown = ""
       ctx.replay.export(
           start = ctx.replay.seconds - 5f,
           onProgress = { progress, stage ->
               val now = "$stage ${(progress * 10).toInt() * 10} %"
               if (now != shown) ctx.log.info(now)
               shown = now
           },
       ) { video -> ctx.log.info("result: ${video.code} ${video.name}") }
   }

   onCreate { ctx ->
       ctx.events.on("game.pause_requested") { if (ctx.replay.cancel()) ctx.log.info("cancelling") }
   }

   onUpdate { ctx, _ ->
       if (ctx.input.isKeyPressed(56)) save(ctx)
       if (ctx.input.isKeyPressed(57)) ctx.log.info("open: ${ctx.replay.open()}")
   }
   ```

   56 and 57 are the keys `8` and `9` above the letters.
3. Select **SpawnPoint** in the hierarchy, add a **Script** component and choose that file. Save the scene.

## 1. Save a highlight

1. Press **Play** and click the Game view. Press **E**, hold **W** for about eight seconds, then press **8**.
2. The ride goes back five seconds and plays slowly while it is filmed. The Console shows `preparing`, `sound`,
   `picture` and `saving`.
3. The game goes on from where you pressed 8, without a pause menu, and the Console shows
   `result: saved <file name>`.
4. Open `Videos\<project name>` and play that file: the last five seconds at normal speed, with sound, without the HUD.

## 2. Cancel

1. Ride for some seconds, press **8**, then **Esc** about two seconds later, before the Console shows
   `saving`. The export of five seconds takes about five seconds.
2. The Console shows `cancelling` and `result: cancelled`. The pause menu is open. `Videos\<project name>` has no new
   file.
3. Do it again but press **Esc** once `saving` shows: it is too late, and the result is `saved`.

## 3. Open the Replay screen

1. Resume, ride, and press **9**. The Replay screen opens as from the pause menu. The Console shows `open: true`.
2. Press **Esc**: the game goes on at once, without the pause menu.
3. Press **Esc** for the pause menu, choose **Replay**, and press **Esc**: this time the pause menu is back.

## 4. A scene without a replay

1. Stop. Select the scene root and remove its **Replay** component. Press **Play**.
2. Press **8**: the Console shows `result: no_replay`. Press **9**: `open: false`. The game keeps running.

## Run by the agent

- `ScriptReplayTest` (Kotlin and Lua) and `ScriptReplayTypeScriptTest`: one scenario per language, each failure code,
  leaving the scene and stopping Play during an export, and closing the screen from the game, from the game's own
  pause and from the pause menu.
- A new Skate project in a real editor window with the script above, its two keys replaced by actions an input timeline
  can press: a saved highlight (149 frames at 1080p), a cancelled one that left no file, one saved because the cancel
  came too late, the Replay screen opened by the script and closed back to the game, and opened from the pause menu and
  closed back to it.

Not run by the agent: the keys 8 and 9 themselves, part 4 in a window (`ScriptReplayTest` covers it), an exported game,
and Android.
