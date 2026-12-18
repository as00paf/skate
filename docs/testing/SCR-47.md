# SCR-47: `ctx.net` and replicated component fields (NET-22h part 2)

What changed:

- `ctx.net` in Kotlin, Lua and TypeScript: host, join by code or address, leave, the player list (ready flags and
  player data), shared match state, messages, each player's input on the host, spawning for everyone (owners,
  `isMine`, `setOwner`), `findGames`, `joinGame`, `joinLobby`, `invite`, `loadScene`. The session's `net.*` events
  arrive on `ctx.events`.
- `hooks.component(type, fields, replicated)`: the listed fields go from the host (or from the owner of an
  owner-authority entity) to every player.
- Every editor Play run and every exported game now has an online session (offline until a script hosts or joins).
  An exported game started from a Steam invite (`+connect_lobby <id>`) joins that lobby.
- `docs/scripting-api.md` (new section "Online games") and the AI kit's `skate-scripting/references/script-api.md` are
  regenerated. Design: `docs/design/NET-22.md` §3.7.

## Covered by headless tests (run by the agent)

- `ScriptNetTest` (engine-desktop): a host and a client, each a scene run by the `scene.run` harness (`SceneScripts`,
  the real `ScriptingSystem`), over one in-memory network. The same scenario runs in Kotlin, Lua and TypeScript:
  - The host's script hosts and gets `net.hosted`. The client's script joins by address and gets `net.connected`
    with 2 players.
  - The client sets player data (`team = red`) and the host sees it. The client says `hello` and the host answers
    `welcome` to that player only.
  - The host writes the shared `phase` and `grid` and the client gets them through `net.shared`. The client's own
    write is refused.
  - The client holds `race.boost` and steers left, and the host reads it with `ctx.net.input(1)`.
  - The host spawns a server-authority `gate` (lap 3, seen by the client) and an owner-authority `car` owned by the
    client. The client sets its car's lap to 7, and the host sees it.
  - A forged field upload from a player who does not own the entity is refused.
  - Offline, `skate.` names are refused.
- `GameScriptNetTest` (engine-runtime): without a session, `ctx.net` is an offline host with one player and online
  calls warn.
- `PlatformRuntimeTest`: one new session per run, stepped by the engine, left on Stop.
- `GameStartupTest`: an invite launch asks to join the lobby.
- `ProjectScriptsTest`: `replicated` registers and is released on reload, in all three languages.

## Manual check: two games on one PC (not run by the agent)

The editor's Play is the host and the exported game is the client, connected over `127.0.0.1`. Two PCs on one network
work the same way; use the host's LAN address instead.

1. Open any project. Add an empty object `Net` to the main scene with a Script component pointing to a new file
   `Assets/Scripts/Net.lua`:
   ```lua
   function onCreate(ctx)
     ctx.events.on("net.hosted", function() ctx.log.info("HOSTING") end)
     ctx.events.on("net.connected", function()
       ctx.log.info("CONNECTED as player " .. ctx.net.localPlayer.id)
       ctx.net.send("hello", { text = "hi from the client" })
     end)
     ctx.events.on("net.failed", function(e) ctx.log.warn("FAILED " .. e.reason) end)
     ctx.events.on("net.disconnected", function(e) ctx.log.warn("DISCONNECTED " .. tostring(e.reason)) end)
     ctx.events.on("net.playerJoined", function(p)
       ctx.log.info("PLAYER " .. p.id .. " JOINED")
       ctx.net.shared.phase = "countdown"
     end)
     ctx.events.on("net.shared", function(p) ctx.log.info("SHARED " .. p.key .. " = " .. tostring(ctx.net.shared[p.key])) end)
     ctx.net.on("hello", function(from, p) ctx.log.info("HELLO from " .. from .. ": " .. p.text) end)
   end
   function onUpdate(ctx, dt)
     if ctx.input.isKeyPressed(72) then ctx.net.host({}) end                  -- H hosts
     if ctx.input.isKeyPressed(74) then ctx.net.joinAddress("127.0.0.1") end  -- J joins
   end
   ```
2. Export the project (desktop), then press Play in the editor. Click the game view and press **H**. The Console
   shows `HOSTING`. If Windows asks whether to let the editor through the firewall, allow private networks.
3. Start the exported game. Press **J** in it. In the editor's Console, expect `PLAYER 1 JOINED`, then
   `HELLO from 1: hi from the client`. The exported game logs to its console or log file:
   `CONNECTED as player 1` and `SHARED phase = countdown`.
4. Stop Play in the editor. The exported game logs `DISCONNECTED ...` and stays running.
5. Press Play again without the exported game and press **J**. After a few seconds the Console shows `FAILED ...`
   and the editor keeps running.

Not covered by the manual steps (headless tests only):

- Per-player input: needs `netActions` in the project file (`"network": {"netActions": [...]}`). The editor has no
  field for it yet.
- Replicated fields.
- Steam lobbies, codes and invites: these need two Steam accounts. See `docs/testing/NET-29.md`.
- Service join codes: the engine's session does not use the online service for codes yet.
