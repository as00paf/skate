# SMP-16: Three scenarios for QA-69 (vehicle brake, vehicle steer, MainScene swim)

What changed: new projects get three more headless scenarios (docs/scenarios.md). They cover what
the Feature Showcase driving test and the Skate MainScene swim test checked end to end (docs/design/QA-69.md §4), and
replace them: QA-69 deleted both test classes.

| Scenario | Input (project actions) | Passes when |
|---|---|---|
| Feature Showcase `Scenarios/areas/vehicle-brake` | `showcase.drive` 1 s (frames 60-120), then `showcase.brake` 1 s, then nothing, 300 frames | `[Vehicle] Car` ends at z 2.6-4.2 (measured 3.685). Driving 1 s alone reaches 2.35, and coasting without the brake reaches 4.665. The assist stops the car further on (4-6, `vehicle-drive`) |
| Feature Showcase `Scenarios/areas/vehicle-steer` | `showcase.drive` -1 for 1.5 s, then `showcase.drive` + `showcase.steer` 1 (right) for 1 s, then `showcase.brake`, 360 frames | the car ends at x 4.0-6.5 (measured 5.0). Without steering it stays on x 8 |
| Skate `Scenarios/swim` | walk west (`moveX`) and south (`moveY`), `mount.recall`, `toggle_mount`, `skate.push` off the floor's south edge; then swim off the coping, tread (`jump` held), `mount.recall`, swim back at half stick (`moveY` 0.5) and tap `jump` once at frame 1114; 1450 frames | `Skater` ends on the floor (y -0.1 to 0.15) north of the coping (z -20.25 to -19; `BASIN_NORTH_Z` is -20.3), measured (-6.22, 0, -19.95). `Skateboard` is in his hand (y 0.5-1.6), measured (-6.45, 1.08, -20.0) |

Two differences from the old tests:
- **Steer: 1 s, not 2 s.** The scenario starts from rest at the start line, not 5 m further on as the test did.
  After 2 s of full right lock the car leaves the pad's west edge (x 2), so the scenario steers for 1 s, then brakes.
- **Swim: one jump tap, on the way in.** A jump at the surface out of reach of the coping only hops, and the hop takes
  the swimmer out of the surface state for about a second. Against the wall the climb-out sensor finds no edge either.
  So the scenario taps `jump` once, while he swims in at half stick: the tap works from about frame 1106 to frame 1122,
  and the scenario uses 1114.

Checked by the agent with the installed engine (`build.sh dist`):
- `skate create` of a fresh `skate-game` project, then `skate test`: 8 passed.
- A fresh `feature-showcase` project, then `skate test`: 27 passed, the two shots included.
- Deliberate breaks, each in a fresh project, each failing its scenario with exit code 1:
  - `ShowcaseVehicle.kts` ignores `showcase.brake`: `vehicle-brake` fails, the car at z 4.665.
  - `ShowcaseVehicle.kts` ignores `showcase.steer`: `vehicle-steer` fails, the car at x 8.014.
  - MainScene's skater with **Climb Out of Water** off: `swim` fails, the skater still in the water at y -1.97 and the
    board under water. `vehicle-drive` still passes with the script edit.

## Steps

Use the installed `skate` (or `skate.bat` on Windows).

1. `skate create Skate --dir <folder> --template skate-game`, then `skate test <folder>/Skate`. Expected: 8 passed,
   `Scenarios/swim.scenario.json` among them, exit code 0.
2. `skate create Showcase --dir <folder> --template feature-showcase`, then `skate test <folder>/Showcase`. Expected:
   27 passed, exit code 0 (the two shots need a desktop session and a GPU).
3. To see a failure, open `<folder>/Showcase/Assets/Scripts/ShowcaseVehicle.kts` and change
   `else ctx.input.action("showcase.brake")` to `else 0f`. Then run
   `skate test <folder>/Showcase Scenarios/areas/vehicle-brake.scenario.json`. Expected: exit code 1 and the line
   `Scenarios/areas/vehicle-brake.scenario.json:<line>: positions.[Vehicle] Car: [Vehicle] Car at [8.002, 0.530, 4.665] is outside min [7.800, 0.300, 2.600] max [8.200, 0.800, 4.200] on z`.
   Undo the change.
4. Optional, a second break: in the editor, open the Skate project's **MainScene**, select **Skater**, untick
   **Traversal (Parkour) › Climb Out of Water** and save. Then run `skate test <folder>/Skate Scenarios/swim.scenario.json`.
   Expected: exit code 1, `positions.Skater: Skater at [-6.207, -1.970, -20.486] is outside ...`. Tick it again
   and save.
