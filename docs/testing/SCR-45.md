# SCR-45: collision and contact events for scripts

What changed (CrashBang CB-2: snowball hits and gate triggers were guessed from speed loss):

- Entity scripts get four contact callbacks, in Kotlin Script, Lua and TypeScript:
  - `onCollisionEnter(ctx, hit)`: the entity's body started touching another. `hit.other` (the entity hit),
    `hit.impulse` (closing speed times reduced mass: 0 for a resting touch, larger the harder the hit, the same on
    every physics backend), `hit.point`, `hit.normal` (points away from `other`), `hit.self`.
  - `onCollisionExit(ctx, other)`: they stopped touching (not sent when either is destroyed).
  - `onTriggerEnter(ctx, other)` / `onTriggerExit(ctx, other)`: the entity entered or left the trigger `other`, or
    `other` entered or left the entity's own trigger.
- Any script can listen to every contact with `ctx.events.on(...)`, and project scripts with `hooks.on(...)`:
  `physics.collision` (a `ScriptCollision`, once for each of the two entities), `physics.collision_ended`,
  `physics.trigger_entered` and `physics.trigger_exited` (a `ScriptContact`: `self`, the trigger for trigger events,
  and `other`).
- Callbacks run before the scripts' next update. One that throws disables its script and the Console shows the file
  and line; the editor keeps running.
- Physics (reviewed by PHY): the Bullet, Jolt and Simple backends now report when a touching pair separates
  (`PhysicsContactListener.onCollisionEnded`, published as the `CollisionEnded` event).
- Feature Showcase: `[Physics] Ball` carries the Lua script `Assets/Scripts/ShowcaseContacts.lua`.
- `docs/scripting-api.md` (new section "Collisions and triggers") and the AI kit's `script-api.md` are regenerated;
  completion offers the four callbacks as snippets.

## Covered by headless tests (run by the agent)

- `ScriptPhysicsPlayTest` (engine-runtime): a played scene with the real `PhysicsSystem` and `ScriptingSystem`. A
  10 kg crate with a Lua script falls 0.7 m on a floor: the script logs `hit Floor 37` (10 × √(2 × 9.81 × 0.7) ≈ 37);
  launched upwards, it logs `left Floor`.
- `ScriptCollisionEventsTest` (engine-runtime): a real Kotlin script (`.kts`) and a Lua script on a snowball each log,
  in order, the `physics.collision` events from both sides, `hit Wall 42.5 up` (other entity, impulse, normal), `left
  Wall`, `gate Gate` and `passed Gate`; nothing arrives before the next update. A throwing `onCollisionEnter` is
  reported once with `snowball.lua` line 2 and the script stops. The `ScriptingSystem` forwards published physics
  events only during Play. Payload vectors are copies.
- `ScriptCollisionTypeScriptTest` (engine-desktop): the same scenario in TypeScript, plus `physics.trigger_entered`.
- `ProjectScriptsTest.ProjectScripts_HearCollisions_InLuaAndTypeScript` (root): project scripts' `hooks.on` hears
  `physics.collision` (Lua) and `physics.trigger_entered` (TypeScript).
- `CollisionEndedParityTest` (engine-runtime, PHY): on Bullet, Jolt and Simple, a crate launched off the floor reports the end
  once; a removed crate reports none.
- `FeatureShowcaseExportedScriptsTest` (root): the packed Feature Showcase scene carries `ShowcaseContacts.lua` on
  its scripted entities and runs it without errors.

## Manual check in the editor (not run by the agent)

1. Create a new **Feature Showcase** project (or recreate it: the ball's script is new) and open its
   `FeatureShowcase` scene.
2. Open the Console, press Play and focus the `Physics` area (middle row, far left; legend button **Physics**).
3. Expected: as `[Physics] Ball` lands, the Console shows `[.../ShowcaseContacts.lua] Ball hit <ground entity>
   (impulse N)` with N around 20 to 30; then `Ball left ...` / `Ball hit ...` lines as it bounces and rolls into the
   boxes or banks. No error lines.
4. Edit `Assets/Scripts/ShowcaseContacts.lua` during Play, e.g. change `"Ball hit "` to `"Bonk "`, and save: the
   next hits log the new text (hot reload). Then add `error("test")` as the first line of `onCollisionEnter` and save:
   the Console shows one error with `ShowcaseContacts.lua` and the line, the ball keeps rolling, the editor keeps
   running. Undo the edit.
