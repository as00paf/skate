# ANI-37 test steps (Animation LOD settings in the editor)

Each Animator now has an **Animation LOD** section in the inspector. Near the camera an object animates every frame.
Between the near and far distances it updates at the mid rate (Hz), beyond the far distance at the far rate, and while
off-screen at the off-screen rate. 0 Hz means every frame. The settings are saved with the scene.

Scene: **Feature Showcase**, Animation area, object **`[Animation] LOD (back away: choppier)`**: the walking
character at the right end of the row. It has a short-range LOD: near 4 m, far 8 m, mid 8 Hz, far 2 Hz,
off-screen 1 Hz.

1. Create or open the Feature Showcase project and open the Feature Showcase scene.
2. Select `[Animation] LOD (back away: choppier)`. In the Animator component, open **Animation LOD**.
   - Check: Enabled is ticked and the values read near 4, far 8, mid rate 8, far rate 2, off-screen rate 1.
   - Check: every row has a tooltip (hover the label). Switch the editor language to French: the labels are
     translated ("LOD d'animation", "Distance proche (m)", ...).
3. Press **Play** and fly the camera to the Animation area, within about 3 m of the LOD character.
   - Check: it walks as smoothly as its neighbours.
4. Fly back so it is about 5–7 m away.
   - Check: its walk turns visibly choppy (about 8 poses a second), while the other characters stay smooth.
5. Fly back past about 10 m.
   - Check: it moves in jumps about twice a second, and it does not fall behind: it stays in step with the walk cycle
     it would have had.
6. Stop Play. In **Animation LOD**, untick **Enabled**, press Play and repeat step 5.
   - Check: it walks smoothly at any distance. The distance and rate rows are greyed out while it is disabled.
7. Stop Play. Tick **Enabled** again and drag **Near distance** to 20. Release the mouse.
   - Check: **Edit > Undo** puts it back to 4 in one step (one undo per drag, not one per frame).
   - Drag **Far distance** below the near distance and release: it snaps to the near distance.
8. Save the scene, close and reopen it (or reopen the project).
   - Check: the LOD values you set are still there.

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.AnimationLodTest" --tests
"com.pafoid.skate.engine.ecs.systems.AnimationSystemLodTest" --tests
"com.pafoid.skate.editor.commands.objects.SetAnimatorLodCommandTest" --tests
"com.pafoid.skate.game.samples.FeatureShowcaseSmokeTest"`.
