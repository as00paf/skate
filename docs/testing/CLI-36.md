# CLI-36: scene.array, scene.dropToSurface, scene.alignAlongPath; entity.duplicate takes a step

The editor's Placement tools (EDT-214) and Ctrl+D's repeat now run through these operations, so the CLI, MCP and
editor share one implementation. Use a project whose scene has a floor, e.g.
`skate create Demo --dir <dir>` then, in `<dir>/Demo`, with `<Scene>` the scene `skate op scene.list .` prints.

## CLI
1. `skate op entity.createPrimitive . --scene <Scene> --type CUBE --name Floor --halfExtents 20,0.5,20`
   and `skate op entity.transform . --scene <Scene> --entity Floor --position 0,-0.5,0`.
2. `skate op entity.create . --scene <Scene> --name Cone --position 0,4,0`.
3. `skate op scene.array . --scene <Scene> --entity Cone --count 2 --offset 3,1,0 --dry-run`: prints
   `{"copies":["Cone (1)","Cone (2)"]}` and says the dry run left the project as it was (`git status` clean).
4. Same without `--dry-run`: the scene file now holds `Cone (1)` at 3,5,0 and `Cone (2)` at 6,6,0.
5. `skate op scene.dropToSurface . --scene <Scene> --entity "Cone,Cone (1),Cone (2)"`: `{"moved":3,"missed":[]}`;
   `skate op entity.get . --scene <Scene> --entity "Cone (2)"` shows translation y 0 (on the floor's top).
   An object with nothing under it is listed in `missed` and stays put.
6. `skate op scene.alignAlongPath . --scene <Scene> --entity "Cone,Cone (1),Cone (2)" --points "0,0,10;10,0,10" --faceAlong true`:
   `{"moved":3}`; the cones are at x 0, 5, 10 on z 10, turned 90 degrees about Y.
7. `skate op entity.duplicate . --scene <Scene> --entity Cone --offset 0,0,2 --rotation 0,45,0`: `Cone (Copy)` 2 m
   along Z from Cone, turned 45 degrees. Without the options it is 1 m along X, as before.
8. A batch runs them as steps: see `tools/cli/src/test/kotlin/com/pafoid/skate/cli/PlacementCliTest.kt`.

## MCP
The same tools exist as `scene_array`, `scene_dropToSurface`, `scene_alignAlongPath`; `entity_duplicate` lists
`offset` and `rotation` (`tools/mcp/README.md`).

## Editor (unchanged behaviour, now through the operations)
1. Select an object, open the Placement window: Array with count 3 and offset 2,0,0 makes three copies; one Ctrl+Z
   removes all three. The console logs how many copies were made.
2. Raise two objects above the floor, Drop to Surface: both land; Ctrl+Z puts them back. An object over nothing is
   named in a warning.
3. Align Along Path with two points spreads the selection; one Ctrl+Z undoes it.
4. Ctrl+D an object, move the copy 2 m along Z, Ctrl+D again: the next copy is another 2 m along Z (the repeat step).

Not run by the agent: the editor steps (covered by headless op tests through the same code path as the editor's
handlers).
