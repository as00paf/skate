# SCR-88: scripts set a particle emitter's colour, size and speed

1. Open the Feature Showcase scene and add `Assets/Scripts/Blue.lua`:

   ```lua
   function onUpdate(ctx, dt)
     local p = ctx.entity.getComponent("ParticleEmitter")
     local big = math.floor(ctx.time.elapsed / 3) % 2 == 1
     p.startColor = big and { x = 0.1, y = 0.4, z = 1 } or { x = 1, y = 0.6, z = 0.1 }
     p.endColor = big and { x = 0, y = 0, z = 1, w = 0 } or { x = 1, y = 0.1, z = 0, w = 0 }
     p.startSize = big and 1 or 0.3
     p.speedMin = big and 4 or 1
     p.speedMax = big and 5 or 2
   end
   ```

2. Put a Script component with it on the object `[Particles] Fire` and press Play: every 3 seconds the fire changes
   between small, slow and orange, and big, fast and blue. The colour and size change at once, also on the particles in
   the air; the speed changes on the new ones, so the flame grows taller over about a second.
3. Stop: the fire's Properties have their old values.

Checked by the agent: every setting in Kotlin, Lua and TypeScript, with values out of range and not finite
(`ScriptParticleEmitterHostsTest`). Not run by the agent: the steps in the editor window.
