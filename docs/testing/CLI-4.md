# CLI-4: the CLI loads game components (SkateStateComponent)

Before this fix, the CLI and the MCP server never registered the game's components. A fresh `skate` process could not
read a scene with a skater in it and failed with
`Serializer for subclass 'SkateStateComponent' is not found in the polymorphic scope of 'Component'`. Every headless
session (`skate` commands and the MCP server's `project_open` and `project_create`) now registers them first, as the
editor and the player do at startup.

`skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root (see
`docs/testing/TLG-70.md`). Use a scratch folder for `<tmp>`. Each `skate` command is a new process, so each one starts
with no game registered, the same as the failing case.

## Feature Showcase (scene `FeatureShowcase`)

1. `skate sample --dir <tmp>` creates `<tmp>/FeatureShowcase`.
2. `skate validate <tmp>/FeatureShowcase` prints no `not valid` / `Serializer for subclass` error and exits 0.
3. `skate pack <tmp>/FeatureShowcase` prints `{"pack":".../Builds/game.bin",...}` and exits 0.
   `<tmp>/FeatureShowcase/Builds/game.bin` exists.
4. `skate run <tmp>/FeatureShowcase --scene FeatureShowcase --frames 5` prints engine stats and exits 0, with no
   missing-serializer error in the log.

## Skate game (scene `MainScene`)

5. `skate create Skate --dir <tmp> --template skate-game` prints the new `projectFile`.
6. `skate pack <folder of that projectFile>` exits 0 and writes `Builds/game.bin`, with no missing-serializer error.

## A project saved by the editor

7. Open any project with a skater (for example the Feature Showcase from step 1) in the editor, save it, and close
   the editor. Then `skate pack <that project>` exits 0, as in step 3.

## MCP

With the MCP server running (`docs/testing/TLG-70.md`), `project_open` on `<tmp>/FeatureShowcase` succeeds (before
the fix it failed with the same missing-serializer error), and `project_pack` returns the pack path.

Automated: `GameComponentsCliTest` (tools:cli) unregisters the game's components, as in a fresh process, and checks
three things through the CLI loader: a `SkateStateComponent` with a non-default value (Goofy stance) survives a save
and load, the showcase sample packs and keeps its skater's components, and the skate-game `MainScene` packs.
