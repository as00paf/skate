# ANI-77: he grips the pole

## What changed

- **Pole climb:** the ladder clip poses his body, and IK places his hands and feet on the pole. He reaches up with one hand
  while the other holds, and his feet clamp the pole from both sides and draw up together. He is still when he holds, and
  goes backward when he climbs down. Before, he kept his jump pose and his arms and legs stuck out.
- **Pole slide:** one held pose, both hands around the pole, legs wrapped behind it, a small sway, head down.
- His fingers close around the pole.
- He moves onto the pole in 0.2 s (he jumped there in one frame), and the slide takes 0.2 s to reach its full speed.
- **Slower climb:** the clip sets the pace, as on the ladder: 0.6 m/s (it was 0.9 m/s).
- The Feature Showcase's Walker has no pole to climb, so nothing changes there.

## Steps

Create a new project from the **Parkour** template. Select **Runner** and set its position to X 0, Y 0.05, Z -178. Press
**Play**, then **H** to hide the instructions.

1. Hold **W** to the pole and press **Space** close to it. Keep holding **W** for two seconds.
   - Expected: he takes the pole with both hands and climbs hand over hand. A hand stays in place on the pole until it
     reaches up. His knees and feet are on both sides of the pole.
2. Let go of every key.
   - Expected: he stops at once and stays still, both hands on the pole.
3. Hold **S** for a second, then let go.
   - Expected: he climbs down, like the climb played backward, then stays still.
4. Climb up again with **W**, then hold **Left Ctrl**.
   - Expected: his legs wrap around the pole, he looks down and slides to the ground, hands on the pole. He lands crouched,
     as **Left Ctrl** is held.
5. Climb up again and press **Space**.
   - Expected: he leaps off, away from the pole.

## Pictures

The number is the frame, 60 a second: catch (14, 20), climbing up (52 to 88), holding (150), climbing down (190), sliding
(445 on).

- [Side](ANI-77/side.jpg), [front](ANI-77/front.jpg), [back](ANI-77/back.jpg), [close](ANI-77/close.jpg)

They are rendered frame by frame with `build.sh scenario`, not recorded from a window.

## Automated

- `ParkourClimbPoseTest`, the real scene: up, holding, down and sliding, each wrist is outside the pole and within 5 cm of
  its surface; elbows bend down and knees forward; a hand is always at rest while he climbs; he is still while he holds;
  hips and body do not jump from before the catch until after the landing. Left out: hands and joints in the first 0.3 s
  after the catch, while they go to the pole.
- `TraversalOverheadTest`: the slide gathers speed, reaches the ground and lets go.

## Not run by the agent

- A gamepad, and a hand-played run in a window.
- The leap off the pole in a picture.
- A round or a thin pole: Parkour's is square, 15 cm wide.
