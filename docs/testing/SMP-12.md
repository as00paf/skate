# SMP-12: Scenarios for every Feature Showcase area and MainScene skate feature

What changed: new projects from the **Feature Showcase** and **Skate** templates come with a `Scenarios/` folder
that `skate test <project>` runs (docs/scenarios.md). Each scenario plays the scene headless with an input timeline
and checks where things end up. It also checks that no ERROR is logged. Two showcase scenarios also compare a shot
with a baseline image.

- Feature Showcase: `Scenarios/areas/<area>.scenario.json`, one per area (`lights` … `ai`), plus `vehicle-drive` and
  `walker`; `Scenarios/shots/overview` and `shots/surfaces` (baseline images in `*.baselines/frame-0040.png`).
- Skate (MainScene): `Scenarios/walk`, `jump`, `mount`, `push`, `steer`, `brake`, `ollie`.
- The showcase project's random seed is now fixed (`1066973973`), so its procedural island looks the same in every new
  showcase and the shots match.

Checked by the agent with the installed engine (`build.sh dist`): `skate sample` twice into new folders, then
`skate test` on each. Both passed 25 of 25, with the two shots identical to the baselines (0 pixels differ). The
same scenarios run three times in a row on one project also passed with identical shots. `skate create --template
skate-game`, then `skate test`, passed 7 of 7. `TemplateScenariosTest` checks that every showcase area has a scenario,
that the index lists every bundled file, that each scenario parses and plays its template's scene headless with its
baselines present, the fixed seed, and that the shots run last.

## Steps

Use the installed `skate` (or `skate.bat` on Windows).

1. `skate sample --dir <folder>`, then `skate test <folder>/FeatureShowcase`. Expected: 25 passed, 0 failed, exit code
   0, in about a minute. It needs a desktop session and a GPU, because the two shots open a hidden window.
2. Open `<folder>/FeatureShowcase/Scenarios/shots/overview.baselines/frame-0040.png`: every area pad from the start
   camera, with the island and the city behind it.
3. To see a failure, edit `Scenarios/areas/joints.scenario.json`: change the `SliderBlock` `at` y from `1.5` to
   `3.5`, then run `skate test <folder>/FeatureShowcase Scenarios/areas/joints.scenario.json`. Expected: exit code 1
   and a line `Scenarios/areas/joints.scenario.json:<line>: positions.[Joints] SliderBlock: ...` (the block dropped to
   its lower limit at y 1.5). Undo the change.
4. `skate create Skate --dir <folder> --template skate-game`, then `skate test <folder>/Skate`. Expected: 7 passed.
5. In the editor, create a project from the **Feature Showcase** template. Its Project panel shows a `Scenarios`
   folder next to `Assets`.

What each area's scenario checks (the "steps for the human" of the area are in docs/samples.md; this is what the
scenario proves without a person):

| Scenario | Checks |
|---|---|
| `physics` | ball falls and rests, top box of the stack settles, solver tower stands, balls roll off the hull and mesh banks, ball over the imported bank stays on it |
| `joints` | slider block at its lower limit; pendulum and lamp stay on their joints |
| `vehicle`, `vehicle-drive` | car rests on its suspension; driving forward stops before the front barrier (assist), barrier untouched |
| `netcode` | with the camera near (`camera.cycle`), the server skater and both copies move off the start |
| `animation` | root-motion character walks forward, in-place one stays, warp character walks on |
| `nature` | crates, ball and log float in the pool, light crate highest, heavy lowest |
| `terrain` | ball lands on the streamed mound (positions only, no image) |
| `destruction` | medium and strong crates land and hold |
| `ai` | guard stays on its route, rusher stays in its pen |
| `lights`, `shadows`, `materials`, `particles`, `audio`, `prefabs`, `fog`, `items`, `postfx`, `city`, `surfaces`, `swim`, `walker` | the area loads and plays without errors, its objects in place |

Not covered yet (they need tooling, not scenarios): an image of each area, the HUD text in shots, and the swimming,
pickup and combat demos.
