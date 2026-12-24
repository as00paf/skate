# SCR-77: AudioSource and Material in Lua and TypeScript

## What changed

- `getComponent("AudioSource")` (`volume`, `loops`, `isPlaying`, `play()`, `stop()`, `pause()`) and
  `getComponent("Material")` (`color`, `emissive`) work in Lua and TypeScript. Before, Lua got nil and TypeScript an
  object without any of these fields. Kotlin is unchanged.
- In Lua and TypeScript a field write such as `color.w = 0.5` changes the material; a colour without `w` is opaque.
- No other registered component lacked a wrapper or a member in either language.
- No new demo object: this is an API fix, tested on the Feature Showcase's radio sphere.

## Covered by tests (run by the agent)

- `ScriptAudioMaterialHostsTest`: a script in each language reads and sets the fields of both and calls the functions.
- `ScriptComponentParityTest`: fails when a registered component has no lookup name, or when Lua or TypeScript cannot
  read a property, write a `var` or find a function that the Kotlin interface has. New components are included by
  themselves.
- The scripts below were played headless on a new Feature Showcase project. There is no sound there, so `isPlaying`
  stays false. The Lua one was also played in an exported game window, where it logged the two lines of step 3 in turn.
- Not run by the agent: these steps in an editor window, and hearing the sound.
- Known problem, not from this task: a `.ts` script does not run in an exported game (`No language for id regex
  found`), because the game jar misses a GraalJS service entry. Test TypeScript in the editor.

## Manual check

1. Create a new project from the **Feature Showcase** template and add a file `Assets/Scripts/Radio.lua`:
   ```lua
   function onUpdate(ctx, dt)
     if not ctx.input.wasActionPressed("showcase.stats.strength") then return end
     local radio, paint = ctx.entity.getComponent("AudioSource"), ctx.entity.getComponent("Material")
     local on = radio.isPlaying
     if on then radio.pause() else radio.play() end
     radio.volume = on and 0.25 or 1
     paint.color = on and { x = 1, y = 0, z = 0 } or { x = 0, y = 1, z = 0 }
     paint.emissive.y = on and 0 or 0.8
     ctx.log.info("lua was playing " .. tostring(on) .. ", volume " .. radio.volume .. ", red " .. paint.color.x .. ", glow " .. (paint.emissive.y > 0 and "on" or "off"))
   end
   ```
2. In the `FeatureShowcase` scene select `[Audio] Area` > `[Audio] Emitter3D` (the sphere that plays the music), add a
   **Script** component and set its path to `Assets/Scripts/Radio.lua`.
3. Press Play, click the game view and press **X** a few times. Each press switches the music: it pauses and the sphere
   turns red without glow, then it resumes and the sphere turns green with a glow. The music is only audible near the
   sphere (25 m). The Console shows, in turn (among lines of other stations):
   ```text
   lua was playing true, volume 0.25, red 1, glow off
   lua was playing false, volume 1, red 0, glow on
   ```
4. Stop. Add `Assets/Scripts/Radio.ts`, set the Script component's path to it and repeat step 3: the same lines, starting
   with `ts`.
   ```typescript
   export function onUpdate(ctx: any, dt: number) {
     if (!ctx.input.wasActionPressed("showcase.stats.strength")) return;
     const radio = ctx.entity.getComponent("AudioSource"), paint = ctx.entity.getComponent("Material");
     const on = radio.isPlaying;
     if (on) radio.pause(); else radio.play();
     radio.volume = on ? 0.25 : 1;
     paint.color = on ? { x: 1, y: 0, z: 0 } : { x: 0, y: 1, z: 0 };
     paint.emissive.y = on ? 0 : 0.8;
     ctx.log.info(`ts was playing ${on}, volume ${radio.volume}, red ${paint.color.x}, glow ${paint.emissive.y > 0 ? "on" : "off"}`);
   }
   ```
