# AUD-33 / GPL-107: Parkour footsteps and landings, per surface

Branch: `agents/audio`. Characters now make their own footstep and landing sounds:

- **GPL-107:** the ground probe records the surface under a character's feet (`GroundStateComponent.groundSurface`):
  the mesh's material surface (`concrete`, `metal`, `wood`, ...), or nothing on terrain, where the audio system reads
  the terrain layers at the character's position.
- **AUD-33:** any character with a ground probe and a body that is standing on its own feet (not riding a board or a
  vehicle, not swimming) plays a footstep every stride while it moves. The stride is longer when running, but steps
  still come faster when running, and they are louder. Animation `footstep` markers take over when a clip has them; the
  built-in clips have none, so today every step comes from the stride. Landing after a fall or a jump plays the
  surface's landing sound, louder for a harder landing. A small drop (a kerb, a stair) plays a step, not a landing.
- Settings live in `SurfaceAudioConfig` (`characterFootsteps`, `minStrideLength`, `maxStrideLength`,
  `fullFootstepSpeed`, `minFootstepSpeed`, `minFootstepGain`, `minLandSpeed`, `footstepMarkerTimeout`).

The Parkour blocks all use the default material (`concrete`) for now, so every step on the course sounds like concrete.
Giving the blocks their own surfaces is AUD-32c (skate-samples). The sounds are placeholders: they tell surfaces apart
but are not final.

## A. Automated check

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.ParkourFootstepAudioTest"`
   Expected: exit 0. The test builds the Parkour course of the template on real Bullet physics, with the ground probe
   and the audio system on a fake audio device. It checks that the floor reads as `concrete`, that standing still is
   silent, that running for one second plays concrete footsteps, and that landing a 2.5 m jump plays one concrete
   landing.

## B. Editor Play (speakers on)

2. Create a new project from the **Parkour** template and open the **Parkour** scene. Turn your speakers on and press
   **Play**.
3. Stand still for a few seconds.
   - Expected: no footsteps.
4. Walk forward with **W** (no Shift).
   - Expected: concrete footsteps, about two a second, quietish, for as long as you walk. The first step comes soon
     after you start moving.
5. Hold **Shift** and **W** to run.
   - Expected: the steps come faster (about five a second) and are louder.
6. Run to the **Stairs** and go up and down them.
   - Expected: steps continue on the stairs. Stepping down a stair plays no landing sound.
7. Jump with **Space** while standing, and while running.
   - Expected: no footstep while in the air, and a concrete landing thud when you touch down. A running jump lands
     with a thud too.
8. Climb the **Ladder** and drop off the top of the **Ladder platform** to the floor.
   - Expected: no footsteps while on the ladder. The drop ends with a clearly louder landing than the jump in step 7.
9. Grab the **Ledge** (Space at it) and hang, then shimmy on the **Shimmy wall**.
   - Expected: no footsteps while hanging or shimmying.
10. Dive into the **Pool** and swim.
    - Expected: the water splash and swim strokes, but no footsteps while swimming. Footsteps come back once you
      climb out and walk.
11. Press **Stop**.
    - Expected: every sound stops.

## C. Skate project (no change while riding)

12. Open a Skate Game project (`MainScene`) and press **Play**.
    - Expected: riding, pushing and grinding sound as before, with no footsteps while on the board.
13. Get off the board (the mount key) and walk.
    - Expected: footsteps on the surface you walk on (concrete in the park; terrain layers such as grass or sand
      where the park has terrain).

Not run by the agent: listening to the sound (parts B and C need speakers and a human at the controls). The agent
ran part A, which plays the real Parkour course through real physics, the ground probe and the audio system on a fake
audio device.
