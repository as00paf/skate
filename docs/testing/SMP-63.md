# SMP-63: the Racing car drives with weight

The car of the **Racing** template is tuned, has driver assists, and its tyres follow the ground's surface.

1. Create a new project from the **Racing** template (an older project keeps its old car), open the scene `Racing` and
   press Play.
2. Hold W down the start straight. The car pulls away with a short chirp of the rear tyres and reaches 80 to 90 km/h
   before the corner.
3. Lift and press S before the corner, then hold D. The car turns in at once, its body leans to the outside, and it
   stays on its wheels. Try the corner too fast: it runs wide, it does not roll over.
4. At speed on the straight, hold D, then A: the car changes direction without spinning.
5. Miss a corner after a long straight and drive into the gravel: the car slows down quickly and turns badly. The brown
   and green strips beside the track slow it less.
6. Drive a clean lap: 17 to 20 s is fast.
7. Optional: set the project's physics backend to Jolt and drive again. It feels the same, with a little less lean.

Automated: `RacingCarFiguresTest` and `RacingTemplateTest` (three laps at racing pace), both on Bullet and on Jolt.
