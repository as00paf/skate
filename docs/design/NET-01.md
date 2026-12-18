# NET-01 — Multiplayer architecture

Status: **awaiting lead approval**. No code is written until approved. Paths relative to `src/main/kotlin/com/pafoid/skate/engine/` (new packages `net/**`, `platform/**`).

## 1. Goals / non-goals

Goals: 2–16 players, any 3D game (not skate-only), server-authoritative, deterministic and unit-testable serialization, Steam optional.
Non-goals (v1): dedicated-server hosting infrastructure, voice chat, rollback netcode, anti-cheat beyond server validation, MMO-scale interest management.

## 2. Model

**Client-server, server-authoritative**, with client-side prediction + server reconciliation for the locally controlled object (NET-03) and snapshot interpolation for everything else (NET-02).

- Topologies share one code path: **dedicated** (headless server, `Skate CLI`), **listen server** (host is server + local client over a loopback transport, no sockets), **single player** (no net layer).
- Server simulates at the ECS fixed step (`FIXED_UPDATE`, ECS-03; default 60 Hz). Snapshots are sent every N ticks (default 20 Hz). Tick number (`Int`, wrapping with serial-number arithmetic) is the single time base.
- Clients send input commands per tick (redundantly: last 3 inputs per packet to survive loss). Server applies them in tick order.
- Physics (Bullet) is not deterministic across machines, so we do **not** do lockstep or client-side re-simulation of other bodies; only the local player is predicted (kinematic/character-controller style, NET-03).

## 3. Transport

Abstraction first, implementation swappable (NET-05 adds Steam):

```kotlin
interface Transport { fun listen(cfg); fun connect(addr); fun poll(handler); fun close() }
interface Connection { val id: ConnectionId; fun send(channel: Channel, payload: ByteBuffer); val rttMs: Float; fun close(reason) }
enum class Channel { RELIABLE_ORDERED, UNRELIABLE_SEQUENCED, UNRELIABLE }
```

**Decision (approved): Netty, UDP** (`netty-transport` NIO datagram channel, `io.netty:netty-transport`, `netty-buffer`). Netty owns socket IO/threads only; the reliability layer (sequence, ack + 32-bit ack bitfield, reliable-ordered resend, fragmentation) is ours on top of `DatagramPacket`, since Netty provides none for UDP. Netty event-loop threads only enqueue received datagrams; `Transport.poll` is called from the ECS PreUpdate phase so game state is touched on one thread. Netty is confined to `UdpTransport`; `InMemoryTransport` (loopback, listen server, tests) and `PeerTransport` over Steam P2P (NET-05, see §14) implement the same `Transport` interface. Rejected: KryoNet (unmaintained, reflective serialization), own `DatagramChannel` layer.

Reliability/packet header: protocol id/version, sequence, ack + ack bitfield (32). Connection handshake: `Hello(protocolVersion, buildHash, name)` → `Welcome(clientId, tick, tickRate)` / `Reject(reason)`; challenge token to prevent spoofed-source floods. MTU budget 1200 bytes; fragmentation only for reliable channel (scene/state bootstrap).

## 4. Serialization

- Hand-written binary codec: `NetWriter`/`NetReader` over `ByteBuffer` (little-endian, varints, quantized floats). **No reflection, no kotlinx-serialization on the wire** (scene JSON stays for assets only).
- Deterministic: fixed field order, defined quantization (position 1/1024 m in a ±bound range, rotation as smallest-three quaternion 10 bits/comp, velocities half precision), no map-iteration dependence (entities sorted by `NetId`). Same input ⇒ identical bytes; round-trip tests assert this.
- Messages have a `Short` type id from a `MessageRegistry` (explicit registration, duplicate id = error at startup).

## 5. Replication of ECS state

- **Identity:** new `NetworkIdentity` component (`netId: Int`, `ownerClientId`, `prefabId`/`archetype`). Server allocates `netId` (separate from `GameObject.uId`, which is per-scene and editor-assigned). Only objects with `NetworkIdentity` replicate.
- **Opt-in per component**: a component type implements `NetReplicated` with explicit `writeState(NetWriter, baseline)` / `readState(NetReader)` and a stable `netTypeId`. No automatic reflection of all fields. Initial set (NET-02): `Transform` (position/rotation/scale), `RigidBody3D` linear/angular velocity, game-defined player state component (e.g. skate state enum/flags).
- **Spawn/despawn:** reliable `Spawn(netId, prefab, owner, initial state)` / `Despawn(netId)`; clients instantiate from the prefab library (ECS prefab instances) so no scene data crosses the wire. Late joiners receive full spawns for all live netIds.
- **Snapshots:** unreliable-sequenced, per client, **delta compressed against the last snapshot the client acked** (baseline tick kept in a ring buffer of 32 per client). Per-object: changed-bits mask + only changed fields; unchanged objects omitted; full resend if baseline is older than the ring (`baseline = 0`). Static objects cost 0 bytes.
- **Relevancy:** v1 = send all; hook `RelevancyFilter` interface (distance-based) reserved for later.
- **Client apply:** snapshots go to an interpolation buffer; remote objects render at `serverTime - interpDelay` (default 100 ms = 2 snapshots) with `Transform` lerp/slerp; limited extrapolation (≤ 250 ms) then freeze. Writes go through the ECS component mutation API (ECS-02 change notification) so caches stay valid.
- **Ownership/authority:** server owns all state. Owner client may *propose* via inputs only; clients never write replicated state directly (except predicted local object, reconciled).

## 6. RPCs

- Reliable messages, declared in code: `@Rpc(target = SERVER | CLIENT_OWNER | ALL_CLIENTS, channel = RELIABLE_ORDERED)` on functions of a `NetworkBehaviour`-style script/component, dispatched by **registered numeric id** (explicit registry, args encoded with `NetWriter`; supported arg types: primitives, String, Vector2/3f, Quaternionf, `NetId`).
- Server validates sender (owner check, rate limit, argument bounds); invalid ⇒ dropped + counted, repeated ⇒ kick.
- Scripts (SCR) get the same through the language-agnostic script API later (reported as `NEEDS SCR` when NET-02 is done).

## 7. Prediction & lag compensation (NET-03, implemented: see §15)

- Client keeps a ring of (tick, input, predicted state). On each snapshot containing the local object, compare at the acked tick; if error > threshold, snap/ smooth-correct and replay remaining inputs. Requires a deterministic-enough player step function (`PlayerController` fixed step with no Bullet dependency or with kinematic character controller) → **NEEDS GPL/PHY** later.
- Lag compensation for hit queries: server keeps 250 ms history of collider transforms per netId and rewinds for the query. Not in v1 MVP.

## 8. Platform services (NET-04) interaction

`PlatformServices` (achievements, stats, leaderboards, rich presence, lobbies) is independent of `Transport`. `NoOpPlatformServices` is the default; Steam implementation loaded reflectively/optionally so the jar runs without steamworks4j natives. Lobby discovery yields a connect target (`IP:port` or Steam id) consumed by `Transport.connect`.

## 9. Package layout

- `engine/net/` — `Transport`, `Connection`, `UdpTransport`, `InMemoryTransport`, `NetWriter/NetReader`, `MessageRegistry`, `NetworkIdentity`, `NetReplicated`, `ReplicationServer/Client`, `SnapshotBuffer`, `NetSystem`s (phases: PreUpdate receive, FixedUpdate input apply/simulate, LateUpdate send).
- `engine/platform/` — `PlatformServices`, `NoOpPlatformServices`, later `steam/`.
- Net systems are normal ECS systems using ECS-03 phases; engine layer must not import `editor.*` (architecture guard).

## 10. Testing

Unit only, no sockets: codec round-trips and golden bytes, delta encode/decode against baselines, ack/reliability state machine driven with fake clock and lossy/reordering `InMemoryTransport`, interpolation math, RPC dispatch/validation.

## 11. Breaking changes / cross-domain needs

- No breaking change to existing code in NET-01 (doc only).
- Later (reported when needed): `NEEDS ECS`: stable component-mutation notification for replicated writes (ECS-02 covers) and prefab instantiate-by-id API; `NEEDS GPL`: player step function separable from Bullet for prediction; `NEEDS INP`: per-tick input sampling struct; `NEEDS PHY`: kinematic/character-controller option and collider history access.

## 12. Approved decisions

1. Transport: Netty UDP behind `Transport`, reliability layer on top (§3).
2. Tick 60 Hz, snapshots 20 Hz, interpolation delay 100 ms.
3. Predict the local player only; remote bodies are interpolated.
4. Listen-server is first-class (loopback transport).
5. 16 players for v1.

## 13. NET-02 implementation notes (deviations from the sketch above)

- Netty is confined to `UdpTransport`; handshake, timeouts and reliability live in `DatagramTransport`/`ReliabilityLayer`, shared with `InMemoryNetwork` (tests, loopback).
- No fragmentation: a message is at most `MAX_MESSAGE_PAYLOAD` (1000 B). Snapshots are split into parts (≤ ~800 B each) by the server and reassembled by the client; a snapshot is only acked when all parts arrived.
- Rotation replicates as Euler degrees quantized to 1/128° (shortest-path blend) instead of smallest-three quaternions; position/scale 1/1024.
- Delta compression is generic: a state is a flat `IntArray` of quantized fields (`ReplicationSchema`); a per-object `Long` mask plus zig-zag varint deltas against the last client-acked snapshot.
- Client render time is `estimatedServerTick - 100 ms`, bounded to the buffered range (hold, no extrapolation yet).
- Not in NET-02: RPCs, connect challenge/anti-spoof token, relevancy filtering, velocity replication. Listen server = host runs `ReplicationServer` on its own scene; other clients connect over UDP (or `InMemoryNetwork` in-process).

## 14. NET-05 implementation notes (Steam transport and lobbies)

- steamworks4j 1.9.0 exposes only the legacy `ISteamNetworking` P2P API (no `ISteamNetworkingSockets`). `SteamPeerNetwork` (platform) wraps it as a `PeerNetwork` (net): unreliable datagrams on channel 0, at most 1200 bytes, relay allowed. Incoming sessions are accepted only from members of the current lobby.
- `PeerTransport` is a `DatagramTransport`, so the handshake, reliability layer and timeouts are the same as over UDP. Its address is the host's peer id as a decimal string; the port is ignored. `DatagramTransport` now caps datagrams at `maxDatagramSize` (default 1200, kind byte included) and releases platform sessions through `onRemoteDropped`.
- `PlatformServices.peerNetwork` is null for `NoOpPlatformServices`.
- `LobbySession` (net) picks the transport and address. With Steam, the host creates a lobby and publishes `skate_host_peer` and `skate_protocol`; a client joins, checks the protocol and connects to the host peer. Without Steam, `host` returns a UDP transport on a port at once, `joinDirect(ip, port)` connects by IP and `join(lobbyId)` fails.

## 15. NET-03 implementation notes (prediction and lag compensation)

- **Inputs.** `ReplicationClient.sendInput(payload)` is called once per client fixed step (`NetClientInputSystem`). It numbers the input (`seq`) and sends the newest `NetConfig.inputRedundancy` (3) unacknowledged inputs, plus the client's view tick (×16), on the sequenced channel. Payloads are at most 200 B. The server's `ServerInputQueue` drops duplicates and keeps order. `processInputs(handler)` applies at most one input per client per tick, between `poll` and `tick`. When more than 8 inputs are queued, the oldest are skipped and counted as processed.
- **Ack.** Every snapshot part carries `lastProcessedSeq` for its client (protocol version 2).
- **Prediction.** `ReplicationClient(prediction = step)` predicts the object the server spawned with `ownerClientId == clientId`; every other object is still interpolated. `ClientPredictor.predict` runs the `PredictionStep` at once. `reconcile(ack, state)` drops acknowledged inputs, resets to the server state and replays the rest. The position difference between the old and new prediction becomes a visual offset that decays over `smoothingTimeS` (0.1 s), or is dropped above `snapDistance` (2 m). Simulation state stays quantized, so sub-cm rounding corrections are normal. Only differences above `VISIBLE_ERROR` (1 cm) count as mispredictions.
- **Step determinism.** The step must only read replicated state (put velocity and similar into `NetState` or a custom replicator) and must not depend on Bullet. Wiring the skater needs a kinematic step from GPL/PHY.
- **Lag compensation.** The server records every tick's states in `StateHistory` (`lagCompensationMs` = 250 ms). `rewound(clientId) { ... }` moves every object not owned by that client to the client's view tick (blended, clamped to the window). It runs the block and then restores the Transforms bit-exact. Only Transforms are rewound, and physics colliders are not synced, so hit tests inside the block must read Transforms.
- **NET-02 fix.** Several sequenced messages in one packet (for example a snapshot ack and an input) were all dropped except the first; now all are delivered.
- **NET-06 review of GPL-17.** `SkaterPredictionStep` is deterministic: it reads only `Transform` and `NetState`, keeps every value on the replication grid, uses `StrictMath` trig and no Bullet. `LoopbackPredictionSession` drives server and clients in the documented order. Fixes made:
  - `ClientPredictor` kept a fixed 128 pending inputs (~2.1 s), but the demo allows 1000 ms one-way latency. That left about 4 inputs of headroom, so loss or queueing overflowed it and replays diverged. The buffer is now `NetConfig.maxPredictionMs` (3 s, 180 inputs).
  - Predict, reconcile and render reuse preallocated state buffers (`ReplicationSchema.capture(go, out)`).
  - `ownedBy` and `processInputs` no longer sort every tick.

## 16. Owner authority (NET-22c, NET-27): amends "the server owns all state"

Approved by the human on 2026-12-17 (NET-22 Q1). The server still owns the **rules** (gates, timers, hits, scores),
but an object with `NetworkIdentity.authority = OWNER` is simulated by its owning player, because Bullet is not
deterministic across machines and a vehicle cannot be predicted with §7.

- The owner uploads the object's replicated state and velocities at the snapshot rate (`OWNER_STATE`, sequenced).
  The host checks each upload (`OwnerChecks`: speed above `NetConfig.maxOwnerSpeed`, 80 m/s, or a move above
  `maxOwnerJump`, 10 m, plus `maxOwnerSpeed` times the time waited beyond one update interval) and applies it to its
  kinematic copy, which snapshots then send to everyone else. A refused upload gets an `OWNER_CORRECTION` (reliable)
  with the last accepted pose and velocities; uploads sent before the owner applied it are ignored, not refused again.
- `ReplicationServer.setOwner(netId, player)` (`OWNER_CHANGE`, reliable) moves ownership; the new owner simulates
  from the current pose and velocities. The host takes back the objects of a player who leaves.
- Each step every peer makes the bodies it has authority over dynamic and the others kinematic proxies that follow
  their Transform (`NetBodies`). Lag compensation is unchanged: `rewound` rewinds every object not owned by the
  shooter, owner-authority ones included.
- Protocol version 4: spawn messages carry a flags byte (owner authority, adopted scene object).
