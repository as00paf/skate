# NET-30: Steam leaderboards as an optional `ctx.leaderboards` backend

## What changed

The project's Online settings have a new field, `leaderboardBackend`: `"service"` (default, the Skate online
service with the local board as fallback) or `"steam"`. With `"steam"`, a run where Steam started keeps scores on
Steam's own leaderboards, one per declared board id, created on first use with the board's order (ascending for
times) and display (`timeMs` shows as a time). Steam players then have their own boards, apart from the service's.
A run without Steam (DRM-free build, Steam not running, Android) logs
`Online: Steam leaderboards are selected but Steam is not running; using the online service` (or `the local board`)
and uses the service as before.

On Steam boards:
- names are the players' Steam names; `setName` only names this device's local-board entries;
- every score is also kept on the local board, which answers (`page.online == false`) while Steam does not;
- a score Steam could not take is sent again (the best per board) after the next call Steam answers, during the
  same run.

## Where to set it

In `project.json`, under the Online settings (`Project.online`, ECS-62):

```json
"online": { "leaderboards": [ { "id": "laps", "order": "ascending", "display": "timeMs", "maxScore": 600000 } ],
            "leaderboardBackend": "steam" }
```

The Project Settings panel (EDT-207) and the `project.setOnlineSettings` operation (CLI-33) do not show the field
yet; edit the file by hand until they do. Scripts reach the boards through `ctx.leaderboards` (SCR-46).

## Covered by unit tests (agent)

`SteamLeaderboardsTest` (over `FakeSteamBoards`, a fake of Steam's board API) and `PlatformServicesTest`:
backend choice by the setting and by whether Steam runs, Steam rank and "new best" on submit, names, details and
the local player in pages, around-me rows, offline fallback and resend, refused scores, the setting's wire name.

## Manual check (needs Steam; not run by the agent, its machine has no Steam client)

Needs Steam running and logged in, a project with Steam on (Project Settings > Steam, app ID 480 Spacewar works for
leaderboards) and a script that calls `ctx.leaderboards` (or the Feature Showcase leaderboard demo once it exists).

1. Set `"leaderboardBackend": "steam"` and declare a board `points` (descending). Press Play.
   Expected: no "Steam is not running" line in the Console.
2. Submit 100 on `points`, then `top("points")`.
   Expected: `submit` answers `ok = true, online = true, rank >= 1, improved = true`; `top` is online and lists
   your Steam name with 100, `isMe = true`. With app 480 other players' Spacewar scores on a board of the same
   name may show: use an unusual id (`skate_net30_test`) to get an empty board.
3. Submit 50. Expected: `improved = false`, the top still shows 100 (Steam keeps the best).
4. Open the Steam overlay (Shift+Tab) > the game's page, or the app's Steamworks leaderboard page (your own app ID).
   Expected: the board exists with your score.
5. Set Steam offline (Steam > Go Offline...), submit 200, then `top`.
   Expected: `online = false`, the local board lists 200, 100, 50 under the name the game set.
   Go back online, call `top` again: it is online and, one call later, shows 200.
6. Quit Steam, press Play again. Expected: the Console shows the "Steam is not running; using ..." line and the
   service (or local) board answers.
7. Set `"leaderboardBackend": "service"` with Steam running. Expected: scores go to the Skate service as before
   (NET-24's steps), not to Steam.
