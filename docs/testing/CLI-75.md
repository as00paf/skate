# CLI-75: input timelines press raw keys and buttons: how to test

An event of an input timeline can have a `code` (`key.t`, `mouse.left`, `pad.a`, `axis.left_x.neg`: the codes of
`ctx.controls`) instead of an `action`. It works wherever a timeline does: `skate run`, `skate test`, the operations
`scene.run`, `scene.capture`, `scene.record`, `replay.export`, `scenario.run` and `project.play`, and their MCP tools.
Reference: docs/scenarios.md, "Raw keys and buttons".

## Covered by headless tests (run by the agent)

- `RawInputScenarioTest`: two scenarios run one after the other. In each, `key.t` answers `ctx.controls.listen`, the
  script binds `jump` to it, the captured press does not jump and the next `key.t` does. The second scenario starts with
  the project's Space binding again.
- `InputSystemTimelineTest`: raw keys, sticks and gamepad buttons through the bindings, per player, and let go at the end.
- `InputTimelineTest`: codes are read and written back; an unknown code and other mistakes are refused by name.

## Manual (not run by the agent on this template; the same steps run in `RawInputScenarioTest`)

1. Create a project: `skate create Rebind --dir . --template marble-run`, then `cd Rebind`.
2. Save `Assets/Scripts/Rebinder.lua`:
   ```lua
   function onCreate(ctx)
     ctx.controls.listen('any', 0, function(pressed)
       if pressed and ctx.controls.rebind('marble.jump', pressed.code, 'swap') then
         ctx.log.info('TEST Rebind ' .. pressed.code .. ': PASS')
       end
     end)
   end
   function onUpdate(ctx, dt)
     if ctx.input.wasActionPressed('marble.jump') then ctx.log.info('TEST Jump: PASS') end
   end
   ```
3. Save `rebind.jsonl`:
   ```jsonl
   {"op": "entity.create", "args": {"scene": "MarbleRun", "name": "Rebinder"}}
   {"op": "component.add", "args": {"scene": "MarbleRun", "entity": "Rebinder", "type": "ScriptComponent"}}
   {"op": "script.setPath", "args": {"scene": "MarbleRun", "entity": "Rebinder", "path": "Assets/Scripts/Rebinder.lua"}}
   ```
   and run `skate batch . rebind.jsonl`.
4. Save `Scenarios/rebind.scenario.json`:
   ```json
   {
     "frames": 60,
     "input": [
       {"frame": 10, "code": "key.t", "tap": true},
       {"frame": 40, "code": "key.t", "tap": true}
     ],
     "expect": {"pass": ["TEST Rebind key.t", "TEST Jump"]}
   }
   ```
5. `skate test . Scenarios/rebind.scenario.json` passes.
6. Remove the second event: it fails on `TEST Jump`, since the press that is bound does not jump.
7. Change `key.t` to `key.nope`: it fails with `unknown code 'key.nope'`.
