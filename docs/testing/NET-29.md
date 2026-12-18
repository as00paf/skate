# NET-29: Steam lobby join codes, findGames, invites (NET-22 slice 22b)

## What a human can test now

Nothing in a game yet: scripts reach `NetSession` through `ctx.net`, which comes with the script facades (NET-22
slice 22h, SCR). Until then the steps below are the ones to run once `ctx.net` exists. They need **two PCs, two Steam
accounts that are friends, Steam running and logged in on both**, and a project with Steam on (Project Settings >
Steam, a real app ID or 480 Spacewar) and the network transport on `AUTO`. The agent ran none of them: its machine
has no Steam client.

### 1. The spike: is an invisible lobby found by its code? (decides the follow-up)

The engine ships code games as **public** lobbies (the fallback). To check whether invisible lobbies would work,
a developer changes `lobbyVisibility` in `engine-runtime/.../engine/net/session/SessionCore.kt` to map
`VISIBILITY_CODE` to a new `LobbyVisibility` entry that `SteamPlatformServices` maps to `LobbyType.Invisible`, builds
both PCs, then runs steps 2 and 3. Report to the lead: does step 2 join? Does the host appear in PC B's Steam friends
list as "in a lobby"?

### 2. Join by code

1. PC A: host with `ctx.net.host({visibility: "code"})` and show `ctx.net.code`. Expected: a 6-character code
   appears within a few seconds (`net.code` event).
2. PC B: type the code (lower case and a dash are fine, `abc-123`) into the game's join field, which calls
   `ctx.net.join(code)`. Expected: `net.connected` on B, `net.playerJoined` on A, both see two players. No port
   forwarding on either PC.
3. PC B: leave, then join `ZZZZZZ`. Expected: `net.failed` with "No game has the code ZZZZZZ. It may have ended."
4. PC A: leave. PC B: join the old code. Expected: the same "No game has the code" message.

### 3. The game list

1. PC A: host with `{visibility: "public", tags: {mode: "race"}}`.
2. PC B: `ctx.net.findGames({mode: "race"}, games => ...)`. Expected: one game with A's Steam name as `hostName`,
   1 player and tag `mode = race`. `findGames({mode: "trick"})`: empty.
3. PC A: host with `{visibility: "code"}` instead. Expected: B's `findGames()` does not list it.
4. PC B: `ctx.net.joinGame(game)` on the listed game. Expected: connected.

### 4. Invites

1. PC A: host with `{visibility: "friends"}`, then `ctx.net.invite()`. Expected: the Steam overlay's invite dialog
   opens (Shift+Tab overlay must be enabled). Invite B's account.
2. PC B, game running and offline: accept the invite in the Steam chat. Expected: `net.inviteAccepted` with
   `joined = true`, then `net.connected`.
3. PC B, already in another game: accept again. Expected: `net.inviteAccepted` with `joined = false`, B stays in its
   game.
4. Not wired yet: accepting an invite while B's game is closed starts it with `+connect_lobby <id>`, which the game's
   start-up does not read yet (22h).

## What the agent checked

Unit tests, no socket and no Steam (`FakePlatform` stands in for Steam lobbies and peer networking):

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.net.*" --tests "com.pafoid.skate.engine.platform.*"
```

- `NetSessionLobbyTest`: a code game's lobby data (code, visibility, host name) on a public lobby; joining by a typed
  code (lower case, dash) connects over peers; an unknown code, a code from another protocol, the code of a host who
  left; `findGames` by tag, only public games of this protocol; `joinGame`; no lobbies without Steam or with the
  `DIRECT` transport; `invite()` and accepted invites offline and while in a game.
- `PlatformServicesTest`: `PlatformLaunch.connectLobby` and the no-op lobbies.
- `SteamPlatformServices` (list filters, `Worldwide` distance, lobby data by index, invite dialog, join requests)
  compiles against steamworks4j 1.9 but needs Steam to run: covered only by the steps above.
