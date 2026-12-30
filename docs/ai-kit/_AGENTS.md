# MyGame: notes for AI coding agents

MyGame is a game project for the Skate engine, created from the `empty` template. A Skate project is
data: scenes, assets and scripts. There is no Gradle build and no `src/` folder: you build the game with the `skate`
command line (or its MCP server), and the game logic is scripts.

## Layout

| Path | What it is |
|---|---|
| `MyGame.skateproject` | Project settings (JSON): name, default scene, scene list, graphics and physics backend, target FPS, splash, languages, input, collision layers. |
| `Scenes/*.scene` | Scenes (JSON). The game starts in `defaultScene`, not in the first scene of the list. |
| `Assets/<Type>/` | Assets in one folder per type: `Models`, `Animations`, `Textures`, `Materials`, `Sounds`, `Scripts`, `Shaders`, `Fonts`, `Data`, `Prefabs`, `Items`. |
| `Assets/Data/input.actions.json` | The game's input actions (jump, move, pause), read by scripts by id. |
| `Assets/strings.properties` | The game's text (`key=value`); `strings_<lang>.properties` per extra language. |
| `Builds/`, `Captures/` | Export output and screenshots. Never edit or commit them. |
| `.skate/` | Engine caches, play builds and the user's own editor cameras and favorites (`.skate/user`). `.skate/cache/import` holds cooked models, textures and fonts, reused by the editor and export. Never edit or commit it; deleting `.skate/cache` (with the editor closed) is safe. `skate cache stats .` shows the import cache's size, `skate cache clear .` empties it. |
| `GAME.md` | Your notes on this game (design, decisions, open problems). Yours: the engine never writes it. |

Asset references are project-relative (`Assets/Textures/wall.png`) or engine references (`engine:Models/cube.obj`,
the engine's bundled defaults). Never write an absolute path into a project file.

## Rules

1. **Change project data through operations, not by hand.** Scenes, prefabs and the `.skateproject` file have ids,
   references and defaults that operations keep consistent; the editor also overwrites hand edits while it has the
   project open. Scripts, strings and other text assets you may edit as files.
2. **Inspect before you edit.** `scene.entities` and `entity.get` show what is there in the exact form the edit
   operations take. Try an edit on a scene you have not inspected with `--dry-run` first.
3. **Never guess an operation or an option.** Look it up (`skate ops --grep <words>`, `skate ops --area <area>`, or the skill's
   `references/operations.md`). An unknown option is an error, not a no-op.
4. **Every `.meta` file belongs to its asset** (it holds the asset's id). Move or rename assets with `file.move` and
   `file.rename`, which keep the id; never move an asset without its `.meta`.
5. **Input goes through actions**, never raw keys, so keyboard and gamepad both work and players can rebind.
6. **Every text the player sees is a string key** in `Assets/strings.properties` (and each language file).
7. **Check your work** (next section) before you say it is done.

## How to work

Use `skate` in a shell when you have one; use the MCP tools (server `skate`, in `.mcp.json` and `.vscode/mcp.json`)
when you do not. Both run the same operations: `entity.create` is `skate op entity.create` and the MCP tool
`entity_create`.

```
skate ops --area entity                     # the operations of an area, with their options
skate ops --grep light                      # find an operation by words (MCP: operations_search)
skate op scene.entities . --scene MainScene # what is in a scene
skate op entity.get . --scene MainScene --path Player
skate op entity.transform . --scene MainScene --entity Player --position 0,1,0 --dry-run
skate batch . build-level.jsonl             # many operations in one session, saved at the end
skate validate .                            # project file, every scene, the assets folder
skate run . --scene MainScene --frames 300  # play a scene headless (physics, systems, scripts)
skate ai update .                           # update these AI files to the installed engine's
```

`skate op` saves the changed scenes and the project file when the operation succeeds. In MCP, edits stay in memory
until you call `save` (`undo` and `redo` work until then). When `skate validate .` warns that the AI files are older
than the engine, run `skate ai update .`: a file you changed is kept, with the new version beside it as `<file>.new`
to merge.

**Done means checked.** After a change:

1. `skate validate .` reports no errors.
2. Every scene you changed loads and steps: run it and read its log in the same session (`logs.list` sees only
   the session it runs in, so a separate `skate op logs.list .` shows nothing of an earlier `skate run`):

   ```
   {"op": "scene.run", "args": {"scene": "MainScene", "frames": 120}}
   {"op": "logs.list", "args": {"limit": 200}}
   ```

   Save these lines as `check.jsonl`, run `skate batch . check.jsonl`, and fix every `ERROR` entry.
3. A headless run plays the scene as the game does (physics, gameplay systems and scripts; a script that throws
   fails it), with no window and no sound. `--track Ball` reports where an entity ends up and `--input` plays the
   project's input actions (`skate-testing`). It proves the scene loads and plays, not that the game feels right:
   say which gameplay you could not check, so a person tries it in the editor's Play.
4. Write what you learned about the game in `GAME.md`.

A new game: read `skate-project` first (its "New game" section), then `skate-scenes` and `skate-scripting`.

## Skills

Read the skill for your task before you start. Tools without skill support read the `SKILL.md` file directly.

| Skill | Read it when you work on |
|-------|--------------------------|
| [`skate-project`](.claude/skills/skate-project/SKILL.md) | Project settings, assets, imports, files, input actions and starting a new game |
| [`skate-scenes`](.claude/skills/skate-scenes/SKILL.md) | Building or changing scenes, entities, components, prefabs, lights, terrain, water, materials and the navigation bake |
| [`skate-scripting`](.claude/skills/skate-scripting/SKILL.md) | Writing or fixing scripts and their inspector properties |
| [`skate-operations`](.claude/skills/skate-operations/SKILL.md) | Finding the operation for a task and running operations from the shell or through MCP |
| [`skate-physics`](.claude/skills/skate-physics/SKILL.md) | Rigid bodies, colliders, joints, vehicles, fracture and physics settings |
| [`skate-game-ui`](.claude/skills/skate-game-ui/SKILL.md) | HUD, menus, strings and other in-game UI |
| [`skate-animation`](.claude/skills/skate-animation/SKILL.md) | Animation clips, controllers, masks, root motion and IK |
| [`skate-audio`](.claude/skills/skate-audio/SKILL.md) | Sound sources, music, the mixer buses, reverb zones and sound imports |
| [`skate-ship`](.claude/skills/skate-ship/SKILL.md) | Exports, packing, Android builds and Steam settings |
| [`skate-online`](.claude/skills/skate-online/SKILL.md) | Multiplayer, ctx.net, ctx.leaderboards, join codes and boards |
| [`skate-testing`](.claude/skills/skate-testing/SKILL.md) | Checking that a change works, smoke runs, seeing what the player sees, game tests and reading the logs |

## Agents

Claude Code (`.claude/agents/`) and GitHub Copilot (`.github/agents/`) can delegate work to these agents.
Only one session at a time may edit the project (an agent, a shell or the editor): every save writes all the
scenes the session has open, so two at once overwrite each other, even in different scenes. When you delegate,
give one agent the edit turn at a time; the others inspect, run and validate. The agents:

| Agent | Job |
|-------|-----|
| `skate-gameplay-programmer` | Game rules and behaviour in scripts: player and vehicle control, game modes, scoring, timers, AI opponents, saves, input actions. Delegate gameplay code to it. |
| `skate-level-designer` | Levels: terrain, track layout, obstacles, prefab placement, spawn points, checkpoints, lighting and environment, navigation bake. Delegate level building to it; it changes scenes only through operations. |
| `skate-ui-designer` | HUD, menus, pause menu, results screens, tutorial prompts, localization strings, gamepad navigation. Delegate game UI to it. |
| `skate-technical-artist` | Look and sound: materials, textures and import settings, shaders, post-processing, animation setup, audio buses and sources, performance budgets. Delegate visual and audio polish to it. |
| `skate-playtester` | Plays the game and reports what is broken or no fun, without fixing anything. Delegate a playtest or a check of finished work to it. |
| `skate-release-engineer` | Ships the game: exports for each target, Android APK and App Bundle, Steam settings, multiplayer server build, icons and splash. Delegate builds and releases to it. |
