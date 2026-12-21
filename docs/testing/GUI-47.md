# GUI-47: the Pause Menu's text ships with the engine

**Cause.** `ProjectExporter` read the engine's game string tables from `assets/Data/strings/game` relative to the
working directory. The editor runs in the engine's folder, so it found them; the installed `skate` (and `skate-mcp`)
runs in the game's folder, so `project.play` and `skate export` packed only the project's `strings.properties`, and the
Pause Menu (and every other engine key: on-screen keyboard, inventory, binding names) showed `!!pause.title!!`. The
exporter now reads them from the engine's install (`EngineRoot`), like `AssetsPacker` already did.

Nothing to add to a project: the `pause.*` and `frameRate.*` keys are the engine's, in English and French. A game may
still replace any of them in its `Assets/strings.properties`.

## Steps (installed CLI, with this branch installed)

1. In an empty folder: `skate create Pm --no-ai-files`, then
   `skate op entity.createUi Pm --scene MainScene --kind PAUSE_MENU`.
2. Write `pause.jsonl` holding `{"t": 2, "action": "ui.pause", "tap": true}`.
3. **Run from the project's folder or any folder other than the engine's** (this was the bug):
   `skate op project.play Pm --seconds 5 --input pause.jsonl --shotEvery 4`.
   - The result's `warnings` is empty (before: `Missing string key: pause.title (locale en)` and eight more).
   - `shot-4s.png` shows *Paused*, Resume, Restart, Save, Load, *Language: English*, *Frame rate: Game default*,
     Quit, Volume.
4. `skate op project.setLanguages Pm --languages en,fr --startup fr`, then play again as in step 3: *Pause*, Reprendre,
   Recommencer, Sauver, Charger, *Langue : Français*, *Images/s : Par défaut*, Quitter, Volume.
5. Frame rate row: it is the engine's player option (every game has it). Put `"engine.frameRate"` in `hiddenOptions`
   of `Pm/game.settings.json` (or Project Settings > Game > Pause menu options in the editor) and play again: the row
   is gone and the panel is one row shorter.
6. Editor: open `Pm`, Play, press Esc: same text as step 3 (the editor always found the tables; unchanged).

## A game button in the open menu

`PauseMenuGameButtonTest` adds a *TitleButton* to the menu's `Panel` with a Lua `ui.clicked` handler, opens the menu,
clicks it, then Resume. The click leaves the menu open and reaches the script exactly once. On master the scripts are
frozen with the game, so the handler runs on the first frame after Resume (documented in the kit's `skate-game-ui`);
with SCR-49 (agents/scripting) the scripting system runs while paused and the same test expects the handler before
Resume.

## Run by the agent

- Steps 1-4 with the installed build (head `a627fca20`), started with its working directory set to the install
  folder, which resolves the same tables `EngineRoot` now gives: English and French screenshots as above, no
  warnings. Before that, from the project's folder: the nine missing-key warnings.
- Not run by the agent: step 5 and 6 by eye, and a gamepad.
