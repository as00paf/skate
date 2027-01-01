# CLI-83: captures keep one graphics quality, or use the project's

Needs a display. In a folder with a Skate project:

1. `skate op scene.capture . --out Captures/a`
2. `skate op project.setGraphicsQuality . --quality LOW`
3. `skate op scene.capture . --out Captures/b`. Expected: the picture of step 1, whatever the project saved.
4. `skate op scene.capture . --out Captures/c --quality project`. Expected: jagged edges (no FXAA) and no bloom, the
   project's own quality.
5. `skate op scene.capture . --quality high`. Expected: refused, `'quality' must be medium or project, not 'high'`.

`scene.record`, `replay.export` and the `images` of a scenario (`"quality": "project"`) take the same option, and so do
the MCP tools. Steps 2 to 4 in one MCP session or batch give the same pictures: a setting changed in the session no
longer reaches a capture that did not ask for it.

## Automatic tests

`CaptureQualityTest` checks the settings each capture draws with, for a project that saved its own and for one changed in
the session. `SceneCaptureOpGpuTest` does it with the real renderer.
