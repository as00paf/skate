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
- A client that joins after the break gets the message as a replay and shows the remains through
  `DestructionService.showBroken` (NET-16): a SHATTER prop's anchored pieces, a SWAP prop's broken prefab, a runtime
  prop's base cut again from the server's seed and point. No debris and no break effects.
- A live break on a client uses the server's impulse and runtime seed (`breakNow(prop, point, impulse, seed)`), so a
  runtime fracture gives the same pieces on every machine.

## Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.net.*"
```

`DestructionReplicationTest`:

- `TwoPeers_ServerBreak_BreaksThePropOnBoth_EachSpawningItsOwnDebris`: a server break reaches the client; both
  crates break, each peer spawns its own pieces at the same point (within 1 mm), and the client gets a `Fractured`
  event with the server's impulse, for effects.
- `ClientCollisions_NeverBreakAProp_IntegrityFollowsTheServer`.
- `LateJoiner_SeesTheAnchoredRemains_NotAnEmptySpot_AndNoDebris` and `LateJoiner_SwapProp_ShowsItsBrokenPrefab` (NET-16).
- `Client_PassesTheServersImpulseSeedAndPoint_ToBreakNowAndShowBroken` (NET-16).
- `FracturedMessage_RoundTrips_AndKeepsThePointInThePropFrame`.
- `GameEvents_GoToOneClientOrAll_InOrderWithSpawns`: the new reliable event channel (`ReplicationServer.sendEvent`,
  `ReplicationClient.onEvent`).

## Known limits

- A prop with nothing to leave behind (REMOVE, or SHATTER without anchored pieces) is simply gone for a late joiner,
  as on the server.
