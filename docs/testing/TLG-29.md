# TLG-29: Marble Run platformer

Setup: in the editor, **New Project**, pick the **Marble Run** template, any name. The project opens on the `MarbleRun` scene.
A project made before this change still has the old marbles and ramps: make a new one.

## In the editor

1. Look at the viewport and the Hierarchy.
   - Expected: an orange `Marble` on a grey platform, with the course running away from the camera. The Hierarchy lists `Start_1` to `Start_3`, `Goal_1` to `Goal_3`, nine `Gem_*`, the red `Spikes_2_1`, `Spikes_2_2`, `Crusher_2_1`, `Pusher_3_1`, and `GameController`.

## In Play

2. Press **Play** (the first Play compiles the script; wait for it).
   - Expected: top-left, *Level 1: Basics*, *Lives 3*, *Gems 0 / 9*, and a running *Time*. The controls are at the bottom.
3. Roll with **W** (and A / D to steer). Press **Space** before each gap.
   - Expected: the marble rolls and the camera follows it from behind and above. Space jumps only when the marble is on the ground (pressing it in the air does nothing). Each cyan gem you roll through disappears with a chime and *Gems* goes up.
4. Roll up the ramp onto the yellow pad.
   - Expected: *Level 1 complete!* for 2 seconds, then the marble is at the start of *Level 2: Hazards*, and the camera follows it there.
5. On the bridge, roll into a red spike strip.
   - Expected: a low sound, *Lives 2*, and the marble back at the start of level 2 (still level 2).
6. Pass the spikes on their free side, stop before the red bar (S brakes), and roll under it while it is up. Jump the gap at the end and reach the pad.
   - Expected: touching the bar costs a life like the spikes; passing under it does not. *Level 3: Heights* starts.
7. Jump from stone to stone (Space near each edge), wait for the red block to slide away, pass it, and roll up the ramp to the pad.
   - Expected: *YOU WIN!* with your time and gems, and *Press R to play again*. The marble stays still; W does nothing.
8. Press **R**.
   - Expected: back at level 1 with *Lives 3*, *Gems 0 / 9*, the time at 0 and every gem back.
9. Roll off the side of the platform three times.
   - Expected: each fall costs a life and brings the marble back to the level's start; the third shows *GAME OVER* and *Press R to play again*. R starts again at level 1.
10. Stop Play.

## In an export

11. **File > Export Project** (defaults), run the exported game and play steps 2 to 8.
    - Expected: the same as in Play.

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.MarbleRunPlayTest"` (real Bullet, the real
`ScriptingSystem` and the project's `marble.kts`; a keyboard-only bot plays all three levels, collects the 9 gems and
wins, and a second run checks falls, spikes, game over and R) and `tools/herdr/build.sh test --module tools:cli`
(`SampleTemplatesTest`: the generated project's structure, sounds and script).
