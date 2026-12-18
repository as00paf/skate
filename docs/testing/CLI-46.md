# CLI-46: testing `ctx.net` per peer in `skate run --clients N`

Before CLI-46 every peer of `scene.run --clients` read the process-wide session, so their scripts all saw `ctx.net`
offline. Now each peer's engine (the host and every client) gives its scripts its own session: `ctx.net.isHost` is true
on the host only, and what the host writes to `ctx.net.shared` reaches the clients' scripts.

Build the tools first: `gradlew.bat :tools:cli:installDist :tools:mcp:installDist`. Run each command from the
repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). No GPU or window is needed.

1. **Make a project.** Run `skate create NetRole --dir C:\tmp\net46 --template parkour`. Expected: JSON naming
   `C:\tmp\net46\NetRole\NetRole.skateproject`.
2. **Add a script that prints its role.** Take a root entity from
   `skate op scene.entities C:\tmp\net46\NetRole --scene Parkour` (written `<E>`), then run (one line each):
   - `skate op script.save C:\tmp\net46\NetRole --path Assets/Scripts/NetRole.lua --text "local t = false local s = false function onUpdate(ctx, dt) local n = ctx.net if not n.isOnline then return end if not t then t = true ctx.log.info('NET isHost=' .. tostring(n.isHost)) if n.isHost then n.shared.phase = 'race' end end if not s and not n.isHost and n.shared.phase == 'race' then s = true ctx.log.info('NET shared phase=race') end end"`
   - `skate op component.add C:\tmp\net46\NetRole --scene Parkour --entity <E> --type ScriptComponent`
   - `skate op script.setPath C:\tmp\net46\NetRole --scene Parkour --entity <E> --path Assets/Scripts/NetRole.lua`
3. **Run a host and two clients.** Run `skate run C:\tmp\net46\NetRole --frames 120 --clients 2`. Expected: exit code
   0 and `net` with `"passed": true` and the four `PASS` lines of docs/testing/CLI-34.md step 2.
4. **See each peer's role (MCP).** In an MCP client on `tools\mcp\build\install\skate-mcp\bin\skate-mcp.bat`, call
   `project_open` on the project, `scene_run` with `{"frames": 120, "clients": 2}`, then `logs_list`. Expected:
   - `[Host] ... NET isHost=true` (once; no `[Host] ... NET isHost=false`);
   - `[Client 1] ... NET isHost=false` and `[Client 2] ... NET isHost=false`;
   - `[Client 1] ... NET shared phase=race` and `[Client 2] ... NET shared phase=race`: the host's shared field
     reached both clients' scripts.
5. **Offline runs are unchanged.** Call `scene_run` with `{"frames": 30}` (no `clients`), then `logs_list`. Expected:
   no new `NET` line (offline, `ctx.net.isOnline` is false).

Automated: `SceneRunOpTest.SceneRun_Clients_GivesEachPeersScriptsItsOwnNetSession_AndTheHostsSharedFieldReachesTheClients`
runs steps 2 to 4 headless on the Empty template's scene.

Limits: the input timeline and the game module's project scripts still run on the host only; a headless online client
joining a real host comes with CLI-47.
