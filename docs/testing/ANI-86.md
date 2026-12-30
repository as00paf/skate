# ANI-86: the hands stay on the monkey bars

## What changed

- On the monkey bars his hands stay on the bar, still and moving, and his body swings below them. Before, his body swung
  about the hips and the hands came off the bar by up to 27 cm.
- The swing bar has the same fix: his hands are within 3.3 cm of the bar (it was up to 40 cm).

## Steps

Create a new project from the **Parkour** template. To start at the bars, select **Runner** and set its position to
X 0, Y 0.05, Z -192. Press **Play**, then **H** to hide the instructions.

1. Press **Space** without moving.
   - Expected: he catches the bars above him with both hands.
2. Press nothing for 5 seconds.
   - Expected: his body swings forward and back. Both hands stay in one place on the bars.
3. Hold **W** for a second, then let go.
   - Expected: he moves along the bars with his hands on them, then hangs in one place again. The hands slide along the
     bars; they do not reach one after the other.
4. Hold **S** for half a second.
   - Expected: he turns round at once and goes back, hands on the bars.
5. Press **Left Ctrl**.
   - Expected: he lets go and falls.
6. Stop, set the Runner's Z to -202, press **Play**. Hold **Shift** + **W** and press **Space** just before the swing bar.
   - Expected: he hangs from the bar by both hands all through the swing.

In play the camera comes close to him under the bars, and his hands can be above the view. This is not new.

## Shots

- [Monkey bars](ANI-86/bars.jpg): holding (60 to 140), moving (210 to 250), going back (425). The number is the frame.
- [Swing bar](ANI-86/swing.jpg): before above, after below.
- [In the editor's window](ANI-86/window.jpg): one second apart, holding, then moving, then holding.

## Automated

- `ParkourClimbPoseTest`, the real scene: on the monkey bars each hand stays within 5 cm of its place on the bar while
  he holds, moves, turns back and holds again; on the swing bar within 5 cm of the bar. Left out: the first 0.3 s after
  the catch, and the two frames in which he turns round and the hands change sides.

## Not run by the agent

- A gamepad, and a hand-played run.
- The Feature Showcase Walker on a bar: he has no hand targets, so his hands follow the clip only.
