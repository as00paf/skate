# ANI-93: foot IK fades out when a CharacterBody3D runs, and running feet stay out of the ground

## Steps

1. Create a project from the **Parkour** template, press **Play**, and press **1**, then **Page Down** six times (station 1.7, stairs
   with 0.15 m steps).
2. Walk up with **W**. Expected: as before, each foot stands on its step.
3. Press **R** and run up with **W** and **Shift**. Expected: the feet follow the run clip, and no toe cuts into a step.
4. Stop on the stairs. Expected: the feet move onto their steps again within about 0.2 s.
5. Select **Runner** in the hierarchy while he runs. Expected: in **Foot IK**, **Speed** is about 8 and **Applied Weight** 0. Standing,
   they are 0 and 1.
6. Press **2**, then **Page Down** (station 2.2, a 35° ramp), and run up. Expected: the shoes stay on the ramp and tilt with it.
7. On the ramp let go of **Shift**, then press it again. Expected: the feet do not jump when he changes between walking and running.

## Pictures

Running at 8 m/s, 3 frames between pictures (4 on the 15° ramp). **Before**: foot IK stayed on at a run. **After**: commit 343e0a828,
foot IK fades out. **Now**: a faded foot that would be in the ground is lifted out of it and tilted.

- Flat: the same in all three. ![Flat](ANI-93/flat.jpg)
- Stairs, 0.15 m: the toe that cut into the step (after 3, 4) is above it (now 3, 4). ![Stairs](ANI-93/stairs.jpg)
- Ramp, 15°: the landing toe no longer sinks in (5, 6). ![15 degrees](ANI-93/slope.jpg)
- Ramp, 35°: the shoe that went into the ramp (after 6 to 8) stands on it. "Before" is a build with `activeBelowSpeed` at 100, which
  keeps foot IK on. ![35 degrees](ANI-93/steep.jpg)
