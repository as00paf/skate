# NET-22: Online play for game makers (script API, user doc, online leaderboard)

Status: **revised after the human's answers (2026-12-17), awaiting design approval**. No code until approved.
Author: `skate-online`, 2026-12-17.
Source: CrashBang! gap G5 (`../crashbang docs/design.md` §4.3, owner answers 2026-12-17: the slice's leaderboard waits
for this task, CB-4 adds it). Architecture: `docs/design/NET-01.md` (client-server, server authority, 60 Hz tick,
20 Hz snapshots, 16 players). Paths: `engine/net/**` and `engine/platform/**` under `engine-runtime` /
`engine-desktop`, plus a new service module `services/online/` (§5).

## 0. Decisions (human, 2026-12-17)

| Q | Decision | Where |
|---|---|---|
| Q1 Authority | **(a) Owner-authoritative movement**, opt-in per entity, as proposed. | §4 |
| Q2 Leaderboards | **Our own web service** on the human's render.com account: submit, top, around-me, per-board declaration and sort order, display names, per-IP rate limits, score bounds per board, anonymous install id + name, no accounts. `ctx.leaderboards` uses it. The persistent local board is only the offline fallback. | §5, §6 |
| Q3 Joining without Steam | **IP with a default port** (configurable in `NetConfig`) and **our own join codes** resolved by the same service. Steam lobby codes stay for Steam builds. | §7 |
| Q4 Testing by hand | **No Launch-client button, no editor Host/Join.** The human tests on a second machine with two builds. `NetTestHarness` and `scene.run --clients` stay for agents. | §8 |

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
- The only online leaderboard is Steam's (`PlatformServices.leaderboards`, top N without names): nothing for
  DRM-free or Android builds, and the no-op fallback forgets everything on exit.
- Without Steam, a client can only join by typing an address; there are no join codes.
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
- Online leaderboards from our own service, the same board for Steam, DRM-free and Android builds, with a persistent
  local fallback when there is no network.
- Joining without Steam: by address, or by a short code from our service.
- A user doc (AI kit skill + `script-api.md`), a Feature Showcase demo, and a headless way for agents to test several
  players.

Non-goals (v1)
- Host migration (the match ends when the host leaves), dedicated server export (**NET-20**), a traffic relay for
  hosts behind NAT without port forwarding (§7.3), voice chat, anti-cheat beyond host checks and the service's
  abuse limits, player accounts, leaderboard ghost attachments, more than one local player per online client
  (split-screen online), matchmaking by skill.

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
    val code: String?              // join code of the hosted game (Steam lobby or service, §7), null otherwise
    val time: Double               // match clock in seconds, the host's tick; clients use their estimate of it

    fun host(options: Map<String, Any?> = emptyMap()): Boolean   // maxPlayers, visibility ("public"|"friends"|"code"), tags
    fun join(code: String): Boolean                              // Steam lobby code or service code (§7)
    fun joinAddress(address: String): Boolean                    // "203.0.113.5" or "203.0.113.5:27015", direct UDP
    val addresses: List<String>                                  // host: local and public addresses to show players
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
  `findGames` lists Steam public lobbies only. Without Steam it returns an empty list (the service does not run a
  game browser in v1).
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
  (Steam persona) or `Hello.name`: the `name` option of `host`/`join`, else the player's leaderboard name (NET-41; a
  neutral `Player-XXXX` until chosen, never the computer's user name).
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

### 3.4.1 Built in 22d (NET-28)

- `NetConfig.netActions` (saved, at most `MAX_NET_ACTIONS` = 32, `withNetActions` trims, drops blanks and repeats).
  Every peer must list the same actions in the same order; a peer with a different list still decodes safely
  (missing actions read neutral).
- `engine/net/NetInputCodec.kt`: `NetActionFrame` and the payload `count:u8 down:bits pressed:bits analog:bits
  value:i8*`. A value (1/127 steps) is sent only when it is not what the down bit implies, so a button costs two bits
  (32 actions: at most 45 B). Golden-byte tested.
- `engine/net/session/NetInputs.kt`, `session.inputs.reader(playerId): InputReader?`: the local player's reader is the
  local input (`NetWorld.input`, a new last argument, default none); on the host a remote player's reader
  holds their last sampled actions (neutral until the first arrive; key, mouse and gamepad reads always false, like
  INP-34's player readers); null for unknown players and for other players on a client. 22h wraps it with
  `ReaderScriptInput` for `ctx.net.input(id)`.
- Clients sample once per fixed step after the session step and send on the NET-03 input channel; the host applies one
  input per client per step (`ReplicationServer.processInputs`). `wasActionPressed` on the host is true for one fixed
  step: the client derives presses from down transitions between samples, and a tap shorter than a step is latched at
  the frame (`NetSession.frame`) so it still arrives as one press. A session therefore owns the input channel: games on
  a `NetSession` do not also use NET-03 prediction.
- Not in this slice: `netActions` in the editor's Network settings and `project.setNetConfig` (EDT/CLI); the engine
  wiring of `NetWorld.input` to `InputSystem.reader` and `ctx.net.input` (22h).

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

### 3.6 Built in 22a (NET-25)

`engine/net/session/`: `NetSession` (facade: status, failure, code, `host`/`join`/`joinAddress`/`leave`, `loadScene`,
`time`, `addresses`, `acceptingPlayers`, `addListener` for the `net.*` events), `NetPlayers`, `SharedState`,
`NetMessages`, `SceneSync` (20 s ready timeout, a player whose load fails is dropped), `SessionHost`/`SessionClient`
on `ReplicationServer`/`ReplicationClient`, `SessionCodes` (publish on `host(visibility = "code")`, resolve on
`join(code)`, candidates tried in order), `NetSessionSystem` (fixed step) and `NetSessionFrameSystem` (interpolation),
registered on the engine's systems so they survive scene loads. `engine/net/NetValueCodec.kt`. Session traffic rides
the replication event channel (engine types 8..17); clients gained `ReplicationClient.sendEvent`, the server
`onEvent(type) { clientId, r }`, `admission`, `kick`, `rttMs` and `netIds`. Protocol version 3. Player ids follow join
order (host 0). `findGames`/`joinGame`, Steam codes (22b), spawning (22c) and input (22d) are not in this slice. The
wiring into the editor's Play mode, the exported game and `ctx.net` belongs to 22h.

### 3.7 Built in 22h part 2 (SCR-47)

`ctx.net` (`engine/scripting/api/ScriptNet.kt`) as in §3.1-§3.5, over `NetSession` (`runtime/NetBindings.kt`
`GameScriptNet`), in Kotlin, Lua (`host/LuaNet.kt`) and TypeScript (`ts-prelude.js`). Changes from §3:

- **Wiring.** `PlatformRuntime(net = engine::newNetSession)` creates a session with each run (editor Play, exported
  game), registers `NetSessionSystem`/`NetSessionFrameSystem` and publishes it as `Platform.session`; `stop` leaves it.
  `Engine.newNetSession` builds the `NetWorld`: scene loads go through `ScriptingSystem.requestScene` (the
  `ctx.scene.load` path), replicated prefabs spawn through the scripts' spawner (`ScriptNetEntities`), and the input is
  the input system's reader. `ScriptingSystem` forwards the session's events to `ctx.events`. Project scripts
  (`hooks.on`) do not receive them yet.
- **Invites.** `GameStartup.startPlatform(project, runtime, args)` joins `PlatformLaunch.connectLobby(args)`.
  `net.inviteAccepted`'s `id` is text, and so are `ScriptNetGame.id` and `joinLobby(id)`: Lua and JavaScript numbers
  cannot hold a Steam id exactly. `ctx.net.joinLobby(id)` and `invite()` are new script members (§3.1 lists
  `findGames`/`joinGame` only).
- **Replicated fields** ride the session's own tools, so `engine/net` did not change. The authority (the host; the
  owner with `NetAuthority.OWNER`) writes a component's changed fields to the shared state under
  `skate.fields/<netId>/<Type>` (host) or uploads them in a `skate.fields` message that the host accepts only from
  the entity's owner. Every other peer writes the received values into its copy (`NetFieldSync`, once per frame in
  `ScriptingSystem`). Shared keys and message names starting with `skate.` are hidden from scripts and refused.
- **Values**: vectors are sent as `{x, y, z}` maps; Lua tables and JavaScript objects become lists or string-keyed
  maps. Without a session (tools, tests) `ctx.net` is `NoScriptNet`: offline, its own host, online calls refused.
- **Not in this slice**: service join codes in the engine's session (`joinCodes` is null: hosting with
  `visibility = "code"` works with Steam lobbies only; LAN and address joins work everywhere); `net.*` events for
  project scripts.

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

Owner authority trusts the client with its own position, within the host's checks. Approved by the human (Q1). It
amends NET-01's "server owns all state" rule; slice 22c adds a note to NET-01 §15.

### 4.1 Built in 22c (NET-27)

- `NetworkIdentity.authority` (`NetAuthority.SERVER | OWNER`, saved, default `SERVER`). `NetConfig.maxOwnerSpeed`
  and `maxOwnerJump` with clamped edits (`withMaxOwnerSpeed`, `withMaxOwnerJump`). Protocol version 4. The note is
  NET-01 §16 (§15 was already the NET-03 notes).
- `engine/net/OwnerAuthority.kt`: `OwnerCodec` (velocities at 1/1024, zigzag varints), `OwnerChecks`, `OwnerTrack`,
  `simulatesLocally`. `ReplicationServer`: `adopt`, `setOwner`, `ownerVelocity`, `refusedUploads`, owner uploads with
  corrections, the host takes back a leaver's objects. `ReplicationClient`: owned objects are not interpolated,
  `sendOwnerStates` (at the snapshot rate), corrections and owner changes, `adopter` and `spawnGate` with
  `flushPendingSpawns`.
- `engine/net/NetBodies.kt`: `NetBodies` seam, `RigidBodyNetBodies` (the runtime kinematic switch is
  `IRigidBodyHandle.isKinematic`, already there: no PHY work needed).
- `engine/net/session/`: `NetWorld(loadScene, entities, bodies)` is `NetSession`'s second argument (it replaces
  the scene loader argument); `NetEntities` spawns by prefab id, despawns and lists the scene's NetworkIdentity
  objects. `session.objects` (`NetObjects`: `spawn`, `despawn`, `setOwner`, `owner`, `isMine`), wired by the internal
  `SessionObjectSync`.
- **Scene-object adoption**: the host adopts the scene's NetworkIdentity objects in guid order when it starts hosting
  and after each `loadScene`. The spawn message carries the object's guid, and clients find their own copy by guid
  (the net id is still allocated by the host). Spawns wait on clients until they joined and loaded the host's scene,
  so a late joiner does not spawn into the scene it is about to leave.
- Not in this slice: the engine's `NetEntities` over SCR-43's `SceneScriptSpawner` and the `ctx.net` facade (22h);
  `maxOwnerSpeed`/`maxOwnerJump` in the editor's Network settings and `project.setNetConfig` (EDT/CLI). Known
  limits: the host shows other players' owner-authority objects at the upload rate (20 Hz, smoothed only by the
  physics frame interpolation); after `leave` a client's proxies stay kinematic until the next scene load.


## 5. Skate online service (Q2, Q3)

A small HTTPS JSON service for **leaderboards** and **join codes**. It is not in the game traffic path (§7.3).

### 5.1 Stack and code location

- **Kotlin + Ktor 3** (Netty engine, kotlinx.serialization JSON, StatusPages, CallLogging), JVM 17. Rule 16 is met:
  no Python. Plain JDBC with HikariCP and the PostgreSQL driver, no ORM. Schema migrations are versioned SQL files in
  `src/main/resources/db/` applied at startup by a small runner (`schema_version` table).
- Code in **`services/online/`**, a **standalone Gradle build** (its own `settings.gradle.kts`). The Docker build
  then needs only that folder, not the engine, the assets or the native DLLs. The root `settings.gradle` adds
  `includeBuild("services/online")` so the herd builder and CI can run its tests (`NEEDS TLG`).
- The game client does not depend on the service code. Request and response bodies are duplicated as small DTOs on
  each side, and shared golden JSON fixtures (`services/online/src/test/resources/api/*.json`, also read by the
  engine's client tests) keep the two sides in step.
- Packages: `api` (routes, DTOs), `store` (`Store` interface, `PostgresStore`, `MemoryStore`), `limits` (rate limits,
  name and score checks), `codes` (join code registry).

### 5.2 Identity (no accounts)

- On first use the game calls `POST /v1/installs {gameId, name}` and gets `{installId, token}` (a random UUID and 32
  random bytes, base64). The service keeps only a SHA-256 hash of the token. Later writes send
  `Authorization: Bearer <token>`. Another player who knows an install id still cannot write its scores.
- The client keeps `name` and, per service address and game (NET-41), `installId` and `token` in an `online-identity.json` per game and per OS user, next to the
  player settings (bound by the game runtime), never in the project or the save slots.
- **Display name**: 3 to 16 characters (letters, digits, space, `_ - .`), trimmed, checked against a blocklist file in
  the service. Changed with `PUT /v1/installs/me/name`, at most 5 times a day. The default is the Steam persona name on
  Steam builds, otherwise `Player-XXXX`. The game calls `ctx.leaderboards.setName` (§6) from its own name entry.

### 5.3 Boards

- Declared in the project's new **Online** settings (§6.2) with `id`, `order` (`ascending` for times, `descending`
  for points), `minScore`, `maxScore` and `display` (`timeMs`, `number`).
- The service accepts only declared boards: games cannot create boards at runtime. Declarations reach the service
  through an admin endpoint protected by `ADMIN_TOKEN`. The human runs `skate online sync-boards <project>` (CLI,
  reads `SKATE_ONLINE_ADMIN_TOKEN` from the environment). That command creates the game id if needed and upserts its
  boards. Agents never hold or use that token.
- Each install keeps its best score per board. A tie ranks the earlier score first.

### 5.4 Endpoints (`/v1`, JSON)

| Method and path | Auth | Does |
|---|---|---|
| `POST /installs` | - | New anonymous install: `{gameId, name}` → `{installId, token}` |
| `PUT /installs/me/name` | install | Change the display name |
| `GET /games/{g}/boards` | - | Declared boards (the client checks board ids) |
| `POST /games/{g}/boards/{b}/scores` | install | `{score, details[≤8 ints]}` → `{rank, best, improved}`, keeps the best |
| `GET /games/{g}/boards/{b}/top?count=10` | - | Top entries (count ≤ 100): `{rank, name, score, details, isMe}` (`isMe` when a token is sent) |
| `GET /games/{g}/boards/{b}/around?range=4` | install | Entries around the caller's rank |
| `POST /games/{g}/codes` | install | Host registers `{port, protocol, lanAddresses, code?}` → `{code, publicAddress, ttlS}`; the optional `code` asks for the host's previous code back after it expired (given when free) |
| `PUT /games/{g}/codes/{code}` | install (the host) | Heartbeat: `204`, `404` when expired, `403` when another install holds the code |
| `DELETE /games/{g}/codes/{code}` | install (the host) | Unpublish |
| `GET /games/{g}/codes/{code}` | - | `{publicAddress, port, protocol, lanAddresses, yourAddress}` |
| `PUT /admin/games/{g}/boards/{b}`, `POST /admin/bans` | admin | Board upsert; ban an install or an IP |
| `GET /healthz` | - | Render health check |

### 5.5 Abuse limits

- **Per-IP token buckets** (in memory, single instance): installs 5/hour, score submits 30/min, name changes 10/hour,
  code registrations 10/hour, code lookups 60/min, reads 120/min. Over the limit: `429` with `Retry-After`. There are
  also **per-install** limits: 10 submits a minute. The client IP is the address Render's proxy appends to
  `X-Forwarded-For` (the rightmost entry), never a value the client sent. **⚠ UNVERIFIED**: Render's exact header
  behavior is checked when the service first deploys (22e).
- **Score sanity**: a score outside the board's `[minScore, maxScore]` gets `422` and is counted per install. After 5
  in a day, that install's writes are refused for 24 h. Bodies are at most 4 KB.
- Codes: 6 characters of Crockford base32 (about 10⁹ values). At 60 lookups a minute per IP, guessing a live code is
  impractical. Codes expire 90 s after the last heartbeat (the host sends one every 30 s).
- Bans through the admin endpoint. No accounts, no email, no personal data beyond the chosen name and the IP in the
  rate limiter's memory (the IP is not stored in the database).

### 5.6 Storage

**Render Postgres** (recommended over a disk): it survives deploys, Render backs it up, and the service stays
stateless. A Render persistent disk would tie the service to one paid instance, turn off zero-downtime deploys and
leave backups to us.

```
games(id text pk, created_at)
boards(game_id, id, sort_asc bool, min_score bigint, max_score bigint, display text, pk(game_id, id))
installs(id uuid pk, game_id, token_hash bytea, name text, created_at, last_seen, banned bool)
scores(game_id, board_id, install_id, score bigint, details text, updated_at, pk(game_id, board_id, install_id))
  index (game_id, board_id, score, updated_at)
```

Join codes live **in memory**: they are short-lived, and after a restart or deploy the host's next heartbeat
(a `404`) registers the same code again if it is still free. `MemoryStore` backs the unit tests.

### 5.7 Deployment to render.com

- `render.yaml` (Render Blueprint) at the repo root. The human creates the service once in the Render dashboard (New
  → Blueprint → this repo) and sets the secrets there. Agents never see or handle tokens.
  ```yaml
  services:
    - type: web
      name: skate-online
      runtime: docker
      plan: starter
      region: virginia
      branch: master
      dockerContext: ./services/online
      dockerfilePath: ./services/online/Dockerfile
      healthCheckPath: /healthz
      autoDeploy: true
      buildFilter:
        paths: ["services/online/**"]
      envVars:
        - key: DATABASE_URL
          fromDatabase: { name: skate-online-db, property: connectionString }
        - key: ADMIN_TOKEN
          sync: false          # the human types it in the dashboard
  databases:
    - name: skate-online-db
      plan: basic-256mb
      region: virginia
  ```
- `services/online/Dockerfile`: a multi-stage build (`gradle:8-jdk17` runs `installDist`, `eclipse-temurin:17-jre`
  runs it with `-Xmx320m` to fit 512 MB). Ktor listens on `$PORT`.
- Only commits to `master` that touch `services/online/**` deploy. The service URL (public, not a secret) goes into
  each game's Online settings. `docs/online-service.md` (22e) gives the human's setup steps: create the Blueprint, set
  `ADMIN_TOKEN`, run `sync-boards`, check `/healthz`.
- **Cost** (⚠ Render's public prices as I know them, to confirm on render.com/pricing at setup): web service
  **Starter $7/month** (512 MB, 0.5 CPU, always on) + **Postgres Basic-256mb about $6/month**, so **about $13/month**.
  The traffic (small JSON) stays inside the included bandwidth. Render's free tiers are not usable beyond a trial:
  the free web service sleeps after 15 min idle and takes up to a minute to wake, so the first join code or
  leaderboard request times out, and the free Postgres is deleted 30 days after creation (Q6).

### 5.8 Tests

Ktor `testApplication` (in-process, no sockets) over `MemoryStore`: every endpoint, auth, rate limits with a fake
clock, score bounds, ranking and ties, code TTL. `PostgresStore` SQL is kept portable (update-then-insert in one
transaction, no `ON CONFLICT`) and tested against embedded H2 in PostgreSQL mode. A smoke check against the deployed
service (`/healthz`, one submit, one top) is a human step in `docs/testing/NET-22.md`.

### 5.9 Built in 22e (NET-23)

`services/online/` (Ktor 3.0.1 on Netty, kotlinx.serialization, HikariCP and the PostgreSQL driver, logback):
`api` (routes, DTOs, `HttpError`), `store` (`Store`, `MemoryStore`, `PostgresStore`, `Migrations`, `JdbcSettings`),
`limits` (`RateLimiter`, `LimitsConfig`, `ViolationTracker`, `NameRules`, `ClientIpPolicy`), `codes`
(`JoinCodeRegistry`), `OnlineService`, `ServiceSettings`, `Main`. Dockerfile (`gradle:8.14-jdk17` runs `installDist`,
`eclipse-temurin:17-jre` runs `bin/online` as a non-root user, `-Xmx320m` in the start script), `render.yaml`,
`docs/online-service.md`, `docs/testing/NET-23.md`. Changes from the sections above:

- **Free plans** in `render.yaml` for the trial (human, 2026-12-17); the doc says how to leave them. The database
  has `ipAllowList: []` (private network only).
- **Extra routes**: `PUT /v1/admin/games/{g}` (a game with join codes and no board) and `GET /v1/ip` (the address
  the service sees, to check Render's `X-Forwarded-For` at the first deploy, §5.5's ⚠). The client address header and
  the proxy hop count are settings (`CLIENT_IP_HEADER`, `TRUSTED_PROXY_HOPS`), so a wrong guess is fixed in the
  dashboard without a deploy.
- **IP bans are stored** (`ip_bans` table): an in-memory ban would end at the free tier's next sleep. The rate
  limiter's IPs are still never stored. Name-change and invalid-score counts stay in memory (§5.5).
- **Times are epoch milliseconds** (`BIGINT`) and `token_hash` is hex text, to keep the SQL portable to H2.
- **One live code per install and game**: registering again replaces the install's previous code.
- Code heartbeats and unpublish have their own per-IP limit (30 a minute); admin requests 60 a minute per IP.
- Postgres in a container: not possible on the herd's build host (no Docker), so `PostgresStore` runs the shared
  `StoreContract` on H2 in PostgreSQL mode, as §5.8 planned. `DeploymentFilesTest` checks the Dockerfile against the
  `installDist` output (the test task runs it first) and that `render.yaml` holds no secret.

## 6. Leaderboards in scripts (`ctx.leaderboards`)

### 6.1 API

```kotlin
interface ScriptLeaderboards {
    val isOnline: Boolean          // false: the service is unreachable or not configured, the local board answers
    val name: String               // the player's display name
    fun setName(name: String, onDone: (Boolean) -> Unit = {})
    fun submit(board: String, score: Int, details: List<Int> = emptyList(), onDone: (LeaderboardSubmit) -> Unit = {})
    fun top(board: String, count: Int = 10, onResult: (LeaderboardResult) -> Unit)
    fun aroundMe(board: String, range: Int = 4, onResult: (LeaderboardResult) -> Unit)
}
data class ScriptLeaderboardEntry(val rank: Int, val name: String, val score: Int, val isMe: Boolean, val details: List<Int>)
data class LeaderboardResult(val online: Boolean, val entries: List<ScriptLeaderboardEntry>)
data class LeaderboardSubmit(val ok: Boolean, val online: Boolean, val rank: Int, val improved: Boolean)
```

- Client: `engine/net/online/OnlineServiceClient` over `HttpURLConnection`, which works on desktop and Android
  (`java.net.http` does not exist on Android). One worker thread, 5 s connect and 10 s read timeouts. Results are
  queued and delivered on the main thread by an `OnlineSystem` pump, the same way `PlatformSystem` does it.
- **Offline fallback** (no network, service down, or no service URL): the same calls answer from a local board in
  the save data (`leaderboards/<board>`, top 100, own name), with `online = false` so the game can label it "Local".
  Offline submits are also queued (up to 50, in the identity file) and sent the next time the service answers.
- Online matches: the host computes the times and broadcasts them. Each client submits its own result with its own
  token, so the host never writes for other players.
- One board per mountain and mode is a naming convention (`bluebird.timetrial`), not engine logic.

### 6.2 Project Online settings

`OnlineSettings` in the project file: `serviceUrl`, `gameId`, `leaderboards[]` (§5.3). Editor Project Settings shows
it, and CLI/MCP get `project.setOnlineSettings` through the same settings code (rule 15). Boards move here, not into
`SteamSettings`.

### 6.2.1 Built in 22f (NET-24)

`engine/net/online`: `OnlineSettings` (`serviceUrl`, `gameId`, `leaderboards[]` of `OnlineBoard`, `issues()`) and
the `OnlineConfig` holder (settings and the player's data folder), `HttpOnlineHttp` (`HttpURLConnection`, a
`WakePolicy`: 5 s connect, 20 s read, connection failures and 502-504 retried for up to 75 s with 1-15 s pauses),
`OnlineServiceClient` (install, rename, boards, submit, top, around; `OnlineResult` with `OnlineFailure` kinds),
`OnlineIdentity`/`OnlineIdentityStore` (`online-identity.json`: name, the install id, token and pending rename per service address and
game, queued scores), `LocalLeaderboards` (`online-local-boards.json`, 100 best per board), `OnlineLeaderboards`
(`GameLeaderboards`), `Online` (the instance across runs) and `OnlineBoardSync` (the admin upserts behind
`skate online sync-boards`). `PlatformRuntime.start` starts `Online` and `PlatformSystem` pumps its callbacks.
Changes from §6.1:

- **Scores are `Long`** in the engine API, as on the service (`timeMs` boards). The script facades (22h) may expose
  `Int`.
- **The local board is its own file**, not save data: a leaderboard is not a save slot and must not change when the
  player loads another slot. Both files live in the game's folder for the OS user (`%APPDATA%\<game>`).
- **A call waits at most 8 s** for the service, then the local board answers (`online = false`) and the service is
  retried in the background (30 s, doubling up to 5 min) until the queue is sent. After a failure, calls answer
  locally at once until the next retry, so an offline game never waits.
- **The queue keeps the best pending score per board** (the service keeps only the best), up to 50 boards.
- `aroundMe` on the local board pages around the latest score (every local entry is the player's).
- A `401` (the service's database was reset) registers the install again and resends; `403`, `404` and `422` drop
  the queued score with a log line. Scores out of the declared bounds are refused before any request.
- Not yet wired: `Project.online` and setting `OnlineConfig` when a project opens (ECS), the editor panel (EDT),
  `project.setOnlineSettings` and `skate online sync-boards` (CLI), `ctx.leaderboards` (SCR, 22h). The tests use an
  in-process fake of the routes and the golden fixtures; the engine's tests cannot load the service's Ktor app
  without a test dependency on the included build (TLG).

### 6.2.2 Built in 22h part 1 (SCR-46)

`ctx.leaderboards` (`engine/scripting/api/ScriptLeaderboards.kt`) as in §6.1, over `Online.leaderboards`
(`ScriptServices.leaderboards`, `runtime/LeaderboardBindings.kt`), in Kotlin, Lua (`host/LuaLeaderboards.kt`) and
TypeScript (`ts-prelude.js`). Changes from §6.1:

- The result types are `ScriptLeaderboardResult` and `ScriptLeaderboardSubmit` (plain classes, not data classes), so
  they do not clash with the engine's `LeaderboardSubmit` and the API index lists no `copy`/`componentN`.
- Scores are `Int` for scripts; a service score outside the `Int` range is clamped.
- A callback runs only while the script that made the call is alive and not reloaded since; an exception in it fails
  the script with its file and line, like an event handler.
- Lua and TypeScript may leave out the optional arguments before the callback (`top(board, fn)`,
  `submit(board, score, fn)`).

### 6.3 Steam leaderboards: dropped as a script backend (recommended, Q5)

One board per game across Steam, DRM-free and Android builds needs one backend. Steam boards would split the
players and add a second set of names and limits. `ctx.leaderboards` uses only the service and the local fallback.
`PlatformServices.leaderboards` and its Steam code stay as they are (not removed, no new work). Steam builds still
use the Steam persona name as the default display name.

## 7. Joining

### 7.1 By address (all builds)

`joinAddress("203.0.113.5")` uses `NetConfig.port`. `"203.0.113.5:27016"` and `"[2001:db8::5]:27015"` override it.
**Default port: UDP 27015**: it is already `NetConfig.port`'s default and appears in the kit and the Project
Settings. A project changes it there (`project.setNetConfig`). The host shows `ctx.net.addresses` (LAN addresses and,
when the service answered, the public one).

### 7.2 Service join codes (builds without Steam, or `transport = DIRECT`)

1. `host(visibility = "code")` listens on UDP `NetConfig.port`, then registers with the service
   (`POST /codes {port, protocol, lanAddresses}`). The service records the host's **public IP as it sees it** and
   returns a 6-letter code: `ctx.net.code`. The host sends a heartbeat every 30 s and unpublishes on `leave`.
2. `join(code)` resolves the code (`GET /codes/{code}`), refuses a protocol mismatch before connecting, and connects
   over UDP. When the joiner's public IP (`yourAddress`) equals the host's, the two are behind the same router, so
   the LAN addresses are tried first (many home routers do not loop a public address back inside the network).
3. This is the `JoinCodeResolver` (`publish`, `heartbeat`, `unpublish`, `resolve`) in `NetSession`. The service
   implementation lives in `engine/net/online`. On Steam builds with `AUTO`, the Steam resolver (§7.4) is used instead.
4. Built in 22g (NET-26): `engine/net/JoinCodes.kt` (resolver, `HostEndpoint`, `JoinCode.normalize`, `joinCandidates`,
   `joinByCode`/`connectFirst`, `JoinMessages`), `engine/net/LanAddresses.kt`, `engine/net/online/`
   (`OnlineHttp` seam, `ServiceJoinCodeResolver`, `HostedJoinCode`). A heartbeat answered `404` or `403` publishes
   again asking for the same code. LAN addresses are tried only when the public addresses match: a private address
   from another network could reach an unrelated machine. Golden bodies: `services/online/src/test/resources/api/`.
   User doc: `docs/online-join-codes.md`.

### 7.3 What the host's network needs (plainly)

- **The host must accept incoming UDP on the game port from the internet.** At home that means forwarding UDP 27015 (or
  the project's port) on the router to the host PC, and allowing the game through the OS firewall (Windows asks the
  first time the game listens).
- **It does not work** when the host has no public IPv4 address (carrier-grade NAT: most mobile networks and some
  ISPs). The exception is when host and joiner both have IPv6: the service registers the address it sees, IPv6
  included.
- **Joiners need nothing**: outgoing UDP is enough.
- **The service only resolves codes; it cannot relay.** Render web services accept only HTTP(S) on one port, so no
  UDP reaches them. They therefore cannot forward game packets or do UDP hole punching, which needs a UDP rendezvous
  server that sees both peers' mappings. A WebSocket relay through Render is possible but not proposed: TCP stalls
  under packet loss, and every game byte would cross the human's bill.
- When the connection times out, the joiner gets: "Could not reach the host. The host must forward UDP port 27015 to
  their computer." The doc has a port forwarding section.
- Steam builds need none of this: Steam's relay carries the traffic (§7.4).
- Later options: automatic port mapping on the host's router (UPnP IGD / NAT-PMP, Q7), or a UDP relay/punch server on
  a VPS (NET-20 or a new task).

### 7.4 Steam builds

Unchanged from the first draft: `host(visibility = "code")` creates an **invisible** lobby with a 6-letter
`skate_code` lobby data value. `join(code)` finds it with a lobby list string filter. `"public"` lobbies appear in
`findGames`, and `"friends"` lobbies are joinable from Steam invites (`net.inviteAccepted`). steamworks4j 1.9 has
`LobbyType.Invisible` and `addRequestLobbyListStringFilter` (checked in the jar). **⚠ UNVERIFIED**: that invisible
lobbies are found by string filters. A spike against a real Steam app opens slice 22b. The fallback is a public lobby
with a `skate_hidden` tag that `findGames` filters out.

**Spike result (NET-29, 2026-12-17): not run.** The agent host has no Steam client (no Steam process, no install), so
`SteamAPI.init()` cannot succeed there, and a real check needs two Steam accounts. Evidence on paper: Steamworks'
`ELobbyType` documents `k_ELobbyTypeInvisible` as "returned by search, but not visible to other friends", so the
invisible lobby is likely to work. The jar check stands: steamworks4j 1.9 has `LobbyType.Invisible`,
`addRequestLobbyListStringFilter`, `addRequestLobbyListDistanceFilter`, `getLobbyDataCount`/`getLobbyDataByIndex` and
`activateGameOverlayInviteDialog`. **The fallback is what ships**: a code game is a **public** lobby, and `findGames`
lists only lobbies whose `skate_visibility` is `public`. The one cost: Steam friends of the host see the game and can
join it from their friends list without the code. Switching to invisible lobbies once a human verifies them: add a
`LobbyVisibility` entry for code games, map it to `LobbyType.Invisible` in `SteamPlatformServices`, and use it in
`lobbyVisibility` (`SessionCore.kt`). The verification steps are in `docs/testing/NET-29.md`.

#### Built in 22b (NET-29)

- `Lobbies` (`engine/platform`): `create(..., data)` sets the lobby data before the result, `list(filters)` matches
  every data entry with Steam's string filters across all regions (`Worldwide`: Steam's default searches only nearby
  regions, and a code must be found wherever its host is) and returns each lobby's data, `openInviteDialog()`,
  `onJoinRequest` (Steam's `GameLobbyJoinRequested`: an accepted invite or "Join game" on a friend while the game
  runs). `PlatformLaunch.connectLobby(args)` reads Steam's `+connect_lobby <id>` from a launch started by an invite.
- Lobby data written by the host (`session/SessionLobbies.kt`): `skate_visibility` (`public`, `friends`, `code`),
  `skate_host_name`, `skate_tag_<key>` per `tags` entry, `skate_code` for code games, plus `LobbySession`'s
  `skate_host_peer` and `skate_protocol`.
- `NetSession`: `host(visibility = "code")` on platform lobbies draws a 6-character code from `JoinCode.ALPHABET`
  (one in about 10^9, no uniqueness check) and raises `net.code`. `join(code)` lists lobbies with that `skate_code`,
  refuses another protocol (`JoinMessages.protocolMismatch`), then joins the lobby and its host over the peer network;
  a host that does not answer fails with "Could not reach the host over Steam." Without platform lobbies, `join` still
  uses the service. The lobby calls are in `NetSession.games` (`NetGames`; the 22h facade maps `ctx.net.findGames`,
  `joinGame` and `invite` to them): `find(tags)` filters on `skate_visibility=public`, the local protocol and the
  tags, and answers an empty list without platform lobbies. `join(info)` and `joinLobby(id)` join a listed or invited
  lobby. `invite()` opens Steam's invite dialog while online. An accepted invite raises `net.inviteAccepted {id, joined}`:
  offline it joins at once (`joined` true); in a game it only reports, and the game may `leave()` then `joinLobby(id)`.
- Not wired yet: a launch from an invite (`+connect_lobby`) needs the game's start-up to call
  `NetSession.games.joinLobby(PlatformLaunch.connectLobby(args))`. That code does not exist until the script facades (22h).

### 7.5 NET-20

The client-to-client join codes of NET-20 are now covered here (§7.2). NET-20 keeps the dedicated server export:
its headless server runs the host scripts (`isHost` true, `localPlayer` null, the doc says so) and can publish a code
through the same resolver. A relay, if wanted, would also go to NET-20 or a new task.

## 8. Testing

- **Agents and CI**: `NetTestHarness` (engine/net test fixtures) runs one host and N clients of the same scene in one
  JVM over `InMemoryNetwork` (configurable latency and loss), without rendering, stepping every world in lockstep.
  The service is replaced by `MemoryStore` behind an in-process client. CLI `scene.run --clients N` exposes it for
  scenario scripts (`PASS` lines), so skate-testing can check "two racers finish, both times are on the board".
- **The human**: two exported builds on two machines. `docs/testing/NET-22.md` covers joining by LAN address,
  joining by service code (with the port forwarding step), the leaderboard online once the service is deployed, and
  the offline fallback with the network cable pulled. Steam steps are marked as needing two Steam accounts. There is
  no editor Host/Join and no Launch-client button.

### 8.1 Built in 22i (CLI-34)

- `editor/operations/NetTestHarness.kt` (main code, so the CLI and MCP use it; not an engine test fixture): one
  `InMemoryNetwork` (latency, seeded loss), a `NetSession` per peer (`Host`, `Client n`, `NoOpPlatformServices`), one
  shared clock (`advance`, `nowMs`), `connect(scene)` (host, `loadScene`, clients `joinAddress`), `checks()` (`PASS`/
  `FAIL` lines: host hosts every player, each client connected and sees every player, every peer's world loaded the
  host's scene) and `leave()`. At most 8 clients and `maxPlayers - 1`.
- `editor/operations/NetSceneRun.kt`: the host plays on the session's `HeadlessPlayEngine`, each client on its own;
  `NetSessionSystem` (clock = the harness's) and `NetSessionFrameSystem` are added to each engine for the run.
  `HeadlessPlayEngine.prepare` (split out of `play`) keeps several copies loaded at once; client logs reach the
  session log prefixed `[Client n] `. `SceneNetEntities` adopts the scene's NetworkIdentity objects and refuses
  prefab spawns until 22h.
- `scene.run` gains `clients`, `latencyMs`, `loss` and a `net` result (`passed`, `checks`, `peers`); a `FAIL` fails the
  run. CLI `skate run --clients N [--latency ms] [--loss 0..1]`; MCP `scene_run` gets the same parameters.
- Limits: the input timeline and the project scripts run on the host only. Since CLI-45 the game module (`Code/`)
  installs on every peer: the host starts the Play (`ProjectModuleHost.startPlay`), each client joins it (`joinPlay`),
  and each peer releases it with `stopPlay(engine)`. Scripts cannot tell host from client until `ctx.net` (22h).
  Testing: `docs/testing/CLI-34.md`, `docs/testing/CLI-45.md`.

## 9. Slices

| Slice | Owner | Content | Deps |
|---|---|---|---|
| 22a | NET | `NetSession` (host/join/leave over `LobbySession`, lifetime across scene loads, `SceneLoad` epochs and `sceneReady`), players and ready flags, `NetValueCodec`, `shared`, messages, match clock, `joinAddress` with the default port, offline mode. | - |
| 22b | NET | Steam codes: spike (invisible lobby + string filter), then codes, `findGames` tags, invites. `Lobbies` gains create-with-data and filtered list. | 22a, 22g (resolver interface) |
| 22c | NET (+PHY) | `NetworkIdentity.authority`, owner pose upload and host checks, `setOwner`, client spawner from prefab ids, scene-object adoption, kinematic proxies; NET-01 §15 note. | 22a, SCR-43; `NEEDS PHY` runtime kinematic switch if missing |
| 22d | NET (+INP) | `netActions` in `NetConfig`, action sampling, `ctx.net.input(player)` on the host. | 22a, INP-34 API shape |
| 22e | NET | **Online service**: `services/online/` Ktor app, `Store` (Postgres, memory), migrations, endpoints, identity, limits, code registry, Dockerfile, `render.yaml`, `docs/online-service.md`. | `NEEDS TLG` includeBuild + builder/CI lane; lead: `services/online/**` and `render.yaml` ownership |
| 22f | NET (+CLI) | **Engine client**: `OnlineServiceClient`, `OnlineSystem`, identity file, leaderboards over the service with local fallback and pending queue, `OnlineSettings` + `project.setOnlineSettings`, `skate online sync-boards`. | 22e |
| 22g | NET | **Service join codes**: `JoinCodeResolver`, service resolver, heartbeat, LAN-first, unreachable-host message. | 22a, 22e, 22f |
| 22h | SCR | `ctx.net` and `ctx.leaderboards` facades in Kotlin, Lua and TS, `hooks.component(..., replicated)`; `script-api.md` regenerated. Implementation stays in `engine/net`. | 22f (leaderboards), 22a-22d (net) |
| 22i | CLI | `NetTestHarness` behind `scene.run --clients N`. | 22a, 22c |
| 22j | SMP (+NET review) | AI kit skill `skate-online` (host, join, codes, port forwarding, lobby, shared state, owner authority, leaderboards, testing) replacing skate-ship's net paragraph; Feature Showcase demo "Online" (two-player loopback race with a shared countdown, a replicated `Racer` field and a leaderboard panel that shows "Local" offline); `docs/testing/NET-22.md`. | 22h, 22i |

**Order for CrashBang**: 22e → 22f → the leaderboard half of 22h first, because CB-4 needs only the leaderboard. The
human creates the Render service after 22e merges. Until then, the game works on the local fallback. Then 22a → 22c
→ 22d/22g/22b → the net half of 22h → 22i → 22j. Each slice ships unit tests (codec golden bytes, session state
machines with a fake clock, owner checks, service routes in-process, client fallback) and opens no real sockets.

## 10. Breaking changes / cross-domain needs

- No breaking change. `NetworkIdentity` gains `authority` (default `SERVER`, old scenes load unchanged). Protocol
  version 3 (new message types `SCENE_LOAD`, `SHARED_SET`, `NET_MESSAGE`, `PLAYER_INFO`, `OWNER_STATE`,
  `OWNER_CHANGE`), and `LobbySession` already refuses a protocol mismatch. `PlatformServices.leaderboards` is
  unchanged.
- New: `services/online/` (standalone Gradle build), `render.yaml` at the repo root, `OnlineSettings` in the project
  file.
- TLG: `includeBuild("services/online")`, a builder lane and a CI job for its tests and lint. SCR: facades and
  `hooks.component(replicated)`. PHY: runtime kinematic switch. INP: `ctx.net.input` matches INP-34. CLI:
  `scene.run --clients`, `project.setOnlineSettings`, `skate online sync-boards`. EDT: Online settings panel in
  Project Settings. SMP: kit skill and Feature Showcase demo (rules 9 and 12).

## 11. Questions for the human

Q1-Q4 are answered (§0). New questions raised by the answers:

5. **Steam leaderboards**: (a) **recommended**: dropped as a `ctx.leaderboards` backend. One board for every build,
   and the existing Steam code stays untouched for engine use (§6.3). (b) Kept as an optional backend a project can
   select instead of the service (its Steam players would then have a separate board).
6. **Render plan**: (a) **recommended**: Starter web service + Postgres Basic-256mb, about $13/month, always on (§5.7).
   (b) Free tiers for a trial only: the service sleeps after 15 min (the first request after idle takes up to a
   minute, so join codes and leaderboards time out), and the free database is deleted after 30 days.
7. **Automatic port mapping for hosts** (answered 2026-12-17: **(b)**, manual forwarding only, documented in
   `docs/online-join-codes.md`): (a) **recommended**: a follow-up NET task after 22g that asks the host's
   router to open the port (UPnP IGD / NAT-PMP, one small library). Most home hosts then need no manual forwarding;
   CGNAT still fails. (b) Manual port forwarding only, documented.
