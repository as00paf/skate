# NET-23: Manual test steps (the Skate online service on Render)

NET-23 adds the online service of `docs/design/NET-22.md` §5 (`services/online/`, `render.yaml`): leaderboards and
join codes over HTTPS. Games do not use it yet: the engine client comes with NET-22f. These steps deploy it on
Render's free tier and try every route with curl.

**What the agent ran:** all routes in-process (Ktor `testApplication`, no sockets) over `MemoryStore`, and the
`PostgresStore` SQL on H2 in PostgreSQL mode (`tools/herdr/build.sh test --module services:online`, 72 tests), plus
`installDist`, the Dockerfile's build command. **Not run by the agent:** `docker build` (no Docker on the build host),
a real Postgres, and the Render deployment, which needs your account and `ADMIN_TOKEN`.

Use Git Bash or WSL for the curl commands.

1. Follow `docs/online-service.md` "Setting it up", steps 1 to 6.
   - The deploy log shows `Applied schema migrations [1]` and no `No ADMIN_TOKEN` warning.
   - `https://<your service>.onrender.com/healthz` shows `ok`.
   - `/v1/ip` shows your own public IP (the same as [ifconfig.me](https://ifconfig.me)). **If not, note what it
     shows** and follow "Client address" in the doc: this is the one thing the design could not check in advance.
2. Set the two variables in your shell, then declare a test board:
   ```bash
   export SKATE_ONLINE_URL=https://<your service>.onrender.com
   export SKATE_ONLINE_ADMIN_TOKEN='<your admin token>'
   curl -i -X PUT "$SKATE_ONLINE_URL/v1/admin/games/nettest/boards/laps" \
     -H "Authorization: Bearer $SKATE_ONLINE_ADMIN_TOKEN" -H "Content-Type: application/json" \
     -d '{"order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"}'
   curl "$SKATE_ONLINE_URL/v1/games/nettest/boards"
   ```
   - The first answers `200` with the board; the second lists it.
   - The same PUT with a wrong token answers `401`.
3. Create an install and keep its token:
   ```bash
   curl -X POST "$SKATE_ONLINE_URL/v1/installs" -H "Content-Type: application/json" \
     -d '{"gameId":"nettest","name":"Tester"}'
   export T='<the "token" value>'
   ```
   - The answer is `{"installId":"...","token":"...","name":"Tester"}`.
4. Submit scores and read the board:
   ```bash
   S="$SKATE_ONLINE_URL/v1/games/nettest/boards/laps"
   curl -X POST "$S/scores" -H "Authorization: Bearer $T" -H "Content-Type: application/json" -d '{"score":61234}'
   curl -X POST "$S/scores" -H "Authorization: Bearer $T" -H "Content-Type: application/json" -d '{"score":70000}'
   curl -X POST "$S/scores" -H "Authorization: Bearer $T" -H "Content-Type: application/json" -d '{"score":5}'
   curl "$S/top?count=10" -H "Authorization: Bearer $T"
   ```
   - First: `{"rank":1,"best":61234,"improved":true}`. Second: `"best":61234,"improved":false` (a slower time does
     not replace the best). Third: `422`, score out of bounds.
   - The top shows `Tester` at rank 1 with `61234` and `"isMe":true`; without the `-H` part, `"isMe":false`.
5. Publish and resolve a join code:
   ```bash
   C="$SKATE_ONLINE_URL/v1/games/nettest/codes"
   curl -X POST "$C" -H "Authorization: Bearer $T" -H "Content-Type: application/json" \
     -d '{"port":27015,"protocol":2,"lanAddresses":["192.168.1.20"]}'
   curl "$C/<the code, typed in lower case>"
   ```
   - The first answers `{"code":"XXXXXX","publicAddress":"<your IP>","ttlS":90}`; the lookup answers your IP, port
     27015 and `"yourAddress"` equal to your IP.
   - Wait two minutes and look it up again: `404` (no heartbeat, the code expired).
6. Data survives a restart: in the dashboard, **Manual Deploy > Restart service**, then run the `top` request of
   step 4 again. `Tester` is still there.
7. Cold start: leave the service alone for at least 20 minutes, then time `curl -w '%{time_total}\n' -o /dev/null -s
   "$SKATE_ONLINE_URL/healthz"`. It takes up to about a minute (free tier: the service was asleep), then answers
   within a second on the next call. Note the time: the engine client (NET-22f) sizes its timeout on it.
8. Clean up the test data if you like: ban the test install (`docs/online-service.md` "Bans") so it leaves the boards.
   The `nettest` game stays harmless.
