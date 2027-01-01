# CLI-43: kit skill without a built-in pause menu, `.skate/` ignored, createUi result, hidden pause options

## New project stays clean after Play
1. `skate create Demo --dir <dir> --template falling-blocks` (or File > New Project in the editor).
2. `cd <dir>/Demo && git init && git add . && git commit -m init`.
3. `skate op project.play . --seconds 3` (or Play in the editor).
4. `git status`: clean. `.gitignore` lists `Builds/`, `Captures/` and `.skate/` (the play build is in `.skate/play/build`).
   An older project gets `.skate/` when its AI files are updated (`skate ai update .`).

## entity.createUi prints the new element
1. `skate op entity.createUi . --scene <Scene> --kind BUTTON --dry-run`: prints the path, e.g. `"Canvas/Button"`,
   not `null`. Without `--dry-run` the same path; `entity.rename --entity Canvas/Button ...` takes it.

## Hide a pause menu option row
1. `skate op project.setPauseMenuOptionShown . --option engine.frameRate --shown false`.
2. `game.settings.json` lists `engine.frameRate` in `hiddenOptions`; in the editor, Project Settings > Game > Pause menu
   options shows Frame rate unticked, and Play (Escape on a scene with a Pause Menu) has no Frame rate row.
3. Ticking the box in Project Settings is now one undoable step: Ctrl+Z puts it back.

## Kit skill
`.claude/skills/skate-game-ui/SKILL.md` of a new project says there is no built-in pause menu and names
Create > UI > Pause Menu / `entity.createUi --kind PAUSE_MENU` and both `project.setPauseMenu*Shown` ops.
