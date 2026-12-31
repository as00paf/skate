# SMP-92: Racing, a HUD that can be read over anything

## Steps

Create a new project from the **Racing** template and press **Play**.

1. Look at the start. Expected: dark panels lie behind the lap and time block, the speed and the hint "Drive through the start line to
   start the clock".
2. Drive slowly under the start gate. Expected: the lap block stays readable over the pale banner.
3. Drive on along the buildings. Expected: every text stays readable over buildings, trees and cloud; the hint is "Next: the yellow
   gate" on a narrower panel.
4. Finish three laps. Expected: "Finished in ...!  Best lap ...  R to race again" fits its panel.
5. In the pause menu (**Esc**) choose **Language**: Français. Expected: the same, and every text fits its panel.

## Pictures

English left, French right: under the start gate, along the buildings, finished (the speed over cloud).

![HUD](SMP-92/hud.jpg)

## Run by the agent (2026-12-31)

Exported games in a window with `docs/testing/SMP-92.jsonl`, in both languages (set in the project, not in the pause menu). For the last
row the script of the test copies ended the race after 9 s, with made-up times; three whole laps were not driven. The hint's wide
panel was made 160 units narrower after the pictures, so that it does not touch the lap block. The buildings are those along the start
straight, not the town block across the track.
