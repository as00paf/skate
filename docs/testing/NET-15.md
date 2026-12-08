# NET-15: Test steps (replicated destruction, PHY-29 29j)

Nothing in the editor changes: the engine has no multiplayer game mode to play yet, so this is checked by unit tests
only. A game wires it like this:

- **Schema** (server and every client): `ReplicationSchema(listOf(TransformReplicator, NetStateReplicator, DestructibleReplicator))`.
- **Server:** `DestructionReplicationServer(server, events)`, with `events` the bus the server's `DestructionSystem`
  publishes on. Spawn each networked prop with `server.spawn(prop, key)`.
- **Client:** build the client's `DestructionSystem` on `clientDestructionEvents(events)`, so it never hears local
  collisions, then `DestructionReplicationClient(client, thatDestructionSystem)`. The client's spawner returns the
  scene's own prop for `key`.

What happens:

- Only the server damages and breaks props. A client's `integrity` follows the server's (1/16 point).
- When a networked prop breaks, every client gets a reliable `FracturedMessage` (net id, break point in the prop's
  frame to 1 mm, impulse, runtime fracture seed), breaks its own copy and spawns its own debris. Debris ends up in
  slightly different places on each client; that is by design (PHY-29 Q4).
- A client that joins after the break gets the message as a replay: the prop is marked broken and removed, without
  debris or break effects.

## Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.net.*"
```

`DestructionReplicationTest`:

- `TwoPeers_ServerBreak_BreaksThePropOnBoth_EachSpawningItsOwnDebris`: a server break reaches the client; both
  crates break, each peer spawns its own pieces at the same point (within 1 mm), and the client gets the seed and a
  `Fractured` event for effects.
- `ClientCollisions_NeverBreakAProp_IntegrityFollowsTheServer`.
- `LateJoiner_SeesTheRemains_WithoutDebris`.
- `FracturedMessage_RoundTrips_AndKeepsThePointInThePropFrame`.
- `GameEvents_GoToOneClientOrAll_InOrderWithSpawns`: the new reliable event channel (`ReplicationServer.sendEvent`,
  `ReplicationClient.onEvent`).

## Known limits

- Late-join remains are a removal. A `SWAP` prop's broken prefab and a `SHATTER` prop's anchored pieces need a
  "show the remains without breaking" call in `DestructionService` (PHY).
- On the client, a break carries no impulse (`Fractured.impulse` is 0) because `breakNow` takes none.
- Runtime fracture (PHY-54) is not in yet; the seed and point are already set on the client's prop for it.
