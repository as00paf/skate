# SCR-44: script facades for ragdolls, particles, the follow camera and mounts

What changed (CrashBang CB-1 G4: crash ragdolls, snow bursts and camera shake had no script control):

- Four new component facades, the same in Kotlin Script, Lua and TypeScript (`getComponent<T>()` or
  `getComponent("Name")`):
  - `ScriptRagdoll` (`"Ragdoll"`): `goLimp()`, `power()`, `recover()`, `state`, `limp`, `bonesBuilt`.
  - `ScriptParticleEmitter` (`"ParticleEmitter"`): `burst(count)` (spawns at once without starting emission),
    `play()`, `stop()`, `clear()`, `isPlaying`, `particleCount`, `emissionRate`.
  - `ScriptFollowCamera` (`"FollowCamera"`): `target` (an entity, by name), `distance`, `shake(amount)`, `trauma`.
  - `ScriptMountRider` (`"MountRider"`): `mount()`, `dismount()` (applied at the next gameplay update, whatever the
    distance), `mounted`, `carried`, `mountObject`, `distance`.
- Owner-side hooks, for review:
  - REN: `ParticleRuntime.pendingBurst`. `ParticleSimulator.step` spawns it even when the emitter is not playing.
    Leaving Play clears it.
  - GPL: `MountRiderComponent.requested`. The skate controller reads it as a press of the mount button that ignores
    range, so it still goes through `SkateCharacter.mounted`. For riders without a skate controller, `MountSystem`
    applies it.
  - PHY: no change. The facade switches `RagdollComponent.state`.
- `docs/scripting-api.md` has a new section, "Ragdolls, particles, follow camera and mounts". It and the AI kit's
  `script-api.md` are regenerated.

## Covered by headless tests (run by the agent)

- `ScriptGameplayFacadesTest` (engine-runtime) runs the scenario in `GameplayFacadeScenario` (testFixtures) for a
  real Kotlin Script (`.kts`) and a Lua script. The scene has a Hero (ragdoll, mount rider, body), a Sled, a Puff
  emitter (Play On Start off, rate 0) and a Camera (follow camera on the Hero). The real `MountSystem` and particle
  simulator run between frames.
  - Frame 1: the ragdoll goes `RAGDOLL` (a second `goLimp()` returns false). `burst(12)` spawns 12 particles on the
    next particle step without starting emission, and `burst(0)` returns false. The camera follows `Sled` with trauma
    0.5. `mount()` snaps the Hero onto the Sled (x = 3).
  - Frame 2: `recover()` goes back to `ANIMATED` and `dismount()` gets the Hero off.
  - Edge cases: burst capped by max particles, invalid rate, distance and shake amounts are ignored or refused,
    trauma is capped at 1, no mount object or nothing to do returns false, BLENDING reads as ANIMATED. `MountSystem`
    leaves a skater's request to the skate controller, a standalone skater mounts and dismounts from the request out
    of range, and `reset()` clears it.
- `ScriptGameplayFacadesTypeScriptTest` (engine-desktop) runs the same scenario in TypeScript.
- `ScriptingApiDocTest` and `AiKitSyncTest` (root): the regenerated references are up to date.

## Manual check in the editor (not run by the agent)

1. Create a new **Skate** project and open its default scene. It has `Skater` (riding `Skateboard`) and `Camera`
   (Follow Camera on `Skater`).
2. Select `Skater`, **Add Component > Ragdoll** (leave its settings at their defaults).
3. Create an empty object named `Puff` near the skater and add a **Particle Emitter**. Untick **Play On Start**, set
   **Emission Rate** to 0, **Lifetime** to 1 to 2 and **Speed** to 2 to 4, so it only shows bursts.
4. Add a Lua script `Assets/Scripts/Crash.lua` to `Skater` with:

   ```lua
   function onUpdate(ctx, dt)
     local me = ctx.entity
     local cam = ctx.scene.find("Camera").getComponent("FollowCamera")
     if ctx.input.isKeyPressed(75) then -- K: crash
       ctx.log.info("dismount " .. tostring(me.getComponent("MountRider").dismount()))
       ctx.log.info("limp " .. tostring(me.getComponent("Ragdoll").goLimp()))
       ctx.log.info("burst " .. tostring(ctx.scene.find("Puff").getComponent("ParticleEmitter").burst(40)))
       ctx.log.info("shake " .. tostring(cam.shake(0.6)))
     end
     if ctx.input.isKeyPressed(76) then -- L: get up and ride again
       ctx.log.info("recover " .. tostring(me.getComponent("Ragdoll").recover()))
       ctx.log.info("mount " .. tostring(me.getComponent("MountRider").mount()))
     end
     if ctx.input.isKeyPressed(67) then -- C: camera on the board, then back on the skater
       local onBoard = cam.target ~= nil and cam.target.name == "Skateboard"
       cam.target = ctx.scene.find(onBoard and "Skater" or "Skateboard")
       ctx.log.info("camera on " .. cam.target.name)
     end
   end
   ```

5. Open the Console and press Play. Expected results:
   - **K:** the skater steps off the board and collapses limp, the puff bursts once (40 particles, no stream after),
     and the camera shakes and settles in about half a second. The Console shows
     `dismount true`, `limp true`, `burst true`, `shake true`.
   - **K again:** `dismount false` and `limp false`. Another burst and shake still happen.
   - **L:** the skater stands back up where its body is, and it is snapped back onto the board even if the board
     rolled away. The Console shows `recover true`, `mount true`.
   - **C:** the camera eases over to the board, and pressing **C** again brings it back to the skater.
   - No error lines appear, and the editor keeps running.
6. Change `burst(40)` to `burst(200)` during Play and save. The next **K** burst is larger (hot reload), capped by
   the emitter's **Max Particles**.
