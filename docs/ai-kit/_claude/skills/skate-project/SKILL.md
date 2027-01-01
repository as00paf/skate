---
name: skate-project
description: "Work on MyGame, a Skate engine game project. Covers the project layout, settings, assets and their .meta files, free assets from the stores, asset references, strings and input actions. Use for project settings, assets, imports, files, input actions and starting a new game. Not for scene content (skate-scenes) or exports (skate-ship)."
---

# Skate project: MyGame

A Skate project is a folder: the `MyGame.skateproject` settings file, `Scenes/`, and `Assets/` with one
folder per asset type. `AGENTS.md` at the project root has the layout table and the rules; this skill is how to
change the project itself: settings, assets, text and input.

## Concepts

- **Settings** live in the `.skateproject` file. Change them with the `project.set*` operations (one per setting),
  never by editing the JSON. `project.info` shows the name, the scenes and any missing asset references.
- **Assets** are files under `Assets/<Type>/`. Each has a `.meta` sidecar holding its id (GUID) and import
  settings. Scenes refer to assets by path and id; `file.move` and `file.rename` keep the id, a plain `mv` breaks
  every reference to the asset.
- **Import settings** (texture sRGB, model scale, sound streaming, font size) are `.meta` keys, changed with
  `asset.setTextureImport`, `asset.setModelImport`, `asset.setSoundImport` and `asset.setFontImport`. Each
  takes only the keys to change and reimports the asset.
- **Engine references** (`engine:Models/cube.obj`) point at the engine's bundled defaults. To change one for this
  game only, copy it into the project with `asset.copyEngineAsset`: the project copy then overrides it.
- **Data files** (JSON configs, items, AI profiles) are written with `asset.saveConfigFile`, which validates them
  as the editor's inspector does.
- **Strings**: every text the player sees is a key in `Assets/strings.properties` (`hud.score=Score: %s`, where `%s` is filled by the script), with
  the same keys in `strings_<lang>.properties` for each other language. Scripts and UI show keys, never raw text.
  These are plain text files: edit them directly, and keep every language file in step.
- **Input actions** live in `Assets/Data/input.actions.json`: each action has an id (`game.jump`), a kind
  (`button` or `axis`) and default bindings. Scripts read actions by id; players rebind them. Change the set with
  `input.editProjectActions`, which takes the **whole** set, so read the file first and send it back changed.
- **Random seed**: `project.setRandomSeed` fixes the seed of every random stream scripts use, so a run repeats.
- **Display**: `project.setDisplay --fullscreen true --vsync true` decides whether the exported game opens
  fullscreen or windowed and waits for vsync; `project.setDisplayAspect` how it fills the screen (skate-ship).

## New game

1. Create the project from the closest template (table in `references/templates.md`); `empty` when none fits:
   `skate create MyGame --template empty --ai-files --vcs`.
2. Write the concept in `GAME.md`: the goal, the controls (as actions), the win and lose rules, the scenes.
3. Define the input actions (worked example below), then the strings for the HUD and menus.
4. Build the first playable scene (`skate-scenes`) and its game logic (`skate-scripting`): one goal, one way to
   win, one way to lose. Then validate (`AGENTS.md`, "How to work") and commit.
5. Grow it scene by scene; commit after each working step.

## Worked example: a jump action and a move axis

Read the current set, then send it back with the new actions:

```
cat Assets/Data/input.actions.json
skate op input.editProjectActions . --actions '{"version": 1, "actions": [
  {"id": "game.jump", "name": "Jump", "kind": "button",
   "defaults": [{"type": "key", "key": "space"}, {"type": "pad", "button": "a"}]},
  {"id": "game.move_x", "name": "Move sideways", "kind": "axis",
   "defaults": [{"type": "key", "key": "d"}, {"type": "key", "key": "a", "scale": -1}, {"type": "axis", "axis": "left_x"}]}
]}'
```

The operation takes names and writes them to the file as numbers; editing the file by hand takes numbers only. Gamepad
buttons: `a` 0, `b` 1, `x` 2, `y` 3, `lb` 4, `rb` 5, `back` 6, `start` 7, `ls` 8 and `rs` 9 (stick clicks), `dpad_up` 10,
`dpad_right` 11, `dpad_down` 12, `dpad_left` 13, `guide` 14. Axes: `left_x` 0, `left_y` 1, `right_x` 2, `right_y` 3, `lt` 4,
`rt` 5. Keys: `space`, `a`, `left_shift`, `up`, `f1` or a GLFW key code. A script reads the actions with
`ctx.input.wasActionPressed("game.jump")` and `ctx.input.action("game.move_x")` (a value from -1 to 1).

Then the text, in every language file:

```
# Assets/strings.properties
hud.jump_hint=Press Jump to leap
# Assets/strings_fr.properties
hud.jump_hint=Appuie sur Saut pour bondir
```

Then a setting, and the check:

```
skate op project.setDefaultScene . --scene MainScene
skate op project.setRandomSeed . --seed 12345
skate validate .
```

The project opens only the scenes in its scene list (`scenesPath`). `scene.create`, `scene.rename` and `scene.delete`
keep it in step; never edit the project file for it. `skate validate` warns about a scene file left out of the list:
add it with `skate op project.addScene . --scene Level2`, or delete it.

A scene is saved to the file it was opened from, in any folder. When two open scenes have the same name, `--scene` takes
the file instead: `--scene Extra/Race.scene` (`scene.list` shows each scene's `file`). `scene.create` and `scene.rename`
never replace an existing file; `scene.saveAs` does only with `--overwrite`. `scene.duplicateAsTest` opens its copy
`<name>_Test`, so the next lines of the same batch can edit it with `"scene": "<name>_Test"`.

## Moving and importing assets

```
skate op file.create . --path Assets/Textures/Level1 --directory
skate op file.move . --path Assets/Textures/wall.png --targetDir Assets/Textures/Level1
skate op asset.setTextureImport . --path Assets/Textures/Level1/wall.png --settings '{"texture.srgb": true}'
```

Put a new asset file in the folder of its type (`Assets/Textures/`, `Assets/Sounds/`...), refer to it by its
project-relative path, and run `skate validate .`: a missing reference shows up as a warning.

## Free assets from the stores

The editor's Asset Store window and these operations offer the same stores: Poly Haven (`polyhaven`: models, texture sets),
ambientCG (`ambientcg`: texture sets), Kenney (`kenney`) and Quaternius (`quaternius`) for model packs, NVIDIA SimReady
(`simready`: models, needs Blender) and Fontsource (`fontsource`: fonts). None needs an account. Search, look at the
license and the variants, then download:

```
skate op asset.searchStores . --text "wooden table" --kind model
skate op asset.getStoreAsset . --store polyhaven --id WoodenTable_01
skate op asset.downloadStoreAsset . --store polyhaven --id WoodenTable_01 --variant gltf-1k
```

- Each result shows its license, authors and page. `"clear": false` means the license is not clear: the download is refused,
  so read the page or pick another asset.
- The download imports the files under `Assets/` and records the credit in `.skate/attribution.json`: commit that file.
  `"creditRequired": true` means the game must name the author.
- Kenney and Quaternius packs are downloaded by hand: ask the user to get the zip from the result's `page`, then pass its
  path as `--file`.

## Common mistakes

- Editing the `.skateproject` JSON by hand: the editor overwrites it, and a typo breaks the project. Use the
  `project.set*` operation.
- Moving an asset with `mv` or the file explorer: its `.meta` stays behind and scenes lose the reference. Use
  `file.move`.
- Sending `input.editProjectActions` only the new action: it replaces the whole set, so the old actions vanish.
- Reading raw keys (`ctx.input.isKeyDown`) in game logic: the gamepad and rebinding stop working. Use actions.
- Writing text the player sees in a script or a scene: put it in the strings files, in every language.
- An absolute path (`C:/Users/...`) in any project file: the game breaks on every other machine.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
- [`references/templates.md`](references/templates.md): Project templates
