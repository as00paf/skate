# CLI-62: online tests through `skate test`, typed text, batch export

Every step is a command. In a checkout that has CLI-62, run `tools/herdr/build.sh dist` and open a terminal where
`skate` is that install, then `skate sample --dir <folder>`. It prints the project folder, `<project>`.

1. **Two clients in `skate test`.** `skate test <project> Scenarios/areas/online-clients.scenario.json`. Expected: exit
   code 0 and `"passed":1`. The host starts the race and wins lane 1; lane 2 belongs to the first client and stays at
   the start line.
2. **A line every game must log.** Follow "Online scenarios" in docs/scenarios.md in a new project: the script, the
   entity and the scenario file. Expected: `skate test` passes. Then log the line only when `ctx.net.isHost` is true:
   it fails with `passEveryPeer[0]: no log line holds PASS and 'TEST Lobby' on Client 1, Client 2`.
3. **Spawning.** In the same script, call `ctx.net.spawn('crate', nil, {x = 0, y = 3, z = 0})` once on the host.
   Expected: no `Net spawn ... refused` in the log, and the entity exists on every client (`ctx.scene.find`).
4. **Typed text.** In a scene with a UI text input that has **Initial focus**, run `skate op project.play <project>
   --seconds 5 --shotAt 4 --input '[{"t": 2, "text": "127.0.0.1"}]'`. Expected: the screenshot shows 127.0.0.1 in the
   field. Add `{"t": 3, "action": "ui.confirm", "tap": true}` to submit it.
5. **Export in a batch.** Two lines in a file: an `entity.create`, then `project.export` with target `PACK_ONLY`. Run it
   with `skate batch`, then `skate op project.play <project> --build <a desktop export made the same way>`.
   Expected: the new entity is in the exported game. Before, the export held the scene without it.
