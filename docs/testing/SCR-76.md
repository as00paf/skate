# SCR-76: TypeScript scripts get plain objects from every gameplay event

## What changed

- `ctx.events.on` (and `hooks.on` in project scripts) gives a TypeScript script a plain object for every engine
  gameplay event, with its entities wrapped: `e.target.name` works. Before, only the two AI events were converted and
  the other 47 arrived as raw host maps.
- A map or entity that a Kotlin script emits also reaches TypeScript as a plain object (a copy, as in Lua).
- Kotlin and Lua are unchanged. A payload that a TypeScript script emits and receives itself is still the same object.
- No new demo object: this is an API fix, tested on the Feature Showcase's weapon station.

## Covered by headless tests (run by the agent)

- `GameplayEventHostsTest`: one script in the three languages writes out the payload of a sample of every bound event;
  the texts must be equal. A newly bound event without a sample there fails the test, and `GameplayEventBindingsTest`
  fails for a new event that is not bound.
- The steps below were played headless on a new Feature Showcase project, with the log lines given here. Not run in an
  editor window.

## Manual check

1. Create a new project from the **Feature Showcase** template and add a file `Assets/Scripts/Payloads.ts`:
   ```typescript
   export function onCreate(ctx: any) {
     const show = (name: string, text: (e: any) => string) => ctx.events.on(name, (e: any) => ctx.log.info(name + ": " + text(e)));
     show("currency.changed", (e) => `${e.currency} ${e.old} -> ${e.new}`);
     show("shop.purchased", (e) => `${e.quantity} ${e.itemId} for ${JSON.stringify(e.cost)}`);
     show("weapon.hit", (e) => `${e.holder.name} hit ${e.target.name} for ${e.damage}`);
   }
   export function onUpdate(ctx: any, dt: number) {
     if (!ctx.input.wasActionPressed("showcase.stats.strength")) return;
     ctx.currency.add("showcase.coins", 6);
     ctx.shop.buy("showcase.shop", "showcase.hat");
     ctx.weapons.fire();
   }
   ```
2. In the `FeatureShowcase` scene select `[Weapons] Area` > `[Weapons] Dummy 1` and set its position Z to `-28.5` (the
   pistol's line of fire), then select `[Weapons] Player`, add a **Script** component and set its path to
   `Assets/Scripts/Payloads.ts`.
3. Press Play, click the game view and press **X**. The Console shows (among lines of other stations):
   ```text
   currency.changed: showcase.coins 0 -> 6
   currency.changed: showcase.coins 6 -> 1
   shop.purchased: 1 showcase.hat for {"showcase.coins":5}
   weapon.hit: [Weapons] Player hit [Weapons] Dummy 1 for 20
   ```
   The coins may start from another balance if you played before without restarting the editor. The shop has 2 hats: a
   third **X** buys nothing.
