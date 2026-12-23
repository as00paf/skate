# AUD-40: Exported games ship the engine sounds they play (testing)

## What changed

The engine's `Sounds/Surfaces/snow/skid_01.wav` and `concrete/skid_01.wav` were never missing from the install. The
**export** left them out: the sounds the engine plays on its own were packed only for water and swimmers. An exported
game with vehicles, characters, skateboards or destructibles logged `Sound file not found 'engine:Sounds/...'` and
stayed silent for them.

An export now packs, for each of these components in a scene or prefab:

| Component | Sounds packed | Size |
|---|---|---|
| Vehicle | tyre and skid loops | 0.6 MB |
| Ground State (a character) | footsteps, landings, water splashes | 1.3 MB |
| Skate State (a skater) | board roll, slide, grind, landings, water splashes | 2.5 MB |
| Destructible | breaks and cracks | 0.6 MB |

The destruction sounds are also in the engine defaults list now: a project created with copied defaults gets them.

A game exported before this change needs a new export.

## Automated checks (headless)

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.assets.defaults.EngineSoundReferencesTest" \
  --tests "com.pafoid.skate.engine.utils.ImpliedSoundsPackingTest" \
  --tests "com.pafoid.skate.templates.RacingExportSoundsTest"
```

`EngineSoundReferencesTest` fails when an `engine:Sounds/...` file that engine code, a template, a tool or an engine
asset names is not in `assets/`, which the install copies whole. Names must match in case too: the
install on Windows would accept a wrong case that fails on Linux. `RacingExportSoundsTest` exports the Racing template and
finds the tyre and skid sound of every surface of its circuit with only the pack.

## By hand

1. In the editor, create a project from the **Racing** template and export it (**File > Export Project**).
2. Run the exported game and drive: the tyres are heard, and skid when you pull the hand brake at speed. Do it on the
   concrete and snow strips of the back straight too.
3. Open the game's log: it has no `Sound file not found 'engine:Sounds/...'` line.
