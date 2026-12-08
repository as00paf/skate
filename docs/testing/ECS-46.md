# ECS-46 — Review of REN-65's snow cover: how to test the fixes

The review of REN-65 fixed three edge cases where "Fresh Snow Clears Trails" could clear snow tracks no snowfall had
covered: a cover change in edit mode, a newly loaded scene with more snow than the previous one, and a script pushing
the cover above 1. None changes what you see in normal editor use (there are no tracks outside Play), so these steps
are a regression check; the fixes themselves are covered by the automated test below. The rest of REN-65 is tested
with `docs/testing/REN-65.md`.

1. Open a scene with a terrain that has a snow layer (or any terrain: raise **Snow Cover** until it turns white). Select
   the scene and, in its **Environment**, tick **Fresh Snow Clears Trails** and set **Snow Cover** to `0.3`.
2. Press Play and skate or walk across the snow: tracks appear.
3. Stop. Set **Snow Cover** to `0.6`, press Play again and leave tracks. **Expected:** the tracks stay; starting Play
   with a higher cover is not a snowfall.
4. While still playing, select the scene and raise **Snow Cover** to `0.8`. **Expected:** the tracks in snow disappear
   (fresh snowfall).
5. Stop and undo your edits.

Automated check:
`.\gradlew.bat :test --tests "com.pafoid.skate.engine.terrain.surface.SnowCoverTest"`.
