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

`ParkourFlowTest` is over its limits in three tests, which were measured with the slow run clip. His feet now move about
twice as fast against his body, so the first and last frames of a fade into the run move more. No limit was raised.

| Where | Measured | Limit |
|---|---|---|
| Step 0.30 m, Bullet | 9.1 to 10.6 cm in 3 of 10 strides | 9.0 |
| Step 0.35 m, Bullet | 9.7 and 11.8 cm in 2 of 10 strides | 9.0 |
| Step 0.30 m, far edge, Jolt | 9.4 to 9.8 cm in 3 of 10 strides | 9.0 |
| Wall run | pop 12.1, fade 12.1, end of a fade 12.1 cm | 9.1, 9.0, 7.6 |
| Vault in a run | end of a fade 12.3 cm | 9.0 |
| Jump in a run | end of a fade 6.4 cm | 5.0 |
| Slide | end of a fade 6.4 cm, head 7.7° | 4.0, 6.0° |
| Swing | pop 12.3 cm, head 24.6° | 11.6, 24.5° |
| Bars | end of a fade 6.4 cm, head 26.8° | 6.0, 26.1° |
| Ledge and ladder in a run | end of a fade 15.7 cm | 15.6 |
| Step in a run | end of a fade 5.5 cm | 5.0 |

A raised foot now sinks more gently: after a sudden 30 cm drop of the ground it is back in the clip's pose within 20 frames
instead of 10 (`FootIkSystemTest`).
