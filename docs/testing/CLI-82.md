# CLI-82: component.set refuses what the Properties fields refuse

In a project whose scene `MainScene` has a cube `Crate` with a Rigid Body and a Box Collider:

1. `skate op component.set . --scene MainScene --entity Crate --component BoxCollider3D --fields '{"margin": 0}'`
   fails with `'margin' of BoxCollider3D cannot be 0.0: it must be from 0.001 to 1`, and the scene file is unchanged.
2. The same with `'{"halfExtents": {"x": 1, "y": -1, "z": 1}}'` fails and says `it must be 0.001 or more`.
3. The same with `--component RigidBody3D --fields '{"collisionLayer": 3}'` fails and says that it must be exactly one
   layer. `'{"collisionLayer": 2}'` works.
4. The MCP tool `component_set` gives the same messages.
5. Repair: close the editor, write `"margin": 0.0` for the Box Collider in the scene file, then run step 1 with
   `'{"margin": 0.04}'`. It works, and `skate validate .` no longer names `Crate`.

Checked by the agent: the operation behind both tools by `ComponentSetRefusalTest`, on a headless project session.
