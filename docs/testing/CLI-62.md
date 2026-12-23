# CLI-62: online tests through `skate test`, typed text, batch export

Every step is a command. In a checkout that has CLI-62, run `tools/herdr/build.sh dist` and open a terminal where
`skate` is that install, then `skate sample --dir <folder>`. It prints the project folder, `<project>`.

1. **Two clients in `skate test`.** `skate test <project> Scenarios/areas/online-clients.scenario.json`. Expected: exit
   code 0 and `"passed":1`. The host starts the race and wins lane 1; lane 2 belongs to the first client and stays at
   the start line.
2. **A line every game must log.** Follow "Online scenarios" in docs/scenarios.md in a new project: the script, the
   entity and the scenario file. Expected: `skate test` passes. Then log the line only when `ctx.net.isHost` is true:
   it fails with `passEveryPeer[0]: no log line holds PASS and 'TEST Lobby' on Client 1, Client 2`.
3. **Spawning.** In the same project, change the script so the host calls `net.spawn('crate', nil, {x = 0, y = 3, z = 0})`
   once, when `#net.players == 3`, and shares the returned entity's name (`net.shared.crate = c.name`). Every game logs
   the PASS line when `ctx.scene.find(net.shared.crate)` finds it. Expected: `skate test` passes, and no
   `Net spawn ... refused` line is printed.
4. **Typed text.** Give the scene an entity `Menu` with a UI Canvas and a child with a UI Text Input whose UI Element has
   **Initial focus** on. Run `skate op project.play <project> --seconds 5 --shotAt 2.8 --input
   '[{"t": 2, "text": "127.0.0.1"}, {"t": 3, "action": "ui.confirm", "tap": true}]'`. Expected: the screenshot shows
   127.0.0.1 in the field, and a script listening to `ui.text_submitted` gets that text.
5. **Export in a batch.** Save these two lines as `edit.jsonl` and run `skate batch <project> edit.jsonl`:

   ```jsonl
   {"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "CUBE", "name": "BatchCube", "halfExtents": "1,1,1"}}
   {"op": "project.export", "args": {"target": "WINDOWS", "launcher": "JAR", "outputDir": "Builds/batch"}}
   ```

   Then `skate op project.play <project> --build Builds/batch --seconds 3 --track BatchCube`. Expected: `tracked` holds
   a position for `BatchCube`. Before, it was `null`: the export held the scene without the cube.
