# MyGame: notes for AI coding agents

MyGame is a game project for the Skate engine, created from the `empty` template. A Skate project is
data: scenes, assets and scripts. There is no Gradle build and no `src/` folder in it.

## Layout

| Path | What it is |
|---|---|
| `MyGame.skateproject` | Project settings (JSON): name, default scene, scene list, graphics and physics backend, target FPS, splash image, languages, input mappings. |
| `Scenes/*.scene` | Scenes (JSON). The editor writes them; the first one in `scenesPath` is not necessarily the default, `defaultScene` is. |
| `Assets/<Type>/` | Project assets in one folder per type: `Models`, `Animations`, `Textures`, `Materials`, `Sounds`, `Scripts`, `Shaders`, `Fonts`, `Data`, `Prefabs`, `Items`. |
| `Assets/strings.properties` | The game's translated strings (`key=value`, plus `strings_<lang>.properties`). |
| `Builds/` | Export output. Never edit or commit it. |

Asset references in project files are project-relative (`Assets/Textures/wall.png`) or engine references
(`engine:Models/cube.obj`, the engine's bundled defaults). Never write absolute paths into a scene or project file.

## Rules

- Do not edit `.scene`, `.prefab` or `.skateproject` files by hand while the Skate editor has the project open: the
  editor overwrites them on save. Close the project first, or make the change in the editor.
- Every `.meta` file belongs to its asset (it holds the asset's id). Move, rename or delete it together with the asset.
- Game logic lives in scripts under `Assets/Scripts/` (Kotlin `.kts`, TypeScript `.ts` or Lua `.lua`), attached to an
  entity with a `ScriptComponent`. The editor hot-reloads them in Play.

## Scripts

Each lifecycle function receives `ctx`:

```kotlin
onCreate { ctx -> ctx.log.info("hello ${ctx.entity.name}") }
onUpdate { ctx, dt -> ctx.entity.transform.position.x += dt }
```

| Member | Meaning |
|---|---|
| `ctx.entity` | The entity the script is on: `name`, `transform.position/rotation/scale`, `getComponent`, `hasComponent`. |
| `ctx.scene.find(name)` / `findAll(name)` | Other entities. |
| `ctx.input` | `action`, `isActionDown`, `wasActionPressed` read the project's input actions (Project Settings > Input), so keyboard and gamepad both work; `isKeyDown`, `isKeyPressed` read raw GLFW key codes (Space = 32). |
| `ctx.physics` | `gravity`, `raycast`. |
| `ctx.events` | `on`, `emit`: string-keyed events between scripts. |
| `ctx.time` | `deltaTime`, `fixedDeltaTime`, `elapsed`. |
| `ctx.random` | Seeded random: the same project seed replays the same values. |
| `ctx.log` | `info`, `warn`, `error` (the editor console). |
| `ctx.properties`, `ctx.state` | Inspector values; values kept across hot reloads. |

## Headless tools

The Skate CLI and MCP server work on this folder without opening a window. Use `skate` when you can run shell
commands; the MCP tools (server `skate`, configured in `.mcp.json` and `.vscode/mcp.json`) are for clients with no
shell.

```
skate validate .                 # checks the project file, every scene and the assets folder
skate run . --frames 120         # runs the default scene headless and prints engine stats
skate pack .                     # packs the assets into Builds/
skate ops --grep rigid body      # finds operations by words, instead of guessing an id
skate ops --area scene           # lists the operations of an area and their options
skate op entity.get . --scene Main --path Player
skate ai update .                # updates these AI files to the installed engine's
```

Run `skate validate .` after changing project files, and `skate op logs.list .` after a gameplay run: it must show
no errors. Try an edit with `--dry-run` first on a scene you have not inspected. When `skate validate .` warns that
the AI files are older than the engine, run `skate ai update .`; a file you changed is kept, and the new version is
written beside it as `<file>.new` for you to merge.

## Skills

Read the skill for your task before you start. Tools without skill support read the `SKILL.md` file directly.
Project-specific notes go in `GAME.md`, which the engine never writes.

| Skill | Read it when you work on |
|-------|--------------------------|
| [`skate-project`](.claude/skills/skate-project/SKILL.md) | Project settings, assets, imports, files, input actions and starting a new game |
| [`skate-scenes`](.claude/skills/skate-scenes/SKILL.md) | Building or changing scenes, entities, components, prefabs, lights, terrain, water, materials and the navigation bake |
| [`skate-scripting`](.claude/skills/skate-scripting/SKILL.md) | Writing or fixing scripts and their inspector properties |
| [`skate-operations`](.claude/skills/skate-operations/SKILL.md) | Finding the operation for a task and running operations from the shell or through MCP |
| [`skate-physics`](.claude/skills/skate-physics/SKILL.md) | Rigid bodies, colliders, joints, vehicles, fracture and physics settings |
| [`skate-game-ui`](.claude/skills/skate-game-ui/SKILL.md) | HUD, menus and other in-game UI |
| [`skate-animation`](.claude/skills/skate-animation/SKILL.md) | Animation clips, controllers, masks, root motion and IK |
| [`skate-audio`](.claude/skills/skate-audio/SKILL.md) | Sound sources, the mixer buses, reverb zones and sound imports |
| [`skate-ship`](.claude/skills/skate-ship/SKILL.md) | Exports, packing, Android builds, Steam and multiplayer settings |
| [`skate-testing`](.claude/skills/skate-testing/SKILL.md) | Checking that a change works, smoke runs and reading the logs |

## Agents

Claude Code (`.claude/agents/`) and GitHub Copilot (`.github/agents/`) can delegate work to these agents:

| Agent | Job |
|-------|-----|
| `skate-gameplay-programmer` | Game rules and behaviour in scripts: player and vehicle control, game modes, scoring, timers, AI opponents, saves, input actions. Delegate gameplay code to it. |
| `skate-level-designer` | Levels: terrain, track layout, obstacles, prefab placement, spawn points, checkpoints, lighting and environment, navigation bake. Delegate level building to it; it changes scenes only through operations. |
| `skate-ui-designer` | HUD, menus, pause menu, results screens, tutorial prompts, localization strings, gamepad navigation. Delegate game UI to it. |
| `skate-technical-artist` | Look and sound: materials, textures and import settings, shaders, post-processing, animation setup, audio buses and sources, performance budgets. Delegate visual and audio polish to it. |
| `skate-playtester` | Plays the game and reports what is broken or no fun, without fixing anything. Delegate a playtest or a check of finished work to it. |
| `skate-release-engineer` | Ships the game: exports for each target, Android APK and App Bundle, Steam settings, multiplayer server build, icons and splash. Delegate builds and releases to it. |
