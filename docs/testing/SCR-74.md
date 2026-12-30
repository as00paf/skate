# SCR-74: ctx.currency, ctx.shop, ctx.achievements and ctx.weapons in Lua and TypeScript

## What changed

- Lua and TypeScript scripts have `ctx.currency`, `ctx.shop`, `ctx.achievements` and `ctx.weapons`, with the names,
  defaults and results of Kotlin. Neither had any of the four before.
- A cost is a table (Lua) or an object (TypeScript): `canAfford({ coins = 5 })`, `canAfford({ coins: 5 })`.
- Fractional amounts lose their fraction in both.

## Covered by headless tests (run by the agent)

- `ScriptEconomyHostsTest`: one script, written in the three languages, must log the same lines (wallet, shop,
  achievements, weapons and every handler) and leave the same trigger, reload and switch requests on the weapon holder.
- The steps below, both scripts, were also played headless with an installed build (`skate batch`): the log lines are the
  ones given here. Not run in an editor window.

## Manual check

The Feature Showcase declares coins, a shop selling a hat for 5 coins, two achievements and a pistol.

1. Create a new project from the **Feature Showcase** template and add a file `Assets/Scripts/Economy.lua`:
   ```lua
   function onCreate(ctx)
     ctx.currency.onChanged(function(id, old, new) ctx.log.info(id .. " " .. old .. " -> " .. new) end)
     ctx.shop.onPurchased(function(shop, item, quantity) ctx.log.info("bought " .. quantity .. " " .. item) end)
     ctx.achievements.onUnlocked(function(id) ctx.log.info("unlocked " .. id) end)
     ctx.weapons.onFired(function(weapon) ctx.log.info("fired " .. weapon .. ", left " .. ctx.weapons.ammo().magazine) end)
     ctx.weapons.onHit(function(weapon, target, damage) ctx.log.info("hit " .. target.name .. " for " .. damage) end)
     ctx.log.info("in hand: " .. ctx.weapons.active)
   end
   function onUpdate(ctx, dt)
     if ctx.input.wasActionPressed("showcase.stats.strength") then
       ctx.currency.add("showcase.coins", 6)
       if ctx.currency.canAfford({ ["showcase.coins"] = 5 }) then ctx.shop.buy("showcase.shop", "showcase.hat") end
       ctx.weapons.fire()
     end
     if ctx.input.wasActionPressed("showcase.stats.speed") then ctx.achievements.report("showcase.stars", 3) end
   end
   ```
2. In the `FeatureShowcase` scene select `[Weapons] Dummy 1` and set its position Z to `-28.5` (the pistol's line of
   fire), then select `[Weapons] Player`, add a **Script** component and set its path to
   `Assets/Scripts/Economy.lua`.
3. Press Play. The Console shows `in hand: pistol`. Click the game view and press **X**: it shows (the ball lines come from another
   station)
   ```text
   showcase.coins 0 -> 6
   showcase.coins 6 -> 1
   bought 1 showcase.hat
   hit [Weapons] Dummy 1 for 20
   fired pistol, left 11
   ```
4. Press **Z**: it shows `unlocked showcase.stars`.
5. Stop. Add `Assets/Scripts/Economy.ts`, set the Script component's path to it and press Play:
   ```typescript
   export function onCreate(ctx: any) {
     ctx.currency.onChanged((id: string, old: number, now: number) => ctx.log.info(`${id} ${old} -> ${now}`));
     ctx.shop.onPurchased((shop: string, item: string, quantity: number) => ctx.log.info(`bought ${quantity} ${item}`));
     ctx.achievements.onUnlocked((id: string) => ctx.log.info(`unlocked ${id}`));
     ctx.weapons.onFired((weapon: string) => ctx.log.info(`fired ${weapon}, left ${ctx.weapons.ammo().magazine}`));
     ctx.weapons.onHit((weapon: string, target: any, damage: number) => ctx.log.info(`hit ${target.name} for ${damage}`));
     ctx.log.info("in hand: " + ctx.weapons.active);
   }
   export function onUpdate(ctx: any, dt: number) {
     if (ctx.input.wasActionPressed("showcase.stats.strength")) {
       ctx.currency.add("showcase.coins", 6);
       if (ctx.currency.canAfford({ "showcase.coins": 5 })) ctx.shop.buy("showcase.shop", "showcase.hat");
       ctx.weapons.fire();
     }
     if (ctx.input.wasActionPressed("showcase.stats.speed")) ctx.achievements.unlock("showcase.trophy");
   }
   ```
6. The Console shows the same lines as in step 3; the coins may start from another balance (the wallet is kept while the
   editor stays open), and always go up 6, then down 5. **Z** shows `unlocked showcase.trophy`.

The shop has 2 hats: a third **X** without restarting the editor buys nothing and only adds coins.
