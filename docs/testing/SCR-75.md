# SCR-75: ScriptVehicle rpm and gear

## What changed

- `ScriptVehicle` has `rpm` and `gear`, read only, in Kotlin, Lua and TypeScript. Gear is 1 and up forward, 0 neutral,
  -1 and down reverse.
- TypeScript's `getComponent("Vehicle")` now works: it returned an object without any of its fields, so a `.ts` script
  could not drive a car.

## Covered by headless tests (run by the agent)

- `ScriptVehicleHostsTest`: each language reads both and cannot write them; a TypeScript script drives the vehicle and
  reads its wheels.
- `ScriptVehiclePhysicsTest`: both follow a simulated car through idle, first gear, rest and reverse, and what a vehicle
  without driven wheels or without torque reads.
- The scripts below were also played headless in the Racing sample with an installed build (`skate batch`): both gave
  the lines of step 3. Not run in an editor window.

## Manual check

1. Create a new project from the **Racing** template and add a file `Assets/Scripts/Dash.lua`:
   ```lua
   local last
   function onUpdate(ctx, dt)
     local car = ctx.entity.getComponent("Vehicle")
     local name = car.gear < 0 and "R" or car.gear == 0 and "N" or tostring(car.gear)
     if name ~= last then ctx.log.info("lua " .. name .. " at " .. math.floor(car.rpm) .. " rpm") end
     last = name
   end
   ```
2. In the `Racing` scene select `Car`, add a **Script** component and set its path to `Assets/Scripts/Dash.lua`.
3. Press Play and click the game view. Hold **W** for about 2 seconds, then hold **Space** (hand brake) until the car
   stands still, then hold **S**. The Console shows a line for each gear change (rpm values vary a little):
   ```text
   lua N at 0 rpm
   lua 1 at 1135 rpm
   lua 2 at 4077 rpm
   lua 1 at 1000 rpm
   lua N at 1000 rpm
   lua R at 1135 rpm
   ```
   Holding W longer reaches 3 and up; each upshift comes at about 4000 rpm.
4. Stop. Add `Assets/Scripts/Dash.ts`, set the Script component's path to it and repeat step 3: the same lines, starting
   with `ts`.
   ```typescript
   let last = "";
   export function onUpdate(ctx: any, dt: number) {
     const car = ctx.entity.getComponent("Vehicle");
     const name = car.gear < 0 ? "R" : car.gear === 0 ? "N" : String(car.gear);
     if (name !== last) ctx.log.info(`ts ${name} at ${Math.floor(car.rpm)} rpm`);
     last = name;
   }
   ```
