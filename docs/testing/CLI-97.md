# CLI-97: material.edit on a linked material

Needs a display. In a folder with a Skate project (`skate create Demo` makes one), quotes as in bash:

1. `skate op scene.create . --name Paint`
2. `skate op entity.createPrimitive . --scene Paint --type CUBE --name Box`, the same with `--name Twin`, then
   `skate op entity.transform . --scene Paint --entity Twin --position 2,1,0`
3. `skate op material.assign . --scene Paint --entity Box --kind override`
4. `skate op material.save . --scene Paint --entity Box --path Assets/Materials/Shared.skmat`
5. `skate op material.assign . --scene Paint --entity Twin --kind load --path Assets/Materials/Shared.skmat`
6. `skate op material.edit . --scene Paint --entity Box --values '{"baseColor":[0.95,0.1,0.1,1]}'`
   Expected: `"changed": true` and `"file": "Assets/Materials/Shared.skmat"`.
7. `skate op scene.capture . --scene Paint --view 1,2,6 --lookAt Box`
   Expected: both cubes are red. Before, both kept the old colour.
8. `skate op material.assign . --scene Paint --entity Twin --kind unlink`, then
   `skate op material.edit . --scene Paint --entity Twin --values '{"baseColor":[0.1,0.1,0.95,1]}'` and capture again.
   Expected: the answer names no file, Twin is blue and Box stays red.
9. `skate op material.assign . --scene Paint --entity Twin --kind load --path engine:Materials/rock.skmat`, then the
   edit of step 8. Expected: refused; the message names the engine material and says to save a copy or unlink.

Over MCP, `undo` after `material_edit` on a linked entity restores the `.skmat` file and the colour.
