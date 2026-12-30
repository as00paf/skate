# The Skate online service (leaderboards and join codes)

A small HTTPS JSON service for games made with Skate. It does two things: **online leaderboards** (`ctx.leaderboards`)
and **join codes** for builds without Steam (`docs/online-join-codes.md`). It is not in the game traffic path: players
still connect straight to the host over UDP. Design: `docs/design/NET-22.md` §5.

A project can keep the scores of its Steam builds on Steam's own leaderboards instead (Online settings,
`"leaderboardBackend": "steam"`, NET-30): Steam players then have their own boards, and builds without Steam keep
using this service. See `docs/testing/NET-30.md`.

- Code: `services/online/`, a standalone Gradle build (Kotlin, Ktor 3, plain JDBC to Postgres). Its Docker image needs
  only that folder. The engine build includes it, so the herd runs its tests with
  `tools/herdr/build.sh test --module services:online` and CI runs them in the `online` job.
- Hosting: [Render](https://render.com), from the Blueprint `render.yaml` at the repository root: one web service
  (`skate-online`) and one Postgres database (`skate-online-db`).
- Who does what: **the human** creates the Render services and holds `ADMIN_TOKEN`. Agents never see, use or store
  that token or any other secret, and `render.yaml` holds none.

## Free tier for the trial: what it means

The Blueprint uses Render's **free** plans for now (human, 2026-12-17). Two limits matter:

1. **The service sleeps after 15 minutes without a request.** The next request wakes it, which takes up to about a
   minute. During that minute, the game's first leaderboard or join code request may time out. The engine client
   (NET-22f) waits long enough for a wake-up and falls back to the local leaderboard when it gets no answer. When you
   test, open `/healthz` in a browser first to wake the service.
2. **The free database is deleted 30 days after it was created**, with every score, install and ban in it. Render
   sends an email before that. Upgrade it before day 30 (see [Leaving the free tier](#leaving-the-free-tier)) if
   the data should stay. The free database also has no backups.

Render's free offer changes from time to time: check [render.com/pricing](https://render.com/pricing) and Render's
free tier page when you set it up.

## Setting it up (the human, once)

You need a Render account connected to the GitHub repository, and the NET-23 change merged to `master`.

1. **Make an admin token.** Any random text of at least 24 characters. In Git Bash or WSL:
   `openssl rand -base64 33`. In PowerShell:
   `[Convert]::ToBase64String((1..33 | ForEach-Object { Get-Random -Maximum 256 }))`.
   Keep it in your password manager. Never commit it, never paste it into an agent session.
2. **Create the Blueprint.** In the Render dashboard: **New > Blueprint**, pick this repository, branch `master`.
   Render reads `render.yaml` and lists `skate-online` (web service, free) and `skate-online-db` (Postgres, free).
3. **Type the admin token.** Render asks for `ADMIN_TOKEN` because the Blueprint marks it `sync: false`. Paste the
   token from step 1. `DATABASE_URL` is filled in by Render from the database; you do not type it.
4. **Apply.** Render creates the database, builds the Docker image from `services/online/Dockerfile` and starts the
   service. The first build takes a few minutes. In the service's **Logs**, look for
   `Applied schema migrations [1]` and no `No ADMIN_TOKEN` warning.
5. **Check the health.** Open `https://<your service>.onrender.com/healthz` (the URL is at the top of the service's
   page in the dashboard). It shows `ok`.
6. **Check the client address.** Open `https://<your service>.onrender.com/v1/ip`. It shows
   `{"yourAddress":"..."}` with your own public IP (compare with [ifconfig.me](https://ifconfig.me)). The rate limits
   and join codes depend on it. `render.yaml` already sets the right header; if it shows another address, see
   [Client address](#client-address).
7. **Declare the game and its boards** (below). The service accepts scores only for declared boards.
8. **Give the service URL to the game**: the project's Online settings (also read by
   `skate online sync-boards`). The URL is public, not a secret.

From then on, every commit to `master` that changes `services/online/**` deploys again by itself. Other commits do
not.

## Declaring games and boards

Each board has an `id`, an `order` (`ascending` when lower is better, for times; `descending` for points), a
`minScore` and a `maxScore` (a score outside them is refused and counts as cheating), and a `display` (`timeMs` or
`number`). Declaring a board again updates it. The game id must match the project's.

Declare the boards in the project's Online settings (the `online` block of the `.skateproject` file, set with
`skate op project.setOnlineSettings`, see [cli.md](cli.md)), then send them to the service with the `skate` CLI
(Git Bash or WSL; set the token in your own shell only, never as an argument or in a file):

```bash
export SKATE_ONLINE_ADMIN_TOKEN='<the token from step 1>'
skate online sync-boards <project>
```

`<project>` is the `.skateproject` file or its folder. The command reads the service URL, the game id and the boards
from the project, creates the game on the service if needed and declares every board. It prints
`{"serviceUrl":"...","gameId":"crashbang","synced":["laps"]}`. It is the alias of the operation `online.syncBoards`, so
`skate op online.syncBoards <project>` and the MCP tool `online_syncBoards` do the same, with the token from the
environment of the process that runs them.

A project that declares no boards (join codes only) still runs `online.syncBoards` / `skate online sync-boards`: with no
boards to send, it only creates the game id on the service (`PUT /v1/admin/games/<id>`), so no admin `curl` is needed.
The result's `synced` list is empty.

It fails before it sends anything when the project has no service URL or game id, when its Online settings have problems,
or when `SKATE_ONLINE_ADMIN_TOKEN` is not set. A wrong token fails with `UNAUTHORIZED` or
`FORBIDDEN` and `(check SKATE_ONLINE_ADMIN_TOKEN)`; a failure partway lists the boards synced before it. Run it again
after you change the boards: declaring a board again updates it.

To check, open `https://<your service>.onrender.com/v1/games/<game id>/boards` in a browser: it lists the boards.

Game and board ids use letters, digits and `. _ -`, at most 64 characters.

## Clearing the scores of a board

When a game changes so much that its old scores no longer compare (a track gets longer, points count differently), an
admin can delete every score of one board. The board keeps its name and its declaration, every other board keeps its
scores, and the installs and bans stay. Nothing is cleared until someone runs this command: a deploy of the service
never touches the scores.

**It cannot be undone.** In this order:

1. **Release the new version of the game first.** An old version still sends its scores, and the service cannot tell
   them from new ones: a player who has not updated puts an old score back on the empty board.
2. **Back up the database.** Render dashboard > `skate-online-db` > **Connect** > **External**, then
   `pg_dump "<external database URL>" > skate-online.sql`. That URL holds the database password: keep it out of files
   and agent sessions. The free database has no backups of its own.
3. **Clear the board**, one command for each board. The human runs it in his own shell, never an agent:

   ```bash
   export SKATE_ONLINE_ADMIN_TOKEN='<the admin token>'
   skate online clear-board <project> <board id> --confirm
   ```

The service URL and the game id come from the project's Online settings, the token only from the environment. Without
`--confirm` nothing is sent: the command names the board and stops, so run it that way first to check the target. It is
the alias of the operation `online.clearBoard`, which sends `DELETE /v1/admin/games/<game id>/boards/<board id>/scores`.

It prints `{"serviceUrl":"...","gameId":"crashbang","board":"laps","cleared":12}`: `cleared` is how many scores went,
those of banned installs included, and 0 for a board that is already empty. A wrong token fails with `UNAUTHORIZED`, a
service with no admin token with `FORBIDDEN`, a board or game the service does not know with `NOT_FOUND`, and none of
them deletes anything. After `UNREACHABLE` the scores may be gone already, because only the answer was lost: look at the
board before you run it again. From then on a player's next score counts as their first, even when it is worse than the old
one.

## Bans

Ban a cheating install (its scores leave every board at once) or an IP address (every request from it gets `403`):

```bash
export SKATE_SERVICE_URL=https://<your service>.onrender.com
curl -X POST "$SKATE_SERVICE_URL/v1/admin/bans" \
  -H "Authorization: Bearer $SKATE_ONLINE_ADMIN_TOKEN" -H "Content-Type: application/json" \
  -d '{"installId":"<install id>","ip":"203.0.113.66"}'
```

The snippet uses `SKATE_SERVICE_URL`, not `SKATE_ONLINE_URL`: headless runs (`skate run`, `skate test`) read their service URL from `SKATE_ONLINE_URL`, so exporting it for the live service would make a later run in the same shell talk to the live service.

Send `"banned":false` with the same ids to lift a ban. Install ids are not shown on the boards; find them in the
database (Render dashboard > `skate-online-db` > Connect, `SELECT id, name FROM installs WHERE name = '...'`).

## What the service stores

| Data | Where | Kept |
|---|---|---|
| Games and their boards | Postgres | until changed |
| Installs: a random id, the SHA-256 hash of its token, the display name, creation and last-seen times, banned flag | Postgres | for good |
| Each install's best score per board, up to 8 game-defined integers (`details`) and its time | Postgres | until an admin clears the board |
| Banned IP addresses (admin bans only) | Postgres | until unbanned |
| Join codes and the host addresses behind them | memory | 90 s after the host's last heartbeat |
| Rate limit counters by IP and install, invalid-score counts | memory | until the next restart |

There are no accounts, no email addresses and no passwords. A player's IP address is never written to the database,
except when you ban it.

## Limits

Per IP address unless noted. Over a limit the service answers `429` with a `Retry-After` header (seconds).

| What | Limit |
|---|---|
| New installs | 5 an hour |
| Score submits | 30 a minute, and 10 a minute per install |
| Name changes | 10 an hour, and 5 a day per install |
| Join code registrations | 10 an hour |
| Join code heartbeats and unpublish | 30 a minute |
| Join code lookups | 60 a minute |
| Reads (boards, top, around, `/v1/ip`) | 120 a minute |
| Admin requests | 60 a minute |

- **Invalid scores**: a score outside its board's bounds gets `422`. The fifth one from an install within a day
  blocks that install's score submits for 24 hours (`403`).
- **Bodies** are at most 4 KB (`413`).
- **Display names**: 3 to 16 characters (letters, digits, space, `_ - .`). Words listed in
  `services/online/src/main/resources/names-blocklist.txt` are refused, whatever the case, the separators or digits
  used as letters (`B.a-d W0rd`). Add words there; the next deploy uses them.

## Routes (`/v1`, JSON)

Errors have the body `{"error": "..."}`. Golden bodies: `services/online/src/test/resources/api/`.

| Method and path | Auth | Does |
|---|---|---|
| `POST /installs` | - | `{gameId, name}` → `201 {installId, token, name}`. The game keeps the token. |
| `PUT /installs/me/name` | install | `{name}` → `{name}` |
| `GET /ip` | - | `{yourAddress}`: the address the service sees |
| `GET /games/{g}/boards` | - | `{boards: [{id, order, minScore, maxScore, display}]}` |
| `POST /games/{g}/boards/{b}/scores` | install | `{score, details}` → `{rank, best, improved}`; keeps the install's best |
| `GET /games/{g}/boards/{b}/top?count=10` | optional | `{entries: [{rank, name, score, details, isMe}]}`, count 1 to 100 |
| `GET /games/{g}/boards/{b}/around?range=4` | install | Entries around the caller's rank (range 0 to 25); empty without a score |
| `POST /games/{g}/codes` | install | `{port, protocol, lanAddresses, code?}` → `201 {code, publicAddress, ttlS}` |
| `PUT /games/{g}/codes/{code}` | install (the host) | Heartbeat: `204`, `404` expired, `403` another install's code |
| `DELETE /games/{g}/codes/{code}` | install (the host) | Unpublish: `204` |
| `GET /games/{g}/codes/{code}` | - | `{publicAddress, port, protocol, lanAddresses, yourAddress}` |
| `PUT /admin/games/{g}` | admin | Declare a game: `204` |
| `PUT /admin/games/{g}/boards/{b}` | admin | `{order, minScore, maxScore, display}` → the board |
| `DELETE /admin/games/{g}/boards/{b}/scores` | admin | Delete every score of the board, for good: `{cleared}` (how many went) |
| `POST /admin/bans` | admin | `{installId?, ip?, banned}` → `204` |
| `GET /healthz` (no `/v1`) | - | `ok`, or `503` when the database does not answer |

Auth is `Authorization: Bearer <token>`: the install's token, or `ADMIN_TOKEN` for `/admin`. Ranking: the better
score first; a tie ranks the earlier score first. An install submits only to the boards of its own game.

## Environment variables

| Variable | Set by | Meaning |
|---|---|---|
| `PORT` | Render | Port to listen on (8080 when unset) |
| `DATABASE_URL` | Render, from the database | `postgresql://user:password@host/db`. Unset: everything stays in memory (local runs only) |
| `ADMIN_TOKEN` | the human, in the dashboard | At least 24 characters. Unset or shorter: the admin routes answer `403` |
| `TRUSTED_PROXY_HOPS` | `render.yaml` | Which entry of the client address header to take, counted from the right (1 on Render) |
| `CLIENT_IP_HEADER` | `render.yaml` | The header holding the client address: `CF-Connecting-IP` on Render (`X-Forwarded-For` when unset) |

## Client address

Behind Render, the service sees Render's proxy, not the player. Render's edge is Cloudflare, which puts the player's
public address in the `CF-Connecting-IP` header, so `render.yaml` sets `CLIENT_IP_HEADER=CF-Connecting-IP` and
`TRUSTED_PROXY_HOPS=1`. Checked on the live service (2026-12-18) with `/v1/ip`:

- It shows the player's real public address.
- A client cannot set `CF-Connecting-IP` itself: Cloudflare refuses such a request (error 1000) before it reaches the
  service.
- A forged `X-Forwarded-For` sent by the client changes nothing.

`X-Forwarded-For` does not work on Render: its last entries are Render's internal `10.x` addresses, with
`TRUSTED_PROXY_HOPS` at 1 or 2.

Without `CLIENT_IP_HEADER` the service reads `X-Forwarded-For` (the last entry with `TRUSTED_PROXY_HOPS=1`, never one
a client could write). It keeps that default because outside Cloudflare any client can send a `CF-Connecting-IP`
header: set `CLIENT_IP_HEADER=CF-Connecting-IP` only behind Cloudflare. A local run with `TRUSTED_PROXY_HOPS=0` uses
the TCP peer.

## Leaving the free tier

For real players, move to plans that do not sleep or expire (about $13 a month at Render's prices as of 2026-12;
check [render.com/pricing](https://render.com/pricing)):

1. Database: dashboard > `skate-online-db` > **Upgrade**, pick **Basic-256mb**, before the 30 days are over. The data
   stays.
2. Web service: dashboard > `skate-online` > **Settings > Instance type**, pick **Starter** (512 MB, always on).
3. Ask the lead to change `plan: free` to `plan: basic-256mb` (database) and `plan: starter` (service) in
   `render.yaml`, so the Blueprint matches.

## Running it on your machine

`gradlew -p services/online run` (from the repository root) starts the service on `http://localhost:8080` with
everything in memory and no admin routes. Set `ADMIN_TOKEN` in that shell to try them, and `DATABASE_URL` to use a
local Postgres. Agents never run Gradle directly: they use `tools/herdr/build.sh test|lint --module services:online`.

## Changing the service

- A schema change is a new file `services/online/src/main/resources/db/V<n>__<name>.sql` plus its line in
  `Migrations.FILES`. Never edit a migration that has been deployed. The service applies new ones at startup.
- The SQL stays portable (no `ON CONFLICT`, times as epoch milliseconds): the tests run `PostgresStore` on H2 in
  PostgreSQL mode, since the herd's build host has no Docker.
- A changed request or response body changes its golden file in `services/online/src/test/resources/api/` and the
  engine's client (`engine/net/online`) in the same change.
