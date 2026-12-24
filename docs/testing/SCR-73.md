# SCR-73: ctx.skills in Kotlin, Lua and TypeScript

## What changed

- Scripts have `ctx.skills`, with the same names, defaults and results in the three languages: level, XP and points,
  `rank`, `canUnlock`, `unlock`, `refund`, `respec`, `grant`, `activate`, `canActivate`, `cooldown`, `setSlot`, `of(entity)`.
- `onUnlocked`, `onLevelUp` and `onActivated` call the script back, and `ctx.events.on` receives the six skill events
  (`skill.unlocked`, `skill.refunded`, `skill.xp.gained`, `skill.level.up`, `skill.activated`, `skill.ready`).
- Documentation: `docs/scripting-api.md`, section *Skills*.

There is no Skills window or showcase station yet (GPL-97 slices 97j and 97l), so these steps write the skills file by
hand.

## Run by the agent

- `ScriptSkillsHostsTest`: one script, written in the three languages, must log the same 28 lines (every member and
  handler, every refusal but quests, the six events, another entity, an entity without skills).
- `ScriptSkillsEngineTest`: on a headless engine, a script hears the skill it uses and the one used with slot 1.
- Steps 2 to 8 played headless with an installed build on a new Feature Showcase (`skate batch`), with the files below:
  each language logged the lines given here.
- Not run by the agent: the steps in the editor window.

## Manual check

1. **File > New Project > Feature Showcase**, then close the project. In its folder, create `Assets/Data/game.skills`:
   ```json
   {
     "trees": [{ "id": "body", "nameKey": "Body" }],
     "skills": [
       {
         "id": "rage", "tree": "body", "nameKey": "Rage", "descriptionKey": "Hit harder", "requiresLevel": 2,
         "active": {
           "cooldown": 5, "duration": 3,
           "modifiers": [{ "stat": "strength", "op": "ADD", "amount": 2 }]
         }
       }
     ],
     "levels": { "maxLevel": 2, "baseXp": 50, "pointsPerLevel": 1 }
   }
   ```
2. In the same folder, create `Assets/Scripts/Skills.lua`:
   ```lua
   function onCreate(ctx)
     local s = ctx.skills
     s.onLevelUp(function(level, points) ctx.log.info("level " .. level .. ", points " .. points) end)
     s.onUnlocked(function(skill, rank) ctx.log.info("unlocked " .. skill .. " " .. rank) end)
     s.onActivated(function(skill, rank) ctx.log.info("used " .. skill .. ", strength " .. ctx.stats.get("strength")) end)
     ctx.events.on("skill.ready", function(e) ctx.log.info("ready " .. e.skill) end)
   end
   function onUpdate(ctx, dt)
     local s = ctx.skills
     if ctx.input.wasActionPressed("showcase.stats.strength") then
       s.addXp(30)
       if not s.unlock("rage") then ctx.log.info("not unlocked: " .. s.canUnlock("rage")) end
     end
     if ctx.input.wasActionPressed("showcase.stats.speed") then
       if not s.activate("rage") then ctx.log.info("not used: " .. s.canActivate("rage")) end
     end
   end
   ```
3. Open the project again. In the `FeatureShowcase` scene select `[Stats] Station`. Click **+**, then
   **Gameplay > Skills**, and set the path of its Script component to `Assets/Scripts/Skills.lua`.
4. Press **Play** and click the game view. Press **Z**: the Console shows `not used: locked`.
5. Press **X**: it shows `not unlocked: level`. Press **X** again: it shows `level 2, points 1` and `unlocked rage 1`.
6. Press **Z**: it shows `used rage, strength 3`. Press **Z** again at once: `not used: cooldown`. After 5 seconds it
   shows `ready rage`.
7. Stop. Close the project and open it again, which forgets the skill progress of this session. Create
   `Assets/Scripts/Skills.ts`, set the Script component's path to it and repeat steps 4 to 6: the lines are the same.
   ```typescript
   export function onCreate(ctx: any) {
     const s = ctx.skills;
     s.onLevelUp((level: number, points: number) => ctx.log.info(`level ${level}, points ${points}`));
     s.onUnlocked((skill: string, rank: number) => ctx.log.info(`unlocked ${skill} ${rank}`));
     s.onActivated((skill: string, rank: number) => ctx.log.info(`used ${skill}, strength ${ctx.stats.get("strength")}`));
     ctx.events.on("skill.ready", (e: any) => ctx.log.info(`ready ${e.skill}`));
   }
   export function onUpdate(ctx: any, dt: number) {
     const s = ctx.skills;
     if (ctx.input.wasActionPressed("showcase.stats.strength")) {
       s.addXp(30);
       if (!s.unlock("rage")) ctx.log.info("not unlocked: " + s.canUnlock("rage"));
     }
     if (ctx.input.wasActionPressed("showcase.stats.speed")) {
       if (!s.activate("rage")) ctx.log.info("not used: " + s.canActivate("rage"));
     }
   }
   ```
8. Do the same with `Assets/Scripts/Skills.kts`:
   ```kotlin
   onCreate { ctx ->
       val s = ctx.skills
       s.onLevelUp { level, points -> ctx.log.info("level $level, points $points") }
       s.onUnlocked { skill, rank -> ctx.log.info("unlocked $skill $rank") }
       s.onActivated { skill, _ -> ctx.log.info("used $skill, strength ${ctx.stats.get("strength").toInt()}") }
       ctx.events.on("skill.ready") { e -> ctx.log.info("ready ${(e as Map<*, *>)["skill"]}") }
   }
   onUpdate { ctx, _ ->
       val s = ctx.skills
       if (ctx.input.wasActionPressed("showcase.stats.strength")) {
           s.addXp(30)
           if (!s.unlock("rage")) ctx.log.info("not unlocked: ${s.canUnlock("rage")}")
       }
       if (ctx.input.wasActionPressed("showcase.stats.speed")) {
           if (!s.activate("rage")) ctx.log.info("not used: ${s.canActivate("rage")}")
       }
   }
   ```
