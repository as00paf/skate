# SMP-96: Racing, race against other cars

## Steps

Create a new project from the **Racing** template and press **Play**.

1. A menu asks **Time trial or race?** Choose **Time trial** (**Enter**, a click, or gamepad **A**). Expected: an empty road, as before; the clock
   starts at the start line.
2. Press **M** (gamepad **Back**) and choose **Race against 3 cars**. Expected: blue, green and white cars on a grid, you last; 3, 2, 1, GO!
3. Drive. Expected: your position and the order of the cars at the left. They do not wait for you.
4. Hold **R** for a second. Expected: you are back on the last gate; the others drive on.
5. Finish three laps (about 2:38 wins against three cars, 2:30 against five). Expected: "You won in ...!" or "You finished ... of ...", and a list
   with the times; cars still on the road are added when they finish.
6. Tap **R** (gamepad **Y**). Expected: everyone is back on the grid and the countdown runs again.

## Pictures

The choice, the grid (French) and the race.

![Choice](SMP-96/choice.jpg)
![Grid](SMP-96/grid.jpg)
![Race](SMP-96/race.jpg)

## Run by the agent (2027-01-01)

- **Scenarios:** all 13 of the template, on Bullet and on Jolt: ten time trials, `race`, `race-again`, `mode`.
- **`RacingRaceTest`** (Bullet): three whole laps with a computer driver in the player's car. Skill 1 wins against three cars in 2:29.6; skill 0.2
  comes last of six, and all six get a time.
- **Frame rate**, exported game, 1920 x 1080, no vsync, five other cars, 3 runs of 20 s on each engine from the end of the countdown: 99 % of
  the frames take at most 9.2 ms on Bullet and 9.9 ms on Jolt (16.7 ms is 60 fps). A few single frames take longer, most often one of 20 to 75 ms at GO.
- **In a window:** `SMP-96.jsonl` with a simulated gamepad, English and French. The result list was seen in a test copy that ends the race early, with made-up times.
- **Not run:** a real gamepad, a person driving a whole race.
