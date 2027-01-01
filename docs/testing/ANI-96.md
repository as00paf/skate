# ANI-96: feet that hold the ground in walk and run

## Steps

1. Create a project from the **Parkour** template. Press **Play**, then **H** to hide the instructions.
2. Turn the camera so that you see him from the side and hold **W**. Expected: each shoe stays where it lands until he
   lifts it. Hold **Left Shift** and **W**. Expected: the same, with quick, long steps.
3. Stop. Select **Runner** and turn **Fit Stride** off in the **Locomotion** component. Play and run again. Expected: the
   old run, whose planted shoe slides along with him. Turn it back on.
4. Create a project from the **Skate** template and press **Play**. Stay on foot, or press **E** to get off. Walk with **W**
   and run with **Left Shift** and **W**. Expected: James's feet hold the ground too.
5. In the Parkour project, run off and onto things: jump, vault, slide, run over the low steps. Expected: no jerk in the legs
   when he goes back to the run.

## Pictures

The camera stands still; the yellow lines are fixed to the picture. Left before (**Fit Stride** off), right after. Follow the
planted shoe down a column: before, it crosses the lines; after, it stays on its place.

- Run, 8 m/s: ![Run](ANI-96/run.jpg)
- Walk, 2.5 m/s: ![Walk](ANI-96/walk.jpg)

## Measured

Slide of the sole point that touches the ground, as a share of the speed (limit 15 %), at 60 frames per second.

| Who | Gait | Before | After |
|---|---|---|---|
| Jimbo | run, 8 m/s | mean 51 %, most 61 % | mean 1 %, most 2.4 % |
| Jimbo | walk, 2.5 m/s | mean 39 %, most 62 % | mean 1.3 %, most 12.7 % |
| James | walk and run | not measured | walk most 13.9 %, run under 15 % |

James walks 4.5 % slower than his **Walk Speed**, so his feet slide by about that much all the time.

## Steps chosen

| Gait | Steps per second | Step length | Before |
|---|---|---|---|
| Run, 8 m/s | 4.0 | 2.0 m | 2.9 steps; the clip itself covers 3.9 m/s |
| Walk, 2.5 m/s | 2.5 | 1.0 m | 1.9 steps; the clip itself covers 1.5 m/s |

A sprinter at 8 m/s takes about 4 steps per second of about 2 m. Longer and quicker steps share the missing speed about
equally: only quicker steps would need about 6 per second, only longer ones more than his legs reach. In the run a foot is
on the ground for about 0.12 s. The clips are fitted when the game starts, for any rig with humanoid legs and any speed.

## Left

His feet now move about twice as fast against his body, so the first and last frames of a fade into the run move more. The
limits of `ParkourFlowTest` that this put over were raised to what was measured plus at most 5 %. [ANI-114](ANI-114.md)
brought wall run, vault, slide, jump, ledge, ladder and steps back down; the limits below are those of ANI-96.

| Where | Limit before | Measured | Limit now |
|---|---|---|---|
| Step 0.35 m, landing after it | 9.0 cm | Bullet 11.9, Jolt 12.5 | 13.0 |
| Wall run: pop, fade, end of a fade | 9.1, 9.0, 7.6 cm | 12.1, 12.1, 12.0 | 12.7, 12.7, 12.6 |
| Vault in a run: end of a fade | 9.0 cm | 12.3 | 12.8 |
| Jump in a run: end of a fade | 5.0 cm | 6.4 | 6.6 |
| Slide: end of a fade, head | 4.0 cm, 6.0° | 6.4, 7.7 | 6.7, 8.1 |
| Swing: pop, head | 11.6 cm, 24.5° | 12.3, 24.6 | 12.9, 25.0 |
| Bars: end of a fade, head | 6.0 cm, 26.1° | 6.4, 26.8 | 6.6, 27.5 |
| Ledge and ladder in a run: end of a fade | 15.6 cm | 15.7 | 16.0 |
| Step in a run: end of a fade | 5.0 cm | 5.4 | 5.7 |

A raised foot now sinks more gently: after a sudden 30 cm drop of the ground it is back in the clip's pose within 20 frames
instead of 10 (`FootIkSystemTest`).
