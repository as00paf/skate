# TLG-29: Marble Run as a marble platformer with levels

Status (2026-12-07): done. `ScriptRigidBody.teleport` (SCR-16) unblocked it. Built as planned, with the changes
listed in *As built*.

## What the human asked for

"The Marble Run template is wrong; rebuild it as a platformer where the player controls a marble through game levels
(multiple levels, goal, hazards)." Done when: a new Marble Run project plays through at least 3 levels with a win/lose
flow; test.

## Plan

One scene, `MarbleRun`, holding three levels side by side (100 m apart along X), so the game never depends on other
scenes being open (the Tetris lesson, TLG-30) and the physics world is never rebuilt between levels. One Kotlin script,
`Assets/Scripts/marble.kts`, on `GameController`, runs the game; everything it needs is named in the scene.

| Part | How |
|---|---|
| Marble | `Marble`: dynamic sphere (`CapsuleCollider3D` with no height, CCD on), bright material. |
| Rolling | W/A/S/D or the arrows: the script adds velocity in the camera's ground plane (`ScriptRigidBody.linearVelocity`), capped at a top speed; a little drag when no key is held. |
| Jump | Space, only when `ctx.physics.raycast` from just under the marble hits ground within 0.15 m. |
| Camera | The script moves `Camera` to the marble plus a fixed offset (behind and above), smoothed; the rotation is set once by the template. |
| Level 1 "Basics" | A wide path with two small gaps to jump and a ramp up to the goal. Teaches rolling and jumping. |
| Level 2 "Hazards" | A narrow bridge with red spike strips (touching one loses a life), a hinge-joint pendulum that swings across the path (knocks the marble off), gaps. |
| Level 3 "Heights" | Stepping-stone platforms over a void, a slider-joint pusher block, a final climb of ramps to the goal. |
| Goal | `Goal_N`: a glowing yellow pad with a ring. Reaching it: "Level complete" for 2 s, then the marble starts the next level. |
| Gems | `Gem_N_k`: small spinning cyan cubes; rolling through one collects it (distance check, hidden afterwards). Counted on the HUD. |
| Lose a life | Falling below the level's kill height or touching a spike: a sound, the marble goes back to the level's start (or last checkpoint), lives - 1. |
| Game over | 0 lives: "GAME OVER", press R to start again from level 1. |
| Win | After the level 3 goal: "YOU WIN" with total time and gems, R to play again. |
| HUD | Level name, lives, gems, time (`ScriptUiText`); overlay texts shown and hidden with `visible`. |
| Sounds | Generated tones (like Tetris): jump, gem, lose, level complete, win, game over. |

Test (`tools:cli` or root, with real Bullet physics, `ScriptingSystem` and fake keyboard input, as
`FeatureShowcaseDrivingTest` does): a scripted player holds keys along each level's path and jumps at marked
spots; it checks gems, the goal and the level change for all three levels, then the win screen; a second run rolls
off an edge and onto a spike and checks lives, respawn and game over, and R restarts at level 1.

## As built (changes from the plan)

- **Hazards are script-driven markers, not joints.** A hinge pendulum without a motor loses its swing and ends up
  hanging in the path, and a joint-driven body cannot be timed, so the bot (and the player) could not learn it. The
  crusher (level 2) and the pusher (level 3) are red boxes the script moves on a fixed cycle; touching them costs a
  life, like the spikes. They are not solid.
- **Fixed directions.** W / Up always rolls along -Z (away from the camera), which is where every level runs; the
  camera never turns, so camera-relative input was not needed.
- **Ground check** uses `ctx.physics.overlapBox` under the marble (the raycast would start inside the marble's own
  collider).
- **No checkpoints inside a level**: a lost life restarts the level. Levels are short (about 12 s for the bot).
- **Test** in root `:test` (`MarbleRunPlayTest`), like `FeatureShowcaseDrivingTest`; the CLI test checks the
  generated project's structure and script.

## Missing engine feature (landed: SCR-16)

**Teleport a body from a script (SCR, with PHY).** Respawning on a checkpoint, starting the next level and restarting
the game all move the marble somewhere else and stop it. Scripts cannot:

- `ScriptRigidBody` has `mass`, `linearVelocity` and `angularVelocity` only.
- Writing `ScriptEntity.transform.position` in Play is overwritten by the physics step (`PhysicsSystem`:
  "during play other systems write transforms on purpose; use teleport there"); `PhysicsSystem.teleport` is not in the
  script API.
- `RespawnSystem` respawns `PlayerController` characters only, on `WaterEntered`.

Wanted: `ScriptRigidBody.teleport(position: Vector3f, rotation: Vector3f? = null)` (or a writable position) that moves
the body, clears its velocities and restarts interpolation, the way `PhysicsSystem.teleport` does.

Nice to have, not needed for the Done when: moving platforms, which need a kinematic body that follows a
script-written transform (or `teleport` on a kinematic body every frame). Without it the levels use joints
(pendulum, pusher) for motion.

## Questions for the human

None. The lead decides the owner of the teleport API (recommended: SCR, with PHY reviewing the physics side).
