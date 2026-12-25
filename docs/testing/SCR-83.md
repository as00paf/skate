# SCR-83: scripts change the clouds

A script reaches the scene's Cloud Layer with `ctx.scene.clouds`, in Kotlin Script, Lua and TypeScript:
`applyPreset(preset)`, `transitionTo(preset, seconds)`, `transitionTo(coverage, density, seconds)`, and `coverage`,
`density` and `transitioning` to read. It is null when the scene's root has no Cloud Layer.

## By hand

1. Open a project whose scene shows the sky, for example a new **Feature Showcase**. In the Hierarchy select the scene
   root, click **Add Component**, open **Scene** and pick **Cloud Layer**.
2. Save this as `Assets/Scripts/Weather.kts` in the project folder:

   ```kotlin
   onCreate { ctx ->
       ctx.scene.clouds?.applyPreset("CLEAR_DAY")
       ctx.scene.clouds?.transitionTo("CLOUDY", 10f)
   }
   ```

3. Add an entity to the scene, give it a **Script** component and set its script to `Assets/Scripts/Weather.kts`.
4. Press **Play** and look at the sky. A few clouds fill it to a nearly closed cover in 10 seconds, without a jump.
5. Stop, change `"CLOUDY"` to `"SNOW"`, save and press **Play**: the clouds stay as a clear day has them, and the console
   shows a warning that names the presets.

The same script in Lua (`Weather.lua`):

```lua
function onCreate(ctx)
  ctx.scene.clouds.applyPreset("CLEAR_DAY")
  ctx.scene.clouds.transitionTo("CLOUDY", 10)
end
```

And in TypeScript (`Weather.ts`):

```typescript
export function onCreate(ctx: any) {
  ctx.scene.clouds.applyPreset("CLEAR_DAY");
  ctx.scene.clouds.transitionTo("CLOUDY", 10);
}
```

## Run by the agent

`ScriptCloudsTest`: a `.kts`, a `.lua` and a `.ts` script each ease the clouds to a coverage and density, then to the
CLOUDY preset, stepped by the engine's own systems without a window; an unknown preset and a NaN are refused with a
warning, and a scene without clouds gives null. The steps above were not run in a window.
