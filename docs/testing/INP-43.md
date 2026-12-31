# INP-43: the look stick turns at the same speed at any frame rate

A held look stick turned the camera per frame: twice as fast at 120 fps as at 60. It now turns per second. Saved
sensitivities keep the speed they had at 60 fps: the default 2 is 120 degrees per second. The mouse did not change.

## Covered by headless tests (run by the agent)

- `InputSampleSystemTest`: half a second of full stick turns the follow camera and the first-person camera 60 degrees at
  30, 60 and 144 fps; the same mouse travel turns both by the same angle at the three rates.
- The FPS arena scenarios that look with the stick (`explosion-shake`, `flash`, `mesh-destruction`, `ragdoll`,
  `sensitivity`), at 60 fps.

## Manual (needs a gamepad)

1. **File > New Project > FPS arena**, then **File > Export Project** and start the exported game. Do not move or fire:
   the enemies wait.
2. Press **Esc**, set **Frame rate: 30 FPS**, and resume. Hold the right stick fully to the right and time ten full
   turns. Expected: about 30 seconds (3 seconds per turn).
3. Do the same with **Frame rate: 60 FPS**. Expected: about 30 seconds again, as before this change.
4. On a screen of 120 Hz or more, do the same with **Frame rate: 144 FPS**. Expected: about 30 seconds again.
5. Look around with the mouse. Expected: as before.
