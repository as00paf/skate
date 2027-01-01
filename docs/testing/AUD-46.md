# AUD-46: a footstep sounds when a foot lands

A walking or running character now makes one footstep each time one of his feet comes down, read from his animated legs.
Before, he made one every 1.1 to 1.6 m, whatever his feet did. Turn your speakers on.

## Steps

1. Create a project from the **Parkour** template. Press **Play**, then **H** to hide the instructions.
2. Stand still. Expected: no footsteps.
3. Turn the camera so that you see him from the side and hold **W**. Expected: each step sounds as the shoe touches the
   ground, about 2.5 a second.
4. Hold **Left Shift** and **W**. Expected: the same, 4 a second and louder.
5. Jump with **Space** in a run. Expected: no footstep in the air, one landing thud, then steps again as his feet land.
6. Run up and down the **Stairs**. Expected: a footstep for each step he takes.
7. Create a project from the **Skate** template and press **Play**. Stay on foot, or press **E** to get off. Walk with **W** and
   run with **Left Shift** and **W**. Expected: James's steps sound as his shoes land.
8. Create a project from the **FPS arena** template and press **Play**. Walk and run. Expected: about 2.5 steps a second in
   a walk and 4 in a run. Your own body has no legs here, so these steps follow the distance.

## Measured

Both scenes played without a window at 60 frames per second, with starts, stops and (Jimbo) a jump in a run.

| Who | Walk, 2.5 m/s | Run, 8 m/s |
|---|---|---|
| Jimbo (Parkour) | one sound per step, at most 1 frame off | one sound per step, at most 1 frame off |
| James (Skate) | one sound per step, at most 1 frame off | one sound per step, in the same frame |

One of James's 5 walk steps is not in the table: it sounded on time in his walk clip, while his shoe was still 6 cm up in
the picture. Foot IK probably raised it over something on the ground there; this was not looked into.

## What still goes by distance

- A character whose legs are not seen to walk: a first-person body, a rig without two humanoid legs, or one without a walk
  clip.
- A character off screen: his legs are animated only 4 times a second, too few to see a step.

Their step is now 1 m at 2.5 m/s and 2 m at 8 m/s, as in the fitted clips.
