# NET-33: join codes over the online service in every run's `ctx.net`

## What changed

`Engine.newNetSession` (the session behind `ctx.net`, SCR-47) now gets a join code service built from the project's
Online settings (`OnlineJoinCodes.create()`). In a run without Steam lobbies, `ctx.net.host({visibility: "code"})`
registers the game with the Skate online service and reports the code (`net.code` event, `ctx.net.code`), sends a
heartbeat every 30 s and removes the code on leave; `ctx.net.join(code)` looks the code up and connects to the host.
Without `serviceUrl` and `gameId` in the Online settings nothing changes: hosting by code gives no code, and players
join by address. Steam runs keep using Steam lobby codes.

## Covered by unit tests (agent)

`OnlineJoinCodesSessionTest` (over `FakeOnlineService`, an in-process copy of the service's code routes, and the
in-memory network): a host with `visibility = "code"` publishes a code, a second session with another public address
joins by that code and connects, the code is removed when the host leaves; a host without an online identity gets
`net.code` with `code = null` and sends nothing; no service without valid settings; no install token without a service
run. Run: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.net.session.OnlineJoinCodesSessionTest"`.

## Manual check (two machines; not run by the agent: it has one machine and no reachable service deployment)

Needs the online service running (`docs/online-service.md`), its URL and the game registered there, and the host's
UDP port forwarded (`docs/online-join-codes.md`).

1. In the project, set Project Settings > Online: Service URL and Game ID. Save.
2. Add a script that hosts by code on a key and logs the code, and joins on another key with a typed code, for
   example:
   ```kotlin
   onCreate { ctx ->
       ctx.events.on("net.code") { e -> ctx.log.info("code: ${(e as Map<*, *>)["code"]} ${e["reason"] ?: ""}") }
       ctx.events.on("net.connected") { ctx.log.info("connected") }
       ctx.events.on("net.failed") { e -> ctx.log.warn("failed: ${(e as Map<*, *>)["reason"]}") }
   }
   // H: ctx.net.host(mapOf("visibility" to "code"))   J: ctx.net.join("<the host's code>")
   ```
3. Export the game without Steam and run it on machine A; press **H**. Expected: within a minute (the service may be
   waking) the console shows `code: XXXXXX`.
4. Run the game on machine B (another network, or the same one) and join with that code. Expected: `connected`, and
   the host's player list shows both players.
5. Quit the game on machine A. Joining the same code again from machine B fails with
   "No game has the code XXXXXX. It may have ended."
6. Clear Service URL in the Online settings and host again. Expected: no `code:` line (no `net.code` event) and the
   console line `Online: online: no join code service, players join by address`.
