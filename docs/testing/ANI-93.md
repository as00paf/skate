# ANI-93: foot IK fades out when a CharacterBody3D runs

## Steps

1. Create a project from the **Parkour** template, press **Play**, and press **1**, then **Page Down** six times (station 1.7, stairs
   with 0.15 m steps).
2. Walk up with **W**. Expected: as before, each foot stands on its step.
3. Press **R** and run up with **W** and **Shift**. Expected: the feet follow the run clip and no longer hover above the steps.
4. Stop on the stairs. Expected: the feet move onto their steps again within about 0.2 s.
5. Select **Runner** in the hierarchy while he runs. Expected: in **Foot IK**, **Speed** is about 8 and **Applied Weight** 0. Standing,
   they are 0 and 1.

## Pictures

Running at 8 m/s, 3 frames between pictures (4 on the 15° ramp).

- Flat: the same before and after. ![Flat](ANI-93/flat.jpg)
- Stairs, 0.15 m: before, the feet hover; after, they are nearer to the steps, but a toe cuts into the next one (3, 4).
  ![Stairs](ANI-93/stairs.jpg)
- Ramp, 15°: before, the feet hover a little; after, the landing toe sinks in a little (5, 6). ![15 degrees](ANI-93/slope.jpg)
- Ramp, 35°: after, the front shoe goes into the ramp (6 to 8), because nothing lifts it while he runs. "Before" is today's build with
  `activeBelowSpeed` at 100, which keeps foot IK on. ![35 degrees](ANI-93/steep.jpg)
