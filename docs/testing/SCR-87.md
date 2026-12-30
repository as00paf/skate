# SCR-87: scripts read a quest's rewards and an achievement's goal

The Quests window edits rewards since EDT-364.

1. In any project, open View > Windows > Project > Quests, add a quest with the id `stars`, one objective `collect`
   (goal 1) and a reward with kind `candy`, id `mint`, amount 5.
2. In the Achievements window, add an achievement with the id `shots` and the goal 7.
3. Add `Assets/Scripts/Pay.lua` and put a Script component with it on an object of the start scene:

   ```lua
   function onCreate(ctx)
     ctx.log.info("goal " .. ctx.achievements.goal("shots"))
     ctx.quests.onCompleted(function(quest)
       for _, reward in ipairs(ctx.quests.rewards(quest)) do
         ctx.log.info("pay " .. reward.amount .. " " .. reward.id .. " (" .. reward.kind .. ")")
       end
     end)
   end

   function onUpdate(ctx, dt)
     ctx.quests.start("stars")
     ctx.quests.complete("stars", "collect")
   end
   ```

4. Press Play: the console shows `goal 7`, then `pay 5 mint (candy)`, once. If the second line is missing, the quest was already completed: press its
   Reset in the Quests window and play again.
5. Stop, set the goal to 9 in the Achievements window, press Play: `goal 9`.

Checked by the agent: the same calls in Kotlin, Lua and TypeScript, with a custom reward paid into a currency
(`ScriptQuestRewardsHostsTest`). Not run by the agent: the steps in the editor window.
