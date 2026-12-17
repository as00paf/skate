# NET-22: Online play for game makers (script API, user doc, online leaderboard)

Status: **awaiting design approval**. No code until approved. Author: `skate-online`, 2026-12-17.
Source: CrashBang! gap G5 (`../crashbang docs/design.md` §4.3, owner answers 2026-12-17: the slice's leaderboard waits
for this task, CB-4 adds it). Architecture: `docs/design/NET-01.md` (client-server, server authority, 60 Hz tick,
20 Hz snapshots, 16 players). Paths: `engine/net/**` and `engine/platform/**` under `engine-runtime` /
`engine-desktop`.

## 1. Problem

The net layer exists (`Transport`, `DatagramTransport` over UDP and Steam P2P, `ReplicationServer/Client`,
`ClientPredictor`, `LobbySession`, `PlatformServices.lobbies/leaderboards`), but **no game can reach it**:

- Only tests and the loopback prediction demo create a `ReplicationServer`. Editor Play and the exported game never
  start a session, and nothing keeps one alive across scene loads.
- Scripts have no `ctx.net` and no `ctx.leaderboards`. Script-component state, messages and per-player input do not
  cross the network.
- Clients cannot spawn what the server spawns: `ReplicationClient` takes a `spawner` lambda that nothing supplies, and
  scripts cannot spawn prefabs yet (SCR-43).
- NET-03 prediction needs a step that does not use Bullet. CrashBang's GT is a Bullet raycast vehicle
  (`VehicleComponent`), so its players would see their own input lag by RTT + 100 ms.
- `Leaderboards` has `submitScore`/`fetchTop` only: no player names, no "around me" or friends view, no rank after a
  submit, no extra details, and the no-op fallback forgets everything on exit.
- The AI kit documents only `project.setNetConfig`, `NetworkIdentity` and `NetState` (skate-ship).

CrashBang needs: **Online Time Trial** (2-8 racers on one mountain, collisions and attacks, ranked by time, times go
to the leaderboard), **Last One Standing** (2-16 racers, singles or duos sharing a GT, eliminations, an avalanche
chasing the pack), and an **online leaderboard per mountain and mode**.

## 2. Goals / non-goals

Goals
- A game maker writes online modes in scripts only (Kotlin, Lua, TypeScript): host, join (code, lobby list, address),
  lobby with ready flags, a synchronized match start and scene switch, a player list, shared match state, per-entity
  replicated script fields, messages, per-player input, and spawning player prefabs.
- **The same script runs offline.** Offline, `ctx.net` reports one local player who is the host, so a mode written
  for online works in single player without branches.
- Physics-driven players (vehicles, ragdolls) feel responsive.
- Online leaderboards (Steam) with a persistent local fallback behind one API.
- A user doc (AI kit skill + `script-api.md`), a Feature Showcase demo, and a way to test with two instances.

Non-goals (v1)
- Host migration (the match ends when the host leaves), dedicated server export and non-Steam join codes (**NET-20**),
  voice chat, anti-cheat beyond host checks, Steam trusted leaderboard writes (need the Steam Web API publisher key),
  leaderboard ghost attachments (Steam UGC), more than one local player per online client (split-screen online),
  matchmaking by skill.

## 3. Script API (`ctx.net`)

Engine side: `engine/net/session/` (`NetSession`, `NetPlayers`, `SharedState`, `NetMessages`). Script facades are in
`scripting/api` (SCR) and their implementation is in `engine/net` (NET). Names below are the Kotlin ones. Lua and TS
use the same names (`ctx.net.host({...})`).

### 3.1 Session

```kotlin
interface ScriptNet {
    val status: String             // "offline", "hosting", "joining", "connected", "failed"
    val failure: String?           // reason when status == "failed" or after a disconnect
    val isOnline: Boolean          // false offline and while joining
    val isHost: Boolean            // true offline: the local game is its own host
    val code: String?              // join code of the hosted lobby (Steam), null otherwise
    val time: Double               // match clock in seconds, the host's tick; clients use their estimate of it

    fun host(options: Map<String, Any?> = emptyMap()): Boolean   // maxPlayers, visibility ("public"|"friends"|"code"), tags
    fun join(code: String): Boolean
    fun joinAddress(address: String): Boolean                    // "203.0.113.5:27015", direct UDP
    fun findGames(tags: Map<String, String> = emptyMap(), onResult: (List<NetGameInfo>) -> Unit)
    fun joinGame(game: NetGameInfo): Boolean
    fun leave()

    var acceptingPlayers: Boolean  // host: refuse new joins (true in the lobby, false after startMatch by default)
    fun loadScene(name: String): Boolean   // host: everyone loads the scene; offline it is ctx.scene.load
    // players, shared, messages, input and spawn below
}
data class NetGameInfo(val id: Long, val hostName: String, val players: Int, val maxPlayers: Int, val tags: Map<String, String>)
```

- `host`/`join*` return false on misuse (already in a session, bad address) and log why. The result arrives as the
  events `net.hosted`, `net.connected`, `net.failed {reason}`, `net.disconnected {reason}` on `ctx.events`.
- `tags` are lobby data (`mode=timetrial`, `mountain=bluebird`) shown in `findGames` and used as its filters.
- `loadScene`: the host sends a reliable `SceneLoad(name, epoch)`. Every peer loads it. Objects of the old epoch are
  dropped. The host gets `net.sceneReady` once every player reported loaded (or after `sceneReadyTimeoutS`, 20 s,
  players who did not load are dropped). The session and its systems survive the load the same way
  `PlatformRuntime` keeps `PlatformSystem` across runs.

### 3.2 Players

```kotlin
val players: List<NetPlayer>      // join order; offline [local]
val localPlayer: NetPlayer
fun player(id: Int): NetPlayer?
data class NetPlayer(val id: Int, val name: String, val isLocal: Boolean, val isHost: Boolean,
                     val pingMs: Int, val ready: Boolean, val data: Map<String, Any?>)
fun setReady(ready: Boolean)
fun setPlayerData(key: String, value: Any?)   // own player only: cosmetics, team, chosen GT
```

- Player id 0 is the host (`SERVER_OWNER`), clients get the server's `clientId`. Names come from the platform
  (Steam persona) or `Hello.name`, which is `PlatformServices.localUserName` or the `name` option of `host`/`join`.
- Events: `net.playerJoined {id}`, `net.playerLeft {id, reason}`, `net.playerChanged {id}`.
- Player data and ready flags are written by their owner, relayed by the host, and readable by all. Duos: two players
  write `team` = the same value.

### 3.3 Replicated script state

Three tools, each for one kind of state:

1. **Shared match state** `ctx.net.shared: MutableMap<String, Any?>`: written by the host only (client writes are
   refused and logged), read by everyone. Race phase, countdown start time, mountain, standings, avalanche distance.
   Each changed key goes once per tick as a reliable `SharedSet(key, value)`. Late joiners get every key. Changes
   arrive as `net.shared {key}`.
2. **Replicated script-component fields.** A project script declares which fields of its component replicate:
   `hooks.component("Racer", fields, replicated = listOf("lap", "alive", "timeMs"))`. The host's values replicate
   with the entity, reliably, and only when changed, so they reach late joiners and survive loss. With owner
   authority (§4) the owner's values replicate instead. `NetState` stays for 8 interpolation-free ints in snapshots.
3. **Messages**: one-off events, reliable and ordered.
   ```kotlin
   fun send(name: String, payload: Any? = null, to: Int? = null)   // client: to the host only; host: one player or all (null)
   fun on(name: String, handler: (from: Int, payload: Any?) -> Unit)
   ```
   A client sends requests ("throw snowball at x"). The host validates them in script and answers or broadcasts
   ("racer 3 out"). The host can also send to itself, so offline code paths are the same.

Values: null, Boolean, Int/Long, Float/Double, String, and lists or string-keyed maps of those (the `ctx.saves.data`
types). The codec (`NetValueCodec`, on `NetWriter`) is deterministic: fixed type tags, varints, map keys written in
sorted order. One value is at most `MAX_MESSAGE_PAYLOAD` (1000 B), and a bigger one is refused with a log line.
Shared-state keys are sent separately, so the whole map can be larger.

### 3.4 Per-player input

`ctx.net.input(playerId): ScriptInput?` reads that player's actions on the host: `action`, `isActionDown`,
`wasActionPressed`, the same as `ctx.input` (and INP-34's `ctx.input.player(n)`). Every client samples the actions
listed in the project net config (`netActions`, e.g. `cb.steer`, `cb.throw`) once per fixed step and sends them on the
NET-03 input channel (axis quantized to 1/127, buttons as bits, ≤ 200 B). `ctx.net.input(localPlayer.id)` is
`ctx.input`. Server-authority entities are driven this way. Owner-authority entities (§4) are driven locally and use
messages for actions the host must judge.

### 3.5 Spawning

```kotlin
fun spawn(prefab: String, owner: Int = 0, position: Vector3f? = null, rotation: Vector3f? = null): ScriptEntity?  // host only
fun despawn(entity: ScriptEntity): Boolean
fun owner(entity: ScriptEntity): Int?      // null when not replicated
fun isMine(entity: ScriptEntity): Boolean  // owned by the local player (offline: always true)
```

- The host spawns through SCR-43's prefab spawn and `ReplicationServer.spawn(go, prefabId, owner)`. `NetSession`
  supplies the client `spawner`, which spawns the same prefab id. Offline, `spawn` is SCR-43's spawn.
- **Scene objects** with a `NetworkIdentity` (moving obstacles, a GT parked in the scene) are adopted by both sides at
  `SceneLoad`. Their net id comes from the scene entity id, so they are not spawned twice.
- On clients, replicated entities that the client does not own get their rigid bodies switched to kinematic and are
  driven by interpolation. Scripts on them still run, and `isMine` tells them apart.

## 4. Authority: owner-authoritative movement (decision Q1)

Bullet is not deterministic across machines (NET-01 §2), so a vehicle cannot be predicted with NET-03. Proposal:
`NetworkIdentity.authority = SERVER | OWNER` (default `SERVER`, so NET-01's behavior is unchanged).

- `OWNER`: the owning client simulates the entity with full physics and sends its Transform, linear and angular
  velocity and replicated fields at the snapshot rate (20 Hz, sequenced channel). The host applies them to its copy
  (kinematic). Everyone else interpolates the entity like any remote object. The owner sees no input lag.
- The host stays authoritative for **rules**: gates, timer, hits, steals, eliminations, scores. It checks each owner
  update: speed above `maxOwnerSpeed` (project net config, default 80 m/s) or a jump above `maxOwnerJump` (10 m) per
  update is refused. The host then sends the last accepted pose back, and the owner snaps to it.
- Hits on someone else's entity go through the host: `ctx.net.send("knock", {impulse}, to = owner)`, and the owner's
  script applies the impulse. Collisions between two GTs: each owner collides with the kinematic proxies of the others
  locally (good enough for arcade racing; the doc states it).
- Steals (CrashBang GT steal): `ctx.net.setOwner(entity, playerId)` (host only) transfers ownership. The new owner's
  body becomes dynamic from the last replicated pose and velocity.
- Lag compensation (`rewound`) keeps working: it rewinds every non-owned Transform, owner-authority ones included.

Owner authority trusts the client with its own position. That is accepted in the NET-01 non-goals (no anti-cheat
beyond server checks), but it is a change to NET-01's "server owns all state" rule, so it needs approval.

## 5. Online leaderboards (`ctx.leaderboards`, decision Q2)

```kotlin
interface ScriptLeaderboards {
    val isOnline: Boolean    // true when backed by Steam
    fun submit(board: String, score: Int, details: List<Int> = emptyList(), onDone: (LeaderboardSubmit) -> Unit = {})
    fun top(board: String, count: Int = 10, onResult: (List<ScriptLeaderboardEntry>) -> Unit)
    fun aroundMe(board: String, range: Int = 4, onResult: (List<ScriptLeaderboardEntry>) -> Unit)
    fun friends(board: String, onResult: (List<ScriptLeaderboardEntry>) -> Unit)
}
data class ScriptLeaderboardEntry(val rank: Int, val name: String, val score: Int, val isMe: Boolean, val details: List<Int>)
data class LeaderboardSubmit(val ok: Boolean, val rank: Int, val improved: Boolean)
```

- **Boards are declared** in the project's Steam settings: `leaderboards: [{id: "bluebird.timetrial", order:
  "ascending", display: "timeMs"}]`. The declaration gives the sort order (ascending for times) and display format,
  validates board names in scripts, and gives the list of boards to create in Steamworks. CLI/MCP:
  `project.setSteamSettings` gains the field (rule 15, same `SteamSettings` code). One board per mountain and mode is
  a naming convention (`<mountain>.<mode>`), not engine logic.
- **Steam backend**: the existing `SteamPlatformServices.leaderboards`, extended to `GlobalAroundUser` and `Friends`
  requests, up to 64 detail ints, the rank from `onLeaderboardScoreUploaded` (`globalRankNew`, `scoreChanged`), and
  names from `SteamFriends.getFriendPersonaName`. Uploads keep the best score (`KeepBest`).
- **Local fallback** (no Steam: DRM-free builds, Android, editor without Steam): the same API, kept in the game's save
  data under `leaderboards/<board>` (top 100 per board, name = local player name), so scores persist across runs.
  `isOnline` is false and the game can label the board "Local".
- **Online matches**: Steam lets a user upload only their own score, so each client submits its own time. In online
  modes the time is the host's: the host broadcasts final times (`shared` or a message) and each client submits what
  the host computed.
- `PlatformServices.Leaderboards` grows the same operations (`fetch(board, request, range)`, entries with name and
  details, submit result). `NoOpPlatformServices` gets the persistent store through a small `LeaderboardStore`
  interface that the runtime binds to the game's saves.

## 6. Joining, codes and NET-20 (decision Q3)

- **Steam** (`usesPlatform`): `host(visibility = "code")` creates an **invisible** lobby (`LobbyType.Invisible`, not in
  the public list), generates a 6-letter code (Crockford base32, no 0/O/1/I) and sets it as lobby data `skate_code`.
  `join(code)` runs a lobby list request with the string filter `skate_code == code` and joins the result.
  `"public"` lobbies show up in `findGames`, `"friends"` lobbies can be joined from the Steam friends list and
  overlay invites (`GameLobbyJoinRequested` → `net.inviteAccepted`, the game decides when to join). steamworks4j 1.9
  has `LobbyType.Invisible`, `addRequestLobbyListStringFilter` and the friends API (checked in the jar).
  **⚠ UNVERIFIED**: that invisible lobbies are found by string filters. A spike against a real Steam app comes first
  in slice 22b. If they are not found, the fallback is a public lobby with the code filter and a `skate_hidden` tag
  that `findGames` filters out.
- **No Steam** before NET-20: `joinAddress("ip:port")` only. `host` returns the local addresses to show
  (`ctx.net.addresses`). `join(code)` fails with "join codes need Steam or NET-20".
- **NET-20** adds non-Steam codes (relay or rendezvous) and the dedicated server export. It plugs a
  `JoinCodeResolver` into `NetSession` (`publish(code, address)` / `resolve(code)`), and the script API stays the
  same. NET-22 defines that interface and the Steam implementation. NET-20's dedicated server runs the same host
  scripts headless (`isHost` true, no local player: `localPlayer` is null there, the doc says so).

## 7. Testing a multiplayer game

- **Headless (agents, CI)**: `NetTestHarness` (engine/net, test fixtures) runs one host and N clients of the same
  scene in one JVM over `InMemoryNetwork` (configurable latency and loss), without rendering, stepping every world
  in lockstep. CLI `scene.run --clients N` (CLI slice) exposes it for scenario scripts (`PASS` lines), so the AI
  kit's skate-testing can check "two racers finish, both times on the board".
- **By hand** (decision Q4): editor Play gets a **Network** choice: Offline (default), Host, or Join `127.0.0.1`. A
  **Launch client** button starts a second game instance of the open project (the run lane's player) that joins the
  editor's Play session. Two windows on one machine, so the human tests without a second PC or Steam account.

## 8. Slices

| Slice | Owner | Content | Deps |
|---|---|---|---|
| 22a | NET | `NetSession` (host/join/leave over `LobbySession`, lifetime across scene loads, `SceneLoad` epochs and `sceneReady`), players and ready flags, `NetValueCodec`, `shared`, messages, match clock; offline mode. Unit tests over `InMemoryNetwork`. | - |
| 22b | NET | Steam codes: 22b-0 spike (invisible lobby + string filter), then codes, `findGames` tags, invites, `JoinCodeResolver` interface. `Lobbies` gains create-with-data and filtered list. | 22a |
| 22c | NET (+PHY) | `NetworkIdentity.authority`, owner pose upload and host checks, `setOwner`, client spawner from prefab ids, scene-object adoption, kinematic proxies. | 22a, SCR-43; `NEEDS PHY` runtime kinematic switch if `RigidBody3D` lacks one |
| 22d | NET (+INP) | `netActions` in `NetConfig`, action sampling and `ctx.net.input(player)` on the host. | 22a, INP-34 API shape |
| 22e | NET | Leaderboards: extended `Leaderboards` (fetch kinds, names, details, rank), Steam implementation, persistent local store, board declarations in `SteamSettings` (+ `project.setSteamSettings` field, same code). | - (can go first) |
| 22f | SCR | `ctx.net` and `ctx.leaderboards` facades in Kotlin, Lua and TS, `hooks.component(..., replicated)`; `script-api.md` regenerated. Implementation stays in `engine/net`. | 22a (net part), 22e (leaderboard part) |
| 22g | CLI + EDT | `NetTestHarness` behind `scene.run --clients N`; editor Play Network choice and Launch client. | 22a, 22c |
| 22h | SMP (+NET review) | AI kit skill `skate-online` (host, join, lobby, shared state, owner authority, leaderboards, testing) replacing the net paragraph of skate-ship; Feature Showcase demo "Online": a two-player loopback race with shared countdown, a replicated `Racer` field and a local leaderboard panel; `docs/testing/NET-22.md`. | 22f, 22g |

Order for CrashBang: **22e + the leaderboard half of 22f first** (CB-4 needs only the leaderboard), then 22a → 22c
→ 22b/22d → the net half of 22f → 22g → 22h. Each NET slice ships unit tests (codec golden bytes, session state
machines with a fake clock, owner checks, leaderboard store) and no sockets.

## 9. Breaking changes / cross-domain needs

- No breaking change. `NetworkIdentity` gains `authority` (default `SERVER`; scenes without it load unchanged).
  `Leaderboards` gains methods with defaults so other implementations keep compiling. Protocol version 3 (new message
  types `SCENE_LOAD`, `SHARED_SET`, `NET_MESSAGE`, `PLAYER_INFO`, `OWNER_STATE`, `OWNER_CHANGE`), and `LobbySession`
  already refuses a protocol mismatch.
- SCR: facades and `hooks.component(replicated)` (22f). PHY: runtime kinematic switch for replicated bodies (22c),
  if not already there. INP: `ctx.net.input` matches the INP-34 per-player shape (22d). CLI: `scene.run --clients`,
  `project.setSteamSettings` leaderboards field. EDT: Play Network choice and Launch client. SMP: kit skill and
  Feature Showcase demo (rule 9, rule 12).

## 10. Questions for the human

1. **Authority for physics-driven players** (vehicles, ragdolls): (a) **recommended**: owner-authoritative movement as
   an opt-in per entity (§4). Responsive, the host still owns the rules, but a client can lie about its own position
   within the speed and jump checks. (b) Server authority only: no cheating on position, but every racer drives with
   RTT + 100 ms of input lag, which is not playable for a racer.
2. **Online leaderboard backend**: (a) **recommended**: Steam leaderboards when Steam runs, a persistent local board
   otherwise, one API (§5). (b) Steam only (no board without Steam). (c) An engine-hosted web leaderboard service
   (works on Android and DRM-free builds, but needs a server we run and pay for, plus accounts and moderation).
3. **Joining without Steam until NET-20 lands**: (a) **recommended**: join by address (`ip:port`) only, codes are
   Steam-only for now. (b) Also add LAN discovery (UDP broadcast on the local network) in NET-22, so two PCs on one
   network find each other without typing an address.
4. **Testing by hand**: (a) **recommended**: editor Play Host/Join plus a Launch client button that opens a second
   game window (§7). (b) Headless harness only. The human tests online with two exported builds or two PCs.
