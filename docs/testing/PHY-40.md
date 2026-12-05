# PHY-40: Physics rate, backend and solver iterations in Project Settings (manual test)

You need a **new project** made from the **Feature Showcase** template, because the template adds the blue **solver tower** (`[Physics] Solver tower_0`..`_9`, ten stacked boxes at the back left of the Physics area). An older showcase project does not have it.

All three settings are under **Settings › Project Settings… › Physics** (main menu). Each change can be undone with Ctrl+Z, and **OK** or **Apply** saves it with the project.

## Solver iterations

1. Create a new Feature Showcase project and open `FeatureShowcase`. Use the legend to fly to the **Physics** area. The blue tower stands at the back left, next to the barrel.
2. Open **Project Settings › Physics**. **Solver iterations** shows **10**. Its tooltip explains the setting.
3. Press **Play**. After the drop, the blue tower stands, and so does the short orange stack. Stop.
4. Drag **Solver iterations** to **1** and release. Press **Play**: the blue tower sways and collapses within a few seconds. Stop.
5. Set it to **50** and press **Play**: the tower stands and is even steadier than at 10. Stop.
6. Press Ctrl+Z twice: the slider goes back to 1, then 10.
7. Pick **Simple** as the **Physics backend**. A grey note under the slider says Simple has no solver and ignores this setting. Set the backend back to **Bullet**.

## Physics backend

1. With the scene open (not playing), set **Physics backend** to **Simple**. You don't need to reopen anything: the open scene switches right away.
2. Press **Play**. Simple uses bounding spheres, so the boxes fall and roll like balls instead of stacking. Stop.
3. Pick **Jolt** and press **Play**. The boxes stack again and the blue tower stands (at 10 iterations). If Jolt cannot load, the yellow warning under the combo is the documented fallback to Bullet. Stop.
4. Change the backend while **Play** is running: nothing changes until you stop. After Stop, the scene runs on the new backend.
5. Set the backend back to **Bullet**.

## Physics rate (fixed timestep)

1. Set **Physics FPS** to **30 steps per second** and press **Play**. The boxes and the ball fall at the same speed as at 60, and their motion stays smooth because frames are interpolated between steps. Stop.
2. Set it to **120** and press **Play**: same motion. Stop.

## Saved with the project

1. Set **Solver iterations** to **25**, the backend to **Jolt** and the rate to **90**, then click **OK**. Save the project.
2. Close the project (**File › Close Project**) and open it again. **Project Settings › Physics** shows 25, Jolt and 90 steps per second.
3. Optional: export the game. The exported game runs on the same backend, rate and solver iterations: the tower stands at 25 and collapses if you exported with 1.
