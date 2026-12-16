# CLI-12: kit eval gaps

The AI kit's worked examples (SMP-6/SMP-7) needed workarounds for five gaps. All five are fixed:

- **`scene.run` plays the scene as the game does.** It used to step only the scene copy's components and its
  scripts. It now plays on a headless engine (`Engine.startHeadless`): every simulation system of the game
  (physics, gameplay, animation, AI, scripts with `ctx.physics` and input, UI logic) with no window, renderer or
  audio. The engine opens the project file once per session, and each run plays the session's current scene
  (unsaved edits included). `scene.capture` steps the same way (`EnginePlayWorld`). New option `track`
  (`skate run --track Ball,Crate`): the result's `tracked` gives each entity's world position after the last frame
  (`null` when it was removed). What the run logs is copied into the session's log, so `logs.list` shows it. A script
  that does not compile or throws still fails the run (exit code 1 in the CLI). `skate help` now says so.
- **`prefab.spawn` works headless** (CLI, MCP): the prefab goes into the named scene. Before, it failed with
  "did not reach scene".
- **`entity.createPrimitive` adds a collider that fits the mesh and a rigid body.** Cube and plane get a
  BoxCollider3D, sphere a CapsuleCollider3D (radius 0.7, almost no straight part), cylinder a CylinderCollider3D. The
  new `body` option is `STATIC` (default), `DYNAMIC`, `KINEMATIC` or `NONE` (collider only). The editor's
  Create > primitive menu runs the same operation, so editor primitives now get a collider and a static body too.
- **`DestructibleComponent` can be added** with `component.add --type DestructibleComponent`, and it is now in the
  editor's Add Component menu under Physics as "Destructible".
- **`project.setLanguages`** sets `supportedLanguages` and `startupLanguage` (`--languages en,fr [--startup fr]`),
  undoable, saved with the project.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.editor.operations.*"`
   Expected: exit 0. Among them:
   - `SceneRunOpTest`: a dynamic sphere dropped from y = 6 onto a static cube ends at y between 1.6 and 2.2 (it
     fell and rests on the ground); the session's ball is still at y = 6; a script's `ctx.log.info` reaches the
     session's log; a throwing script still fails the run with `Assets/Scripts/Boom.lua:2`.
   - `SceneEntityOpsTest`: each primitive type gets its collider and the requested body; `body` NONE gives none.
   - `ComponentPrefabOpsTest`: `prefab.spawn` works headless; `DestructibleComponent` is added and its fields set.
   - `SettingsOpsTest`: `project.setLanguages` keeps the start language when it is still offered, else takes the first,
     refuses a start language that is not offered, and undoes.
2. `tools/herdr/build.sh test --module tools:cli`
   Expected: exit 0. `KitGapsCliTest` runs one `skate batch` with all five fixes on a new project, checks the saved
   scene and project, then `skate run --track Ball` reports the ball resting on the ground; a throwing script makes
   `skate run` exit non-zero.
3. `tools/herdr/build.sh test --module tools:mcp`
   Expected: exit 0. `KitGapsToolsTest` does the same through the MCP tools (`entity_createPrimitive`,
   `component_add`, `prefab_spawn`, `project_setLanguages`, `scene_run`).
4. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0 (the AI kit's generated references, `docs/cli.md` and `tools/mcp/README.md` are up to date).

## B. With the CLI (not run by the agent: it needs an installed `skate` CLI)

1. In an empty folder such as `C:\tmp`, create a project: `skate create Drop --dir C:\tmp`. The project folder is
   `C:\tmp\Drop` and its scene `MainScene`.
2. Create `C:\tmp\drop.jsonl` with these lines:

   ```
   {"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "CUBE", "name": "Ground", "halfExtents": "10,0.5,10"}}
   {"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "SPHERE", "name": "Ball", "halfExtents": "0.5,0.5,0.5", "body": "DYNAMIC"}}
   {"op": "entity.transform", "args": {"scene": "MainScene", "entity": "Ball", "position": "0,6,0"}}
   {"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "CUBE", "name": "Crate"}}
   {"op": "component.add", "args": {"scene": "MainScene", "entity": "Crate", "type": "DestructibleComponent"}}
   {"op": "prefab.spawn", "args": {"scene": "MainScene", "prefab": "RAIL"}}
   {"op": "project.setLanguages", "args": {"languages": "en,fr", "startup": "fr"}}
   ```

3. `skate batch C:\tmp\Drop C:\tmp\drop.jsonl`. Expected: one JSON result per line, then `{"saved": ...}`, and exit
   code 0 (`echo %ERRORLEVEL%` prints `0`).
4. `skate op entity.get C:\tmp\Drop --scene MainScene --path Crate`. Expected: the components include
   `BoxCollider3D`, `RigidBody3D` (bodyType `Static`) and `DestructibleComponent`.
5. Open `C:\tmp\Drop\Drop.skateproject` in a text editor. Expected: `"supportedLanguages": ["en", "fr"]` and
   `"startupLanguage": "fr"`.
6. `skate run C:\tmp\Drop --frames 180 --track Ball,Ground`. Expected: exit code 0 and, in the result,
   `"tracked": {"Ball": [0.0, y, 0.0], "Ground": [0.0, 1.0, 0.0]}` with y about 1.85 (the ball fell from 6 and rests
   on the ground's top at 1.5).
7. `skate run C:\tmp\Drop --frames 2 --track Nobody`. Expected: `Entity 'Nobody' not found in scene 'MainScene'`
   and a non-zero exit code.
8. `skate help`. Expected: the `run` entry says it plays the scene as the game does (physics, systems, scripts),
   fails when a script does not compile or throws, and lists `--track`.

## C. In the editor (not run by the agent: it needs the running GUI)

1. Open any project, then use the viewport's Create menu to add a Cube. Expected: the Inspector shows a Transform,
   a Mesh Renderer, a box collider and a Rigid Body whose type is Static.
2. Create a Sphere, set its Rigid Body type to Dynamic and move it 4 m above the cube (Transform position Y = 5).
   Press Play. Expected: the sphere falls and stops on the cube; the cube does not move.
3. Select any object and open Add Component. Expected: "Destructible" is listed under Physics, and adding it shows
   the Destructible inspector (mode, integrity, fracture picker).
