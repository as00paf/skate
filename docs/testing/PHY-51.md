# PHY-51: SHATTER and DebrisSystem (PHY-29 slice 29c)

## Not testable in the editor yet

Nothing shatters in the editor or the game until ECS registers the systems (ECS-40 and the PHY-51 follow-up):
`DestructionSystem` and `DebrisSystem` are not in `Engine.kt`, and `DestructionSystem` gets no `debris` spawner. Until then a
`SHATTER` prop has nothing to break it, and with no debris system it would break like `REMOVE`.

Covered headlessly instead (no GL, real Bullet and Jolt worlds):

- `DestructionShatterTest`: a SHATTER crate with a `.skfracture` breaks into its pieces at their places, pushed apart,
  each with its mass share; an anchored piece stays as the remains; runtime fracture, a missing or empty fracture, or a
  missing mesh part falls back to REMOVE with one warning.
- `DebrisSystemTest`: spawn pose and velocity in the prop's frame (rotated and scaled), anchored remains, the budget,
  the 32-per-break and 64-per-step caps, freezing after 1 s at rest, shrinking after 10 s then going back to the pool
  and reuse, the 60 m camera cull, idle pools dropped, and the debris layer.
- `DebrisMathTest`, `DebrisLayerTest`: velocity, mass, eviction order; characters ignore the debris layer.

## Once the systems are registered (steps for then)

1. Open a scene with a floor. Add an object with a model whose mesh parts are the pieces (for example a Blender Cell
   Fracture export), a `RigidBody3D` (mass 20), a box collider and a `DestructibleComponent` with mode SHATTER and
   `fracture` set to that model's `.skfracture` (created with the asset browser's "Create fracture data", AST-61/EDT-154).
   Set `integrity` to 1 and `impactThreshold` to 0.
2. Press Play and drop or throw another body onto it. Expected: the object disappears and its pieces appear where its
   parts were, fly apart a little and fall to the floor. Pieces named "anchor…" stay in place as "<name> (remains)".
3. Walk a character through the loose pieces: it passes through them. With `debrisCollidesWithCharacters` on, it bumps
   into them instead.
4. Wait 10 s: each piece shrinks to nothing within half a second and disappears. The remains stay.
5. Stop Play: the scene is back as saved, with no pieces left in the hierarchy.
