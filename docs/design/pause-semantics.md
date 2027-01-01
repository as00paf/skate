# Runtime pause semantics (GUI-09, reviewed in ECS-13)

The runtime pause is the pause menu's freeze while the scene stays in Play. It is not editor Stop.

## State
- `SystemManager.paused` is the source of truth. `Engine.setPaused` only accepts `true` while `runtimePlaying`.
- An online game never pauses (NET-40): while the engine's `NetSession.isActive` (hosting, joining or connected),
  `Engine.setPaused(true)` is ignored, and a paused game that goes online resumes at its next frame. A peer that freezes
  runs no fixed steps, so a host's menu would stop the match clock and every snapshot. Menus still open and hold the
  input. The spawn area's loading screen is the exception: it still holds the game.
- The splash of an exported game holds it the same way until it is gone, and the loading below goes on under it: game
  time, scripts, physics, sound and an automated run's timeline and seconds start in the first frame without it. The
  splash fades to black, not to the frozen scene.
- The loading screen (`SpawnLoadingSystem`) uses the same freeze from Play, a scene switch or Restart until the spawn
  area is loaded and every script of the scene has compiled or failed to (GPL-133; at most 30 s and 120 s). Then all
  scripts start on the same frame. `Engine.isHeldForLoading` tells this hold from a pause: the editor still shows
  Playing, an input timeline or recording waits, and a pause asked meanwhile stays once the loading ends. Headless runs
  compile before their first frame, so they are never held for scripts.
- `Scene.isPaused` mirrors it **immediately** (the setter writes the loaded scene), so systems later in the same
  frame see it. It is `@Transient` and never saved.
- Cleared by: Stop (`EngineAction.SetRuntimePlaying(false)`), and any `SystemManager.loadScene` (scene switch,
  Restart through `ScenePlaySnapshot.restore`). The previous scene's `isPaused` is cleared too.

## What runs while paused
| Runs (`runsWhilePaused = true`) | Frozen |
|---|---|
| `InputSystem` (reads actions; does not feed `InputStateComponent`) | `PhysicsSystem` (no fixed steps, no time accumulated, no catch-up on resume) and `PhysicsFrameSystem` |
| `UiInputSystem`, UI layout, `PauseMenuSystem` | `AnimationSystem`, `RagdollSystem`, `ParticleSystem` |
| `AudioSystem` (holds playing voices, resumes only those; Music and UI sources go on, or as `AudioComponent.whenPaused` says, and can be started and faded; `playOnAwake` waits) | |
| `CameraManager`, `TransformSystem` (derived state) | `CameraControlSystem` (free-fly and focus glide), `MountFollowSystem` |
| `FollowCameraSystem`, `CameraCycleSystem` (ECS-21: apply camera settings edited while paused; otherwise hold still and never switch) | |
| `ScriptingSystem`: event handlers and the scene/restart/quit they ask only (SCR-49: a script's pause screen resumes on `game.pause_requested` or a click); `onUpdate`, `onFixedUpdate`, and script time stay frozen | |
| `PlatformSystem` (platform callbacks) | `DayNightCycleSystem`, `GameObjectManager` (dead-object pruning), gameplay systems, NET systems |
| All `RENDER`-phase systems | |

Simulation never reads wall-clock time, so frozen systems resume exactly where they stopped.

`AnimationSystem` stays frozen, but a character that has never been updated shows the start of its first clip, not the
bind pose, in the frames held for loading.

## Rules for new systems
- Default is frozen. Opt in with `override val runsWhilePaused get() = true` only for input, UI, audio bookkeeping,
  or state derived from other components (transforms, cameras).
- A pause-aware system that also drives gameplay must check `scene.isPaused` itself (as `InputSystem` does).
- Systems holding per-scene resources must release them in `init` when the scene changes (as `AudioSystem` does,
  except sounds with `keepAcrossScenes`), because a scene switch also clears the pause.
