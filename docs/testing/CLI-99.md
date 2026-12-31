# CLI-99: a reused session runs every scene as it is now

In one MCP or batch session, a run read the scenes other than its start scene from disk once. Edits made to them later
were missed when a script entered them with `ctx.scene.load`, saved or not. Now every run takes each open scene from the
session, unsaved edits included: `scene.run` (also with `clients`), `skate test`, captures, recordings and replay videos.

## Automatic tests

`VisitedScenesRunTest` (`SceneRun_LevelEditedSinceTheLastRun_EntersTheEditedLevel`) runs a scene that loads a second
one, edits the second scene without saving, saves it and undoes the edit; each run sees the current state. The same code
serves captures and replay videos, which need the GPU: `VisitedScenesCaptureGpuTest`, `ReplayExportOpGpuTest`.
