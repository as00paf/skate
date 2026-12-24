# SCR-84: TypeScript scripts switch scenes, and every language reads the scene's name

`ctx.scene.load(name)` was missing in TypeScript, `ctx.scene.name` in TypeScript and Lua.

## By hand

1. In a project with two scenes, `Menu` and `Level`, open both in the editor and select `Menu`. Give `Level` something
   you recognise, such as another sky colour.
2. Save this as `Assets/Scripts/Switch.ts` in the project folder:

   ```typescript
   let t = 0;
   export function onUpdate(ctx: any, dt: number) {
     t += dt;
     if (t > 2 && t - dt <= 2) ctx.log.info("from " + ctx.scene.name + ": " + ctx.scene.load("Level"));
   }
   ```

3. In `Menu`, add an entity with a **Script** component set to that script, then press **Play**. After 2 seconds the
   console says `from Menu: true` and the view shows `Level`.

## Run by the agent

- `ScriptSceneSwitchTest`: a `.ts` and a `.lua` script read the scene's name, get false for a scene that does not exist
  and switch to another one. Both failed before the fix.
- `ScriptComponentParityTest`: every member of `ScriptScene` and of `ctx.scene.clouds` is there in Lua and TypeScript. A
  member added later without its wrapper fails it.

The steps above were not run in a window.
