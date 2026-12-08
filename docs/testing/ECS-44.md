# ECS-44 — Painted foliage density applies in the exported game: how to test

Foliage density masks (painted in the editor, saved beside the scene in `<scene>.foliage/`) are packed with the game,
but the game never told the foliage system which scene it runs, so it ignored them and drew full density everywhere.
The game now points it at its default scene before opening it.

You need a scene with a Foliage component whose density was painted (a mask file exists under
`Scenes/<scene>.scene.foliage/<object id>/0.png`). Mask painting in the editor is EDT-160; until it lands, a mask can come
from the automated test's set-up, or be any 8-bit grey PNG copied there (black = no plants).

1. In the editor, set that scene as the project's default scene and save.
2. Export the game the usual way (the project's Export window) and run the exported game.
3. **Expected:** the foliage patch is thin or empty where the mask is dark, as it should look in the editor. Before
   this change the whole patch was drawn at full density in the game.
4. Open the pause menu (Escape) and click **Restart**. **Expected:** the patch keeps the same painted density.

Automated check (packs a project, opens it as the game does, and checks a painted-out half stays empty):
`.\gradlew.bat :test --tests "com.pafoid.skate.game.GameFoliageMasksTest"`.
