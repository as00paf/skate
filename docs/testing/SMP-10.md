# SMP-10: AI kit without the CLI-12 workarounds

The AI kit (`src/main/resources/templates/ai`, golden copy `docs/ai-kit`) no longer teaches workarounds for gaps
that CLI-12 fixed. The worked examples now use the direct operations:

- `skate-scenes`: the ramp comes solid from `entity.createPrimitive` (static body); a rail comes from `prefab.spawn`.
  The note "prefab.spawn works in the editor only" is gone.
- `skate-operations`: the crate is `entity.createPrimitive --body DYNAMIC`, with no collider or body added by hand.
- `skate-physics`: the ball is `entity.createPrimitive --body DYNAMIC` (its capsule collider comes with it); the
  Fracture section adds a `DestructibleComponent` by operation.
- `skate-game-ui` and `skate-ship`: `project.setLanguages` replaces "edit supportedLanguages in the .skateproject".
- `skate-testing`, `AGENTS.md` and the agents' rules: `scene.run` plays physics, systems and scripts; `--track`
  reports end positions; `--input` drives player input. The "depends on the engine version" hedges are gone.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0. Among them:
   - `AiKitProseTest`: every batch line of the five first skills runs on a new project; the crate has a
     `BoxCollider3D`, a `RigidBody3D` and a `DestructibleComponent`; the scene holds the spawned rail.
   - `AiKitWorkedExamplesTest`: the `jsonl` examples of the other five skills run; the skate-testing run tracks a
     dynamic ball dropped at y = 6 and finds it lower after 60 frames (physics runs headless).
   - `AiKitSyncTest`: `docs/ai-kit` matches the rendered kit.

## B. By hand (not run by the agent: needs an installed `skate` CLI)

1. `skate create KitCheck --dir C:\tmp`, then copy the `level.jsonl` lines of
   `C:\tmp\KitCheck\.claude\skills\skate-scenes\SKILL.md` into `C:\tmp\level.jsonl`.
2. `skate batch C:\tmp\KitCheck C:\tmp\level.jsonl`. Expected: exit code 0.
3. `skate op scene.entities C:\tmp\KitCheck --scene MainScene`. Expected: `Level/Ramp` lists `BoxCollider3D` and
   `RigidBody3D`, and a rail entity is listed.
