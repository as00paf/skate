# CLI-61: operation gaps found by CrashBang

What changed: five fixes in operations, so the CLI and MCP get them alike. There is no new scene content: every step
is a command. In a checkout that has CLI-61, run `tools/herdr/build.sh dist` and open a terminal where `skate` is that
install (`bin/skate`, see docs/cli.md), then `skate sample --dir <folder>`. It prints the project folder, `<project>`.

1. **Material fields.** `skate op component.set <project> --scene FeatureShowcase --entity Floor --component
   RenderComponent --fields '{"material":{"baseColor":{"x":1,"y":0,"z":0,"w":1}}}'`. Expected: `"changed":true`. Open the project in the
   editor: the floor of the Feature Showcase is red.
2. **Engine material.** `skate op material.assign <project> --scene FeatureShowcase --entity Floor --kind load --path
   engine:Materials/rock.skmat`. Expected: `"changed":true`; the floor is grey rock in the editor.
3. **Scene paths.** `skate op project.setDefaultScene <project> --scene Scenes/FeatureShowcase.scene`. Expected: exit
   code 0 and a `changed` value (`false` when it is the default scene already), no "is not in the project".
4. **Test scenes.** `skate op project.setSceneTest <project> --scene Scenes/FeatureShowcase.scene --test true`, then
   open the `.skateproject` file in a text editor. Expected: `"testScenes"` holds `"Scenes/FeatureShowcase.scene"`, no
   drive letter. A project flagged before CLI-61 holds absolute paths, which no longer count: flag its test scenes again.
5. **Save slots.** Two scenarios that play a scene whose script calls `ctx.saves.save("slot1")` in `onCreate` and logs
   an error when `ctx.saves.exists("slot1")` is already true: `skate test <project>` passes both.

`material.save` without `path` on an object linked to an engine material now refuses, so it cannot overwrite the
engine's own file: give a `path` to save a copy in the project.
