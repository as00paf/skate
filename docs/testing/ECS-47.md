# ECS-47: a scene save survives the scene file being held open for a moment

Fixes the flaky Windows CI failure (master run 48137008230) where saving a scene failed with
`AccessDeniedException` because another process had the `.scene` file open while the save replaced it.

## What changed

`SceneWriter.writeAtomically` still writes `<scene>.tmp` and moves it over the scene file. When the move fails with
a file-system error (Windows sharing violation, access denied), it now waits and tries again: 20, 40, 80, 160 and
320 ms, so 6 tries in about 0.6 s. Only when the last try fails is the `.tmp` file deleted and the error reported
(the editor's usual "save failed" message). A missing temp file or any other I/O error fails at once, as before.

## Automated check

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.SceneWriterTest"`: holds the real scene file open
for 100 ms during a save and checks the save lands; checks the retry waits, the final error and the temp file cleanup.

## Manual check (optional, Windows)

1. Open a project in the editor and open a scene.
2. Move an object and save (Ctrl+S) several times in a row, quickly.
   - Expected: every save succeeds; no "save failed" message; no `<scene>.scene.tmp` file is left next to the scene.
3. Keep the `.scene` file open in a viewer that locks it for a long time (more than a second), then save.
   - Expected: the save fails with a clear message and no `.tmp` file is left behind; the old scene file is intact.
