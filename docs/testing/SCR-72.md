# SCR-72: ctx.stats and ctx.quests in Lua and TypeScript

## What changed

- Lua and TypeScript scripts have `ctx.stats` and `ctx.quests`, with the names, defaults and results of Kotlin.
- A stacking buff is a table (Lua) or object (TypeScript): `{stat, op, amount, duration, stackKey, maxStacks}`.
- `ctx.events.on("stats.changed", ...)` gives `{owner, stat, old, new}` in both.
- A TypeScript error raised inside an engine call (such as `ctx.stats.of(null)`) now names the script's own line; it
  named an unrelated one.

## Covered by headless tests (run by the agent)

- `ScriptStatsQuestsHostsTest`: one script, written in the three languages, must log the same lines (stats, modifiers,
  stacking, another entity, handlers, quests); a missing entity reports the script's file and line.
- The steps below, both scripts, were also played headless with an installed build (`skate batch`: `script.setPath`,
  `scene.run` with the two actions, `logs.list`): the log lines are the ones given here.

## Manual check

`StatsComponent` is not in the Add Component menu, so use the Feature Showcase, whose Stats station has one.

1. Create a new project from the **Feature Showcase** template and add a file `Assets/Scripts/Stats.lua`:
   ```lua
   function onCreate(ctx)
     ctx.stats.onChanged(function(stat, old, new) ctx.log.info(stat .. " " .. old .. " -> " .. new) end)
     ctx.quests.onCompleted(function(id) ctx.log.info("completed " .. id) end)
     ctx.log.info("orbs " .. ctx.quests.state("showcase.orbs"))
   end
   function onUpdate(ctx, dt)
     if ctx.input.wasActionPressed("showcase.stats.strength") then
       ctx.stats.addModifier({ stat = "strength", op = "add", amount = 2, duration = 3, stackKey = "star" })
     end
     if ctx.input.wasActionPressed("showcase.stats.speed") then
       ctx.quests.start("showcase.orbs")
       ctx.quests.report("showcase.orbs", "collect", 3)
       ctx.quests.complete("showcase.orbs", "deliver")
     end
   end
   ```
2. In the `FeatureShowcase` scene select `[Stats] Station` and set the path of its Script component to
   `Assets/Scripts/Stats.lua`.
3. Press Play. The Console shows `orbs available`. Click the game view and press **X**: it shows `damage 2 -> 6` and
   `strength 1 -> 3`, and about 3 seconds later `damage 6 -> 2` and `strength 3 -> 1`.
4. Press **Z**. The Console shows `completed showcase.orbs`.
5. Stop. Add `Assets/Scripts/Stats.ts`, set the Script component's path to it and press Play:
   ```typescript
   export function onCreate(ctx: any) {
     ctx.stats.onChanged((stat: string, old: number, now: number) => ctx.log.info(`${stat} ${old} -> ${now}`));
     ctx.quests.onCompleted((id: string) => ctx.log.info(`completed ${id}`));
     ctx.log.info("orbs " + ctx.quests.state("showcase.orbs"));
   }
   export function onUpdate(ctx: any, dt: number) {
     if (ctx.input.wasActionPressed("showcase.stats.strength")) {
       ctx.stats.addModifier({ stat: "strength", op: "add", amount: 2, duration: 3, stackKey: "star" });
     }
     if (ctx.input.wasActionPressed("showcase.stats.speed")) ctx.quests.complete("showcase.finale", "celebrate");
   }
   ```
6. The Console shows `orbs completed`. **X** gives the same four lines as in step 3, and **Z** shows
   `completed showcase.finale`.
