# NET-41: player name, failure codes, renewed online identity

## What changed

1. The computer's user name is never sent. Without a chosen name a player is `Player-XXXX` (kept between runs); on Steam
   it is the Steam name. `host`'s `name` option wins, and `ctx.leaderboards.setName` sets the name for later hosts and
   joins.
2. `net.failed` and `net.disconnected` carry `cause`, a stable code, beside `reason`; so does `net.code` when a hosted
   game got no code. The list is in the `skate-online` skill and in `docs/scripting-api.md`.
3. The identity on the online service is tied to the service address and the game, and is replaced only when the service
   says that it does not know it.

## Covered by unit tests (agent)

`NetSessionNameTest`, `OsUserNameGuardTest`, `NetSessionCauseTest`, `OnlineLeaderboardsTest`,
`ServiceJoinCodeResolverTest`, `OnlineSettingsTest`, `OnlineServiceInProcessTest`. No test calls the live service.

## Manual check (one computer)

1. In a project without Steam, add an entity with this script (`Scripts/NetNames.kts`):
   ```kotlin
   onCreate { ctx ->
       listOf("net.hosted", "net.connected", "net.failed", "net.disconnected").forEach { name ->
           ctx.events.on(name) { e -> ctx.log.info("$name $e players ${ctx.net.players.map { it.name }}") }
       }
       ctx.events.on("net.playerJoined") { ctx.log.info("players ${ctx.net.players.map { it.name }}") }
   }
   onUpdate { ctx, _ ->
       if (ctx.input.isKeyPressed(72)) ctx.net.host()
       if (ctx.input.isKeyPressed(74)) ctx.net.joinAddress("127.0.0.1")
       if (ctx.input.isKeyPressed(76)) ctx.net.leave()
       if (ctx.input.isKeyPressed(78)) ctx.leaderboards.setName("Ada") { ok -> ctx.log.info("name $ok") }
   }
   ```
2. Press Play and press **J** with no host running. Expected after about 5 seconds: `net.failed` with
   `cause=hostUnreachable` and the text about forwarding the UDP port.
3. Export the game and start it. Press **H** in the game and **J** in the editor's Play. Expected: `net.connected`,
   and both players are called `Player-XXXX`; your Windows user name appears nowhere.
4. In the editor press **L**, **N**, then **J**. Expected: the game's console lists the second player as `Ada`.
5. Press **L** in the exported game. Expected in the editor: `net.disconnected` with `cause=hostLeft`.

The renewal needs a service whose database was reset, so it is covered by the unit tests only.
