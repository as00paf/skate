# CLI-98: component.set on the material of a linked entity

No display needed. In a folder with a Skate project (`skate create Demo` makes one), quotes as in bash:

1. `skate op scene.create . --name Paint`
2. `skate op entity.createPrimitive . --scene Paint --type CUBE --name Box`
3. `skate op material.assign . --scene Paint --entity Box --kind override`
4. `skate op material.save . --scene Paint --entity Box --path Assets/Materials/Shared.skmat`
5. `skate op component.set . --scene Paint --entity Box --component RenderComponent --fields '{"material":{"metallicFactor":0.7}}'`
   Expected: refused. The message names `Assets/Materials/Shared.skmat`, `material.edit` and `unlink`. Before, it
   answered `"changed": true` and the value was gone at the next command.
6. `skate op material.assign . --scene Paint --entity Box --kind unlink`, then step 5 again.
   Expected: `"changed": true`.
7. `skate op entity.get . --scene Paint --path Box`
   Expected: `"metallicFactor": 0.7` and `"materialPath": null`.

`"materialPath": null` in the `--fields` of step 5 unlinks and sets the material in one command. Over MCP,
`editor_inspector_set` refuses the same edit of a selected linked entity.
