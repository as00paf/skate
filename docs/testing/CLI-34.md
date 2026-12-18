# CLI-34 (NET-22i): testing `skate run --clients N`

`scene.run` with `clients` plays a scene as a host and N clients in one process, each on its own headless engine, over
an in-process network (no sockets, no firewall prompt), stepped in lockstep. It prints the usual stats plus a `net`
object: `passed`, `checks` (one `PASS`/`FAIL` line per check) and `peers` (name, status, players, failure, what the
session logged). The run fails (exit code 1) when a check fails.

Build the tools first: `gradlew.bat :tools:cli:installDist :tools:mcp:installDist`. Run each command from the
repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). No GPU or window is needed.

1. **Make a project.** Run `skate create NetRun --dir C:\tmp\net --template parkour`. Expected: JSON naming
   `C:\tmp\net\NetRun\NetRun.skateproject`.
2. **Host and two clients.** Run `skate run C:\tmp\net\NetRun --frames 120 --clients 2`. Expected after a few seconds:
   one JSON line with the stats (`"scene": "Parkour"`, `"frames": 120`) and `net` with `"passed": true` and the checks
   `PASS Host hosting with 3 of 3 players`, `PASS Client 1 connected, sees 3 of 3 players`,
   `PASS Client 2 connected, sees 3 of 3 players`, `PASS scene 'Parkour' loaded on every peer`. `peers` lists `Host`
   (`hosting`), `Client 1` and `Client 2` (`connected`), each with `"players": 3`. Exit code 0 (`echo %ERRORLEVEL%`).
3. **A bad network.** Run `skate run C:\tmp\net\NetRun --frames 300 --clients 2 --latency 100 --loss 0.2`. Expected:
   the same four `PASS` lines (the reliable channel resends what was lost). Run it twice: the same result both times
   (the loss is seeded).
4. **No network at all.** Run `skate run C:\tmp\net\NetRun --frames 30 --clients 1 --loss 1`. Expected: exit code 1
   and the message `Online run of scene 'Parkour' failed (1 clients, 30 frames):` followed by
   `FAIL Host hosting with 1 of 2 players`, `FAIL Client 1 joining, sees 1 of 2 players` and
   `FAIL scene 'Parkour' not loaded on Client 1`.
5. **Bad options fail fast.** `--latency 40` without `--clients` fails with "--latency and --loss need --clients";
   `--clients 0` with "--clients must be a positive integer"; `--clients 9` with "'clients' must be 1..8";
   `--clients 1 --loss 2` with "--loss must be a number from 0 to 1". Exit code 1 (2 for a parse error), nothing run.
6. **Scripts on every peer.** Take a root entity from `skate op scene.entities C:\tmp\net\NetRun --scene Parkour`
   (written `<E>`), then run:
   - `skate op script.save C:\tmp\net\NetRun --path Assets/Scripts/Hello.lua --text "function onCreate(ctx) ctx.log.info('PASS hello') end"`
   - `skate op component.add C:\tmp\net\NetRun --scene Parkour --entity <E> --type ScriptComponent`
   - `skate op script.setPath C:\tmp\net\NetRun --scene Parkour --entity <E> --path Assets/Scripts/Hello.lua`

   Run step 2 again. Expected: it still passes. Every peer's engine ran the script: its line reaches the session log
   three times, prefixed `[Host] `, `[Client 1] ` and `[Client 2] ` (seen with `logs_list` in step 7).
7. **MCP.** In an MCP client on `tools\mcp\build\install\skate-mcp\bin\skate-mcp.bat`, open the project
   (`project_open`), then call `scene_run` with `{"frames": 120, "clients": 2}`. Expected: the same `net` object as in
   step 2. Then `logs_list`: the `[Host] ... PASS hello`, `[Client 1] ... PASS hello` and `[Client 2] ... PASS hello`
   lines of step 6.

Limits of this slice: the input timeline (`--input`) and the game module (`Code/`) run on the host only; spawning
prefabs for everyone and `ctx.net` in scripts come with NET-22 slice 22h, so scripts cannot yet tell host from client.
