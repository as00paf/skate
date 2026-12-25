# CLI-78: gamepad buttons by name, and a capture's script logs

In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.

1. `skate create Pad --dir C:\tmp`, then `cd C:\tmp\Pad`.
2. Write `C:\tmp\pad.jsonl` with this line:
   `{"op": "input.editProjectActions", "args": {"actions": {"version": 1, "actions": [{"id": "game.dash", "name": "Dash", "defaults": [{"type": "pad", "button": "dpad_up"}, {"type": "key", "key": "space"}]}]}}}`
3. `skate batch . C:\tmp\pad.jsonl`. `Assets\Data\input.actions.json` has the pad button 10 and the key 32.
4. Change `dpad_up` to `up` and run it again: it fails, and the message lists every button name with its number.
   `docs/cli.md` and the project's `skate-project` skill have the same list.
5. Save `function onCreate(ctx) ctx.log.info('hello') end` as `Assets\Scripts\Hello.lua`.
6. Write `C:\tmp\shot.jsonl` with these five lines and run `skate batch . C:\tmp\shot.jsonl`:
   `{"op": "entity.create", "args": {"scene": "MainScene", "name": "Hello"}}`
   `{"op": "component.add", "args": {"scene": "MainScene", "entity": "Hello", "type": "ScriptComponent"}}`
   `{"op": "component.set", "args": {"scene": "MainScene", "entity": "Hello", "component": "ScriptComponent", "fields": {"path": "Assets/Scripts/Hello.lua"}}}`
   `{"op": "scene.capture", "args": {"scene": "MainScene"}}`
   `{"op": "logs.list", "args": {"limit": 200}}`
   The last result has an entry with `hello`. `scene.record` and `replay.export` fill the log the same way.
