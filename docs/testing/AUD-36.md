# AUD-36 / GPL-108: grind sounds

Branch: `agents/audio`. While the skater grinds, the board now sends a grind contact (GPL-108) with its speed and the
surface of the rail, ledge or coping under it. The audio system plays that surface's `grind` loop (AUD-36). It gets
louder and higher as the grind gets faster, and fades out when the grind ends. Metal and coping have placeholder grind
loops of their own (`assets/Sounds/Surfaces/metal/grind_01.wav`, `coping/grind_01.wav`). Every other surface grinds
with its slide loop, so a concrete ledge sounds like a concrete powerslide. The clips are placeholders: they tell
surfaces apart but are not final sounds.

## A. Automated check

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.MainSceneGrindAudioTest"`
   Expected: exit 0. The test builds the skatepark a new project's MainScene is made of, on real Bullet physics, puts the
   board in a grind on **Street_Rail** at 4 m/s, and checks that the metal grind loop plays (and no roll).

## B. Editor Play (speakers on)

2. Open a Skate Game project (`MainScene`), turn your speakers on and press **Play**. Get on the board and push
   towards **Street_Rail** (the metal bar in the street area).
3. Ollie onto **Street_Rail** to grind it.
   - Expected: a metal landing sound when the board locks on, then a bright, ringing metal scrape for as long as the
     grind lasts. There is no rolling sound during the grind.
4. Grind it again, entering faster.
   - Expected: the scrape is louder and a little higher in pitch.
5. Ride off the end of the rail (or press Space to leave it).
   - Expected: the scrape fades out within about a quarter of a second. The rolling sound comes back once the wheels
     touch the ground.
6. Grind the concrete ledge beside the spawn.
   - Expected: a duller concrete scrape (the concrete powerslide sound), not the metal one.
7. Press **Stop**.
   - Expected: every surface sound stops.

Not run by the agent: listening to the sound (part B needs speakers and a human at the controls). The agent ran
part A, which plays the scene through the real physics and audio systems on a fake audio device.
