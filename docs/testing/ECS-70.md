# ECS-70: play-only systems pause in the editor, editor systems keep running

What changed: `System.runsInEditMode` (default `false`, like Unity's `[ExecuteAlways]` or Godot's `@tool`). While
the loaded scene is not in Play, `SystemManager` runs only the systems that opt in. Every engine system that did work
in the editor before opts in: transforms, animation and IK preview, physics (edit-mode body sync and debug draw),
particles, terrain, foliage and scatter, environment and day/night, lights, cameras, UI layout and rendering,
audio, input, net and the editor's own systems. The 26 gameplay systems that already did nothing outside Play
(locomotion, mount, flick, ragdoll, respawn, skate, swim, weapons, projectiles, interaction, ...) are now skipped
by the manager. So **nothing should look or behave differently** in the editor or in Play. The per-system
`scene.isRunning` checks are still there; ECS-71 removes them.

## Steps

1. Open the editor and the Feature Showcase project (or any project with a character, particles and terrain).
2. Edit mode, without pressing Play:
   - Move a parent object with the gizmo: its children follow at once.
   - Select a character with an Animator and use the inspector's preview: the clip plays in the viewport. With an
     IK setup and *Preview* on, the feet follow their targets when you move them.
   - Select a particle emitter: its preview plays.
   - Sculpt or paint the terrain: the terrain, its grass and scatter update.
   - With the environment's *Animate in editor* on, the sky and sun move.
   - With physics debug draw on, the colliders are drawn where the objects are.
   - Game UI canvases show and lay out in the viewport.
3. Press Play: the player moves, rides, flicks, respawns and fires as before; particles, audio and UI work.
4. Press Stop: the scene returns to its edit state, and everything in step 2 still works.

## Checked by the agent

- `SystemManagerEditModeTest`: the default is `false`. In edit mode only opted-in systems run, in every phase
  (pre-update, fixed, update, late, render), in their execution order. In Play every system runs, and after Stop
  play-only systems stop again. With no scene loaded every system runs. The engine systems are classified correctly.
- `EditModeSmokeTest`: a real scene through the editor's frame loop (GameObjectManager, Transform, Animation, IK,
  FlickRestore, Respawn). Moving a parent in edit mode moves its child, while objects do not update until Play.
  They update in Play and freeze again after Stop.
- `IkEditPreviewTest`, `SystemManagerPauseTest`, `SystemManagerErrorHookTest`, `SpawnLoadingSystemTest`, and the
  `engine.ecs`, `engine.core` and `editor.systems` packages.
- A run-lane editor window opens and renders (screenshot); it stops at the Project Wizard with no scene, so the
  run lane does not cover steps 2-4.

## Not run by the agent

- Steps 2-4 by hand (the run lane cannot click, drag the gizmo or press Play).
