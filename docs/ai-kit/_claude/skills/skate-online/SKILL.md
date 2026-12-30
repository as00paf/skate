---
name: skate-online
description: "Online play and leaderboards: hosting and joining (join codes, addresses, port forwarding, Steam lobbies and invites), the lobby and its players, shared match state, messages, per-player input on the host, spawning and owner authority, replicated script fields, online leaderboards with the local fallback, the network and Online settings, and testing with several clients. Use for multiplayer, ctx.net, ctx.leaderboards, join codes and boards. Not for exports and Steam app settings (skate-ship) or single-player game logic (skate-scripting)."
---

# Skate Online

A Skate game plays online through `ctx.net` (one host, the other players join it) and keeps high scores with
`ctx.leaderboards`. The same script runs offline: with no session the game is its own host with one local player,
so write every game as an online game with one player. Kotlin names below; Lua and TypeScript use the same names
(`ctx.net.host({maxPlayers = 4})`).

## Project settings first

- `project.setNetConfig --config '{...}'` takes the whole network block of the `.skateproject` file (read it, change
  it, send it back): `maxPlayers` (16), `port` (UDP 27015), `transport` (`AUTO` uses Steam when it runs, else direct
  UDP), `tickRate`, `snapshotRate`, `interpolationDelayMs`, `maxOwnerSpeed` (80 m/s) and `maxOwnerJump` (10 m per
  update), and `netActions`: the input actions each client sends the host every step, the same list in the same order
  in every build (at most 32).
- `project.setOnlineSettings --settings '{...}'`: `serviceUrl` and `gameId` of the Skate online service (not secret),
  and `leaderboards[]`: `{"id": "race.time", "order": "ascending", "minScore": 1000, "maxScore": 600000, "display":
  "timeMs"}`. A board must be declared here, or submits are refused. A blank `serviceUrl` keeps every board local.
- Boards reach the service only with `skate op online.syncBoards .` (the `skate online sync-boards` step). **The
  human runs it**, in his own shell with his own `SKATE_ONLINE_ADMIN_TOKEN`; an agent never runs it, never reads or
  sets the token and never commits it. After changing the boards, ask him to run it.
- Old scores that no longer compare (a longer track): `skate online clear-board <project> <board>` deletes every score of
  one board, for good. **Only the human runs it**, never an agent, not even without `--confirm`: tell him the board.

## Hosting and joining

```kotlin
ctx.net.host(mapOf("maxPlayers" to 4, "visibility" to "code"))  // "public", "friends" or "code"
ctx.net.join("7KQ2MX")                                          // a join code
ctx.net.joinAddress("192.168.1.20")                              // or "203.0.113.5:27016", "[2001:db8::5]:27015"
ctx.net.leave()                                                  // the host leaving ends the game for everyone
```

- Calls return false on misuse (already in a game, bad address) and log why; the result comes later as events on
  `ctx.events`: `net.hosted`, `net.connected`, `net.failed` and `net.disconnected` (with `cause` and `reason`),
  `net.code`.
- When a join, a hosted game or a connection fails, compare `cause`, a stable code, and show `reason`, its text for the
  player (it may change): `ctx.events.on("net.failed") { e -> val cause = (e as Map<*, *>)["cause"] }`

  | `cause` | Event | What happened |
  |---|---|---|
  | `hostUnreachable` | net.failed | Nobody answered: a wrong address, or a UDP port the host did not forward |
  | `codeNotFound` | net.failed | No game has the code, or it ended |
  | `versionMismatch` | net.failed | The host runs another version of the game |
  | `serverFull`, `notAccepting` | net.failed | The game is full, or `acceptingPlayers` is false |
  | `serviceUnavailable`, `serviceRefused` | net.failed, net.code | The online service did not answer (try later), or refused this game |
  | `rateLimited` | net.failed, net.code | Too many requests: try again in a minute |
  | `lobbyFailed` | net.failed | Steam could not create or join the lobby |
  | `hostLeft` | net.disconnected | The host ended the game |
  | `connectionLost` | net.disconnected | The host stopped answering |
  | `sceneTimeout` | both | The player's scene did not load in time, so the host dropped them |
  | `refused` | both | The host refused the player for another reason |

  net.code with `code` null is a hosted game that got no join code: it still runs, players join by address.
- `ctx.net.status` is `offline`, `hosting`, `joining`, `connected` or `failed`. Show it. Until the next
  join or `leave()`, `ctx.net.failureCause` is the last failure's `cause` and `ctx.net.failure` its `reason`.
- The host shows `ctx.net.code` (a 6-character code when the service or Steam made one) or `ctx.net.addresses`.
- Codes without Steam need the online service (`serviceUrl`, `gameId`); without it players join by address.

### The player's name

- Ask the player for a name. Without one it is neutral (`Player-7KQ2`, kept between runs), on Steam the Steam name;
  the engine never sends the computer's user name. The `name` option sets it for one game: `ctx.net.join(code,
  mapOf("name" to "Ada"))`, and the same for `host`, `joinAddress`, `joinGame` and `joinLobby`.
- `ctx.leaderboards.setName("Ada") { ok -> }` (3 to 16 characters, not on Steam) sets it for the boards and later games.

## The host's network: port forwarding

Players connect straight to the host's computer over UDP; the service only finds the host, it relays nothing.
**The host must forward UDP port 27015 (or the project's `port`) on the router to their computer**, and allow the
game through the firewall. Joiners need nothing. Carrier-grade NAT (most mobile networks) cannot host. Steam builds
need none of this: Steam's relay carries the traffic. Tell players the steps in the game's help: the engine's guide
`docs/online-join-codes.md` (Skate engine repository) has the router steps, and the error a joiner sees is "Could
not reach the host. The host must forward UDP port 27015 to their computer."

## Dedicated server

Export with `server=true` (`project.export`, or `skate export --server`; desktop targets) to get a `server/` folder:
`skate-server.jar`, `start-server.bat`/`.sh` and `server.properties` (`port`, `maxPlayers`, `scene`, `name`,
`visibility`; flags `--port`, `--max-players`, `--scene`, `--name`, `--visibility`, `--code` override it). It runs the
game with no window, player, camera or input, prints the join code, and stops on `stop` or Ctrl+C. The server has no
player of its own, so spawn players on the net.playerJoined event, never at start.

## Lobby and players

- `ctx.net.players` in join order, the host first (id 0); `ctx.net.localPlayer`; `ctx.net.player(id)`. Each has
  `id`, `name`, `isLocal`, `isHost`, `pingMs`, `ready` and `data`.
- `ctx.net.setReady(true)`, `ctx.net.setPlayerData("team", "red")`: the owner writes, everyone reads.
- The events net.playerJoined, net.playerLeft and net.playerChanged carry the player's `id`
  (`ctx.events.on("net.playerJoined") { e -> }`).
- `ctx.net.acceptingPlayers = false` closes the game to new players (after the match starts).
- `ctx.net.loadScene("Race")` on the host loads a scene for everyone; the event net.sceneReady follows once all
  loaded. The running scene is loaded again (a rematch), as new, without what `ctx.net.spawn` made. In an online game
  use this, never `ctx.scene.restart()` or the pause menu's Restart, which reload one game only.
- **An online game never pauses**: the pause menu opens over the running match, and `ctx.game.paused = true` does nothing
  (it reads false), so keep "my menu is open" in your own variable and hold the player's input with
  `ctx.input.pushContext("ui", 100, "all")`. Offline, pausing freezes the game.

## Match state, messages and input

1. **Shared state**: `ctx.net.shared["phase"] = "countdown"`. Only the host writes; everyone reads; late joiners
   get every key; `net.shared` tells which key changed. Assign a new list or map to change one: an in-place change
   is not sent. Use it for the phase, a countdown start time (`ctx.net.time`, the match clock), standings.
2. **Messages**: `ctx.net.send("throw", mapOf("x" to 3))` (a client sends to the host only; the host sends to one
   player with `to`, or to everyone, itself included) and `ctx.net.on("throw") { from, payload -> }`. The host
   checks a request before it acts on it. Register `on` once the game is online (`ctx.net.isOnline`).
3. **Input**: on the host, `ctx.net.input(player.id)` reads that player's `netActions` like `ctx.input`
   (`action`, `isActionDown`, `wasActionPressed`); for the local player it is `ctx.input`. Elsewhere it is null.

Values sent: null, booleans, numbers, text, vectors (as `{x, y, z}`) and lists or string-keyed maps of those, at most
1000 bytes each. Names and keys starting with `skate.` belong to the engine.

## Replicated objects

- An entity with a `NetworkIdentity` replicates its Transform from the host. Scene objects are matched on every peer;
  `ctx.net.spawn("Prefabs/Kart.prefab", owner = id, position = p)` (host only) spawns for everyone,
  `ctx.net.despawn(entity)` removes.
- **Server authority** (default): the host moves it, from the players' input. Good for anything the host judges.
- **Owner authority** (`NetworkIdentity` authority `OWNER`): the owner simulates it with full physics and no input lag
  (vehicles); the host refuses uploads faster than `maxOwnerSpeed`. `ctx.net.isMine(entity)` tells the owner,
  `ctx.net.owner(entity)` the owner's id, `ctx.net.setOwner(entity, id)` (host) hands it over. Hits on someone else's
  entity go through the host as a message to its owner.
- **Replicated script fields**: a project script declares them with its data component,
  `hooks.component("Racer", mapOf("lap" to 0, "finishMs" to 0), replicated = listOf("lap", "finishMs"))` (Lua:
  `hooks.component("Racer", { lap = 0, finishMs = 0 }, { "lap", "finishMs" })`). The authority's values reach every
  player, reliably and only when they change, on entities with a `NetworkIdentity`.

## Leaderboards

```kotlin
ctx.leaderboards.submit("race.time", timeMs) { r -> if (r.improved) showRank(r.rank) }
ctx.leaderboards.top("race.time", 10) { result -> showBoard(result.entries, if (result.online) "Online" else "Local") }
```

- `aroundMe(board, range)`, `name` and `setName(name)` (the player's display name) complete it. Entries have `rank`,
  `name`, `score`, `isMe`, `details`.
- Without the service (offline, down, or no `serviceUrl`) the same calls answer from a local board, `online` false:
  label it "Local". Offline scores are queued and sent the next time the service answers. Never block on a call.
- The install's identity on the service (for scores and hosting by code) is made and renewed by the engine: one per
  service address and game, kept in `online-identity.json` in the player's folder. When the service says that it does
  not know it (its database was reset), the engine registers again and repeats the call; the old online scores are gone.
  A timeout, a server error or a ban never replaces it. Scripts do nothing for this and never see the token.
- In an online match the host computes the times and shares them; each game submits **its own** player's score.

## Steam

With Steam running and `transport` `AUTO`, codes are Steam lobbies and traffic goes through Steam's relay.
`ctx.net.findGames(mapOf("mode" to "race")) { games -> }` lists `"public"` games (with the host's `tags`), and
`ctx.net.joinGame(game)` joins one. `ctx.net.invite()` opens Steam's invite dialog; an accepted invite raises
net.inviteAccepted (`id`, `joined`): in a game, `leave()` then `ctx.net.joinLobby(id)`. Steam app settings are in
skate-ship.

## Worked example

Declares the net actions and a time board, then runs the main scene with a host and one client (`skate batch .
online.jsonl`). The two actions must exist in the project's input actions (skate-project).

```jsonl
{"op": "project.setNetConfig", "args": {"config": {"maxPlayers": 4, "port": 27015, "netActions": ["move", "jump"]}}}
{"op": "project.setOnlineSettings", "args": {"settings": {"serviceUrl": "", "gameId": "", "leaderboards": [{"id": "race.time", "order": "ascending", "minScore": 1000, "maxScore": 600000, "display": "timeMs"}]}}}
{"op": "project.validate", "args": {}}
{"op": "scene.run", "args": {"scene": "MainScene", "frames": 120, "clients": 1}}
```

## Testing

- `skate run . --scene MainScene --frames 600 --clients 1 [--latency 80] [--loss 0.05]` (the `scene.run`
  operation with `clients`): a host and N clients of the scene in one process, no sockets, stepped together. It
  reports `PASS`/`FAIL` lines under `net` (every client connected, sees every player, loaded the host's scene) and
  fails on a `FAIL`. The game module (`Code/`) installs on every peer; project scripts and the input timeline run on
  the host only.
- In such a run every peer has its own `ctx.net` session, already hosting or joined: `ctx.net.isHost` is true on the
  host only, `ctx.net.shared`, messages, `ctx.net.spawn` and `ctx.net.despawn` work as in the exported game.
- Keep the check as a scenario file, so `skate test .` runs it (skate-testing): `clients` (with `latencyMs`, `loss`)
  plays the host and its clients, and `passEveryPeer` under `expect` lists the `PASS` lines each of them must log.
  `{"scene": "Test_Lobby", "clients": 2, "latencyMs": 60, "loss": 0.03, "frames": 600, "expect": {"passEveryPeer": ["TEST Lobby"]}}`
- Test leaderboards without the live service: a headless run never calls the project's `serviceUrl`. With no
  `SKATE_ONLINE_URL` a local board answers (`online` false: assert on the "Local" path). To test the online path,
  start a fake service (the `/v1` routes of `docs/online-service.md`) and set `SKATE_ONLINE_URL` to it for the run.
  A callback runs the frame after its call, so run enough frames (`--frames 5` or more) before you check it. With
  `clients`, the host owns the client and the clients share it.
- Test offline too: a plain `scene.run` is a one-player game (the host). A script that only works online is a bug.
- The real check is two builds: export (skate-ship), host on one computer, join from another by LAN address, then by
  code, then pull the network cable and check the board says "Local".

## Common mistakes

- `netActions` that differ between builds, or `ctx.net.input` read for an action not in `netActions` (it reads 0).
- A client writing `ctx.net.shared` (refused) or moving a server-authority entity (the host's Transform wins).
- Submitting other players' scores from the host: each game submits its own.
- A board that is not declared in the Online settings: every submit is refused.
- Telling players to "just join": the host must forward the UDP port, unless both play the Steam build.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
