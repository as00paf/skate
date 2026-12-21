# SCR-23: script hosts found through ServiceLoader

The engine's `ScriptingSystem` no longer creates `TypeScriptHost` itself. It registers every script host listed in
`META-INF/services/com.pafoid.skate.engine.scripting.host.ScriptHost`. The desktop file lists `TypeScriptHost`, so
on desktop `.ts` and `.js` scripts behave exactly as before. Nothing in the editor's UI changes.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.host.ScriptHostDiscoveryTest"`
   Expected: exit 0, `tests: 5 run, 0 failures`:
   - the service file yields `TypeScriptHost` for `.ts` and `.js`;
   - two registries get separate host instances;
   - a service entry naming a missing class is reported and skipped, and the other hosts still load;
   - a `ScriptingSystem` built with its default hosts runs a `.ts` script;
   - no file under `engine/` or `game/` other than `TypeScriptHost.kt` references `TypeScriptHost`.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line.

## B. In the editor (TypeScript still runs)

1. Open any project. In the project's `assets` folder create `spin.ts`:

   ```ts
   export function onCreate(ctx: any): void {
       ctx.log.info("ts hello from " + ctx.entity.name);
   }
   export function onUpdate(ctx: any, dt: number): void {
       ctx.entity.transform.rotation.y += 90 * dt;
   }
   ```
2. Select an object in the Hierarchy. In Properties click **+** and choose **Script**. In its **Script** field, type
   `assets/spin.ts` (the path from the project folder) and press Enter.
3. Open the Console and press **Play**.
   - Expected: the Console shows `ts hello from <object name>`, and the object spins about Y.
   - Expected: no `Script host unavailable` error in the Console.
4. Press **Stop**. Expected: the object stops spinning, and the Console shows no error.
