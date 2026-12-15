# SCR-26: scripts drive the Animator and receive animation events, UI clicks and focus changes

Scripts can now get an entity's Animator with `getComponent("Animator")` (Kotlin: `getComponent<ScriptAnimator>()`).
They can set and read its controller parameters (`setFloat`, `setBool`, `setTrigger`, `getFloat`, `getBool`), ask for a
state (`play`), and read `state` and `hasController`. Scripts also receive three engine events through
`ctx.events.on`:

- `animation.event`: a controller clip crossed an event marker. The payload is `{ entity, name, state }`.
- `ui.clicked`: a game UI button was clicked. The payload is `{ entity }`.
- `ui.focus_changed`: the focused UI widget changed. The payload is `{ from, to }`.

All of this works in Kotlin Script, Lua and TypeScript.

**Not wired yet:** the game UI does not publish clicks or focus changes to the engine yet. That change belongs to
skate-gameui (requested from the lead). Until it is merged, `ui.clicked` and `ui.focus_changed` are only covered by
the automated tests below, which send them the way the UI will.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.ScriptAnimatorUiTest"`
   Expected: exit 0, `tests: 6 run, 0 failures`.
   - Kotlin, Lua and TypeScript scripts each do the same thing in a real `ScriptingSystem`. On a Hero with an
     animation controller they set `speed = 0.3`, `crouch = true` and the trigger `jump`, and the controller holds
     those values. Then they receive one animation event (`footstep` in `Run`) published on the engine's event
     system, one button click and one focus change, each with the right entity names. A "focus change" to the widget
     that already has focus is not sent.
   - Without a controller the setters return false and the getters read 0 or false. The facade sees a controller
     built after the script got it, and NaN or infinite floats are refused.
   - `play(state)` requests the state and clears the previous request.
   - Events sent while the scene is not playing are dropped.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.*" --tests "com.pafoid.skate.templates.AiKitSyncTest" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line. `ScriptingApiDocTest` and `AiKitSyncTest` confirm that `docs/scripting-api.md`
   and the AI kit's `script-api.md` list the new members.

## B. In the editor (not run by the agent: it needs the GUI)

1. Create a project from the **Feature Showcase** sample and open its scene. Find the AI guard `[AI] Patrol guard (Shooter)` in the
   Hierarchy. Its Animator uses `engine:Animations/humanoid.controller.json`.
2. In the project's `assets` folder create `AnimProbe.kts`. Key code 74 is J:

   ```kotlin
   var timer = 0f
   onCreate { ctx ->
       ctx.events.on(ScriptAnimationEvents.EVENT) { e ->
           val m = e as ScriptAnimationEvent
           ctx.log.info("marker ${m.name} on ${m.entity.name} in ${m.state}")
       }
   }
   onUpdate { ctx, dt ->
       val animator = ctx.entity.getComponent<ScriptAnimator>() ?: return@onUpdate
       timer += dt
       if (timer > 1f) { ctx.log.info("controller=${animator.hasController} state=${animator.state}"); timer = 0f }
       if (ctx.input.isKeyPressed(74)) ctx.log.info("jump ${animator.setBool("jump", true)}")
   }
   ```

   Add a Script component to the guard and pick `AnimProbe.kts`.
3. Press **Play**. Expected: about once a second, the console's Engine tab shows `controller=true state=...`. The state
   name follows what the guard does (for example `idle` when it stands, `walking` on its patrol).
4. Click the game view and press **J**. Expected: the console shows `jump true`. There are no errors in the console.
   The guard's own AI also writes its parameters, so the jump may be cut short.
5. Stop Play. Expected: the scene is as it was before Play.

`animation.event` needs a clip with event markers. The built-in controllers only have them in the swim states
(`swim_stroke`), so steps B.1 to B.5 do not show a `marker` line. The automated test covers that event.
