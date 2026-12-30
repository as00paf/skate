# Joining an online game by code (builds without Steam)

How players join a hosted game with a 6-character code from the Skate online service, and what the host's network
needs. Design: `docs/design/NET-22.md` §7. Steam builds use Steam lobby codes instead and need none of this.

## Setting it up

Fill the project's Online settings (Project Settings > Online, or `"online"` in `project.json`): the service's URL
(`serviceUrl`) and the game's id on it (`gameId`). Each run's `ctx.net` then uses the service for codes; without them,
`host({visibility: "code"})` hosts without a code (a log line says so) and players join by address.
The first time a game hosts by code it registers its install with the service (the same online identity as the
leaderboards), so hosting needs the service to answer once; joining by code needs no identity.
The identity belongs to the service address and the game id: another address gets its own, and going back finds the first
again. When the service answers that it does not know the identity (401 with its own error text, after its database was
reset), the game registers again and publishes the code. Timeouts, server errors, rate limits, bans and a 401 from
something else on the way (a sign-in page) keep it. It is replaced at most once in 15 minutes.

## How it works

1. The host starts hosting by code. The game listens on its UDP port (Project Settings > Network > Port, 27015 by
   default) and registers with the online service, which answers with a code such as `7KQ2MX`. The game shows it.
2. While the game is hosted, the host's game tells the service it is still there every 30 seconds. A code the service
   has not heard from for 90 seconds stops working. When the host leaves, the code is removed at once.
3. A player types the code. Case, spaces and dashes do not matter, and `O`, `I` and `L` count as `0`, `1` and `1`.
   The service answers with the host's address. When the player is on the same home network as the host, the game
   tries the host's local addresses first. Then it connects straight to the host over UDP: game traffic never goes
   through the service.

The service only finds the host. It does not relay game traffic.

## What the host needs: forward the UDP port

**Players connect straight to the host's computer, so the host's router must let UDP traffic on the game's port
through.** Joiners need nothing.

1. Find the game's port: Project Settings > Network > Port (27015 unless the project changed it).
2. Find your computer's local address: on Windows, run `ipconfig` and read the IPv4 address of your network adapter
   (for example `192.168.1.20`). Giving the computer a fixed address in the router (a DHCP reservation) keeps the rule
   working after a restart.
3. Open your router's settings (often `http://192.168.1.1` or `http://192.168.0.1`; the address and password are
   usually on a sticker on the router). Find **Port forwarding** (sometimes **Virtual server**, **NAT** or
   **Applications**).
4. Add a rule: protocol **UDP**, external port **27015**, internal port **27015**, internal address your computer's
   address from step 2. Save.
5. The first time the game hosts, Windows asks whether to allow it through the firewall: allow it on private and public
   networks, or add an inbound UDP rule for the port in Windows Defender Firewall.

When a player cannot reach the host, the game says: "Could not reach the host. The host must forward UDP port 27015 to
their computer." (with the project's port).

## When it cannot work

- **No public IPv4 address (carrier-grade NAT)**: most mobile networks and some internet providers share one public
  address between many customers, and port forwarding then does nothing. Hosting from such a network fails unless both
  the host and the players have IPv6. Host from another network, or use a Steam build.
- Automatic port opening (UPnP, NAT-PMP) is not supported: the forwarding is done by hand (human decision,
  2026-12-17).
- Joining by address (`joinAddress("203.0.113.5")`) needs the same forwarding.

## Dedicated server

A server runs the game without a window, a player, a camera or input, so it can stay up on a machine nobody plays on.

1. In the export window tick **Also write a dedicated server** (CLI/MCP: `server=true`, `--server`). Desktop targets only.
2. The export gets a `server/` folder: `skate-server.jar`, `start-server.bat`, `start-server.sh` and `server.properties`.
   A `server.properties` you already edited is kept on re-export.
3. Run the start script from anywhere. It prints the join code and the addresses; players join with
   `ctx.net.join(code)` as usual. Forward the UDP port as described above.
4. Stop it with `stop` (or `quit`, `exit`) on its console, or Ctrl+C.

`server.properties` keys: `port`, `maxPlayers`, `scene` (a scene name instead of the default), `name`, `tags`
and `visibility` (`public`, `friends` or `code`). Flags override the file for one run:
`--port`, `--max-players`, `--scene`, `--name`, `--visibility`, `--code` (same as `visibility=code`), `--config FILE`.

The server is a host with no player of its own: scripts must not assume the local player is a person with a camera or
input. Spawn players from `net.playerJoined` events, not at start. The server jar is the target's own game jar, so a
Windows export produces a server that runs on Windows.

## Steam builds

With Steam running and the project's transport on `AUTO`, `host({visibility: "code"})` creates a Steam lobby that
carries the code, and `join(code)` finds that lobby on Steam and connects through Steam's network. Nobody forwards a
port and the online service is not used. The code looks the same (6 letters and digits). Players on a Steam build
and players on a build without Steam cannot join each other's codes.

- A code game does not appear in `findGames`, but the host's Steam friends can see it and join it from their friends
  list.
- `visibility: "public"` games appear in `findGames(tags)` for players of the same game version. `"friends"` games are
  joined through Steam invites: `ctx.net.invite()` opens Steam's invite dialog, and the invited player's game gets
  `net.inviteAccepted`.

## For engine developers

- `JoinCodeResolver` (`engine/net/JoinCodes.kt`): `publish`, `heartbeat`, `unpublish`, `resolve`.
  `ServiceJoinCodeResolver` (`engine/net/online`) implements it over the service's `/v1/games/{g}/codes` routes.
- `HostedJoinCode`: publish, heartbeats every 30 s (`runHeartbeats` in the session's scope), publish again with the
  same code after the service forgot it (restart, deploy, expiry), unpublish on leave.
- `joinByCode` / `connectFirst`: check the text, resolve, refuse another protocol before connecting, try the
  candidates in order, and fail with `JoinMessages.unreachableHost(port)`.
- `joinCandidates`: LAN addresses first only when the joiner's public address equals the host's; otherwise the public
  address alone (a private address from another network could reach an unrelated machine).
- `LanAddresses.local()`: the host's LAN addresses sent with the code. A session reads them once, when hosting starts
  (Windows needs milliseconds per network adapter): a network that changes later shows after hosting again.
- `OnlineJoinCodes.create()` (NET-33): the `JoinCodeService` of the project's Online settings, null without a service.
  `Engine.newNetSession` passes it to every run's session. Hosting authenticates with `Online.installToken()`, the run's
  service identity (none when the run keeps its scores on Steam, where Steam lobbies carry the code instead).
- Wire bodies: golden fixtures in `services/online/src/test/resources/api/codes-*.json`, shared with the service.
