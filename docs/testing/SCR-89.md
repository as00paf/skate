# SCR-89: scripts turn a particle emitter's scene light on and off

1. Create a project from the **Feature Showcase** template, open the `FeatureShowcase` scene and add
   `Assets/Scripts/Lit.lua`:

   ```lua
   function onUpdate(ctx, dt)
     local p = ctx.entity.getComponent("ParticleEmitter")
     p.lit = math.floor(ctx.time.elapsed / 3) % 2 == 1
   end
   ```

2. Put a Script component with it on the object `[Particles] Powder (own colour)`. In the scene's **Day/Night Cycle**,
   set **Time of Day** to 0.
3. Press **Play** and, in *Demo areas*, click **+ Rendering**, then **Particles**. Check: every 3 seconds the right puff
   changes between white and dark, all its particles at once. The left puff stays dark.
4. Stop: **Lit by the Scene** is off again on that object.

Checked by the agent: reading and setting `lit` in Kotlin, Lua and TypeScript (`ScriptParticleEmitterHostsTest`). Not run
by the agent: the steps in the editor window.
