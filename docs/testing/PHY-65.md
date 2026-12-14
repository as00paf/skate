# PHY-65: PhysicsSystem without a GL debug renderer

Engine plumbing for headless sessions (CLI, MCP). Nothing changes in the editor or the game, so there is nothing to
test by hand until CLI-1 (headless `navigation.bake`) uses it.

## What changed

- `PhysicsSystem(debugRenderer = null)` builds the scene's physics world with no renderer and no GL context.
- `Physics3DFactory.create(null, backend)` does the same for a bare world (Bullet and Jolt).
- A world without a debug renderer keeps `debugEnabled` false, even when the scene's `ScenePhysicsComponent` asks
  for debug drawing, so nothing tries to draw.

## Automated check

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.HeadlessPhysicsSystemTest"`: loads an
edit-mode scene (floor and crate) into a headless PhysicsSystem and checks raycasts hit the right objects and box
overlaps find the crate.

## Editor regression check (optional)

1. Open any scene with colliders in the editor.
2. Toggle physics debug drawing: collider wireframes still appear and disappear as before.
