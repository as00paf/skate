# NET-22: online play for game makers (human test plan)

What NET-22 gives a game maker, checked end to end: `ctx.net` (host, join by address or code, players, shared
state, messages, per-player input, replicated objects and script fields), `ctx.leaderboards` with the local fallback,
the Feature Showcase's **Online** station that uses them, and the AI kit's `skate-online` skill. Design:
`docs/design/NET-22.md`. The slices' own plans: `NET-23`, `NET-24`, `NET-29`, `NET-33`, `CLI-34`.

## What the agents checked (no human needed)

- `FeatureShowcaseOnlineTest`: offline, the station's race runs against the pacer and the time lands on the local
  board, labelled **Local**; online, a host and a client over the in-process network (a fake online service, no
  sockets): the client's **Start race** reaches the host as a message, the countdown is shared, the host moves the
  client's racer from the client's net input, the replicated `Racer` fields and the Transform reach the client, and
  only the client submits its time. The panel stays whole on a phone, 4:3, 16:9 and 32:9.
- `Scenarios/areas/online` (headless, on a new showcase project): Start, hold Run, lane 1 finishes while the pacer
  is still running, no error. `scene.run --clients 1` on the showcase: the host and the client connect and both load
  the scene.
- An exported showcase pack (`build.sh run game`, real window): the countdown, **Lane 1 wins**, and the time on
  **Best times (Local)**.
- `AiKitSyncTest` and `AiKitWorkedExamplesTest`: the kit's `skate-online` skill names only existing operations and
  script members, and its worked example (net actions, a board, `scene.run` with one client) runs on a new project.

Not run by the agents: anything with two computers, a router, the deployed online service or Steam (one machine, no
service deployment, no Steam client).

## Setup

1. Create a project from the **Feature Showcase** template (New Project wizard, or `skate sample --dir <folder>`).
2. Open the project's `.skateproject` file in a text editor. Expected: `"network"` holds `"netActions":
   ["showcase.online.run"]`, and `"online"` holds the board `showcase.online.race` (`ascending`, `timeMs`, 1000 to
   600000) and an empty `serviceUrl`. (The editor has no panel for these yet; `skate op project.setNetConfig` and
   `project.setOnlineSettings` change them.)
3. File > Export Project for Windows. The game is in the project's `Builds/` folder (`game.bin` beside the player).

## 1. Offline (one game)

1. Press Play. In the area list open **Systems** and click **Online (Host / Join, race)**. Expected: the
   camera flies to two lanes with an orange and a cyan cube on the start line, and the **Online race** panel opens at
   the top centre: "Offline, 1 player. Host, or Join an address (empty: 127.0.0.1) or a code.", a name and an address field,
   Host / Join / Leave, **Start race**, **Best times (Local)** with five "-" rows, and **Players** with the pacer in lane 2.
2. Press **O** (or click **Start race**). Expected: "3...", "2...", "1...", then "Go! Hold U".
3. Hold **U**. Expected: the orange cube runs to the finish line (about 2 s) while the cyan pacer runs on its own;
   "Lane 1 wins. O: race again"; the board shows `1. <your name>   2.xx s`.
4. Race again a few times, once slower. Expected: the board keeps the times in order, best first.
5. Click another area in the list. Expected: the panel closes. Click **Online** again, then **Close**: it closes.
6. Switch the game language to French (pause menu). Expected: the panel's texts are French, no `!!key!!`.

## 2. Two games on one computer (loopback)

1. Start the exported game twice (or the editor's Play and one exported game). In both, open **Online**.
2. Game A: click **Host**. Expected: "Hosting, 1 / 2 players. Players join with ..." (an address, or a code when the
   project has a service). Windows may ask to allow the game through the firewall: allow it.
3. Game B: leave the address field empty and click **Join**. Expected: "Joining...", then "Connected, 2 / 2 players.
   The host starts the race."; game A shows "Hosting, 2 / 2 players".
4. Game B: press **O**. Expected: both games show the same countdown (a client's Start is a request to the host).
5. Hold **U** in game B only. Expected: in both games the **cyan** cube (lane 2) runs; the orange one waits (with two
   players there is no pacer). Game B's board gets game B's time; game A's board does not.
6. Hold **U** in game A. Expected: the orange cube runs; once both finish, "Lane N wins" in both games.
7. Game B: **Leave**. Expected: game B is "Offline", game A shows 1 player and its cyan cube is a pacer again.
8. Game A: **Leave** while B is connected (join again first). Expected: game B shows "Game ended: the host left
   (hostLeft)".

## 3. Two computers on the same network (LAN address)

1. On computer A, host (as above). Find A's address: the panel shows it, or `ipconfig` (IPv4, e.g. `192.168.1.20`).
2. On computer B, type that address in the field and click **Join**. Expected: connected; repeat steps 4-6 of part 2.

## 4. Two computers on different networks, by join code (needs the online service)

Needs the online service deployed (`docs/online-service.md`) and the host's router forwarding **UDP 27015** to the
host's computer (`docs/online-join-codes.md`, *What the host needs*).

1. Set the showcase's service URL and a game id (`skate op project.setOnlineSettings <project> --settings ...`, the
   whole block with the board kept; see `docs/online-service.md`). Run
   `skate op online.syncBoards <project>` with `SKATE_ONLINE_ADMIN_TOKEN` set. Expected: the board is created.
2. Export and copy the game to both computers.
3. Computer A: **Host**. Expected: within a minute (a sleeping service wakes up) the status shows a 6-character code.
4. Computer B: type the code (case and dashes do not matter) and **Join**. Expected: connected; race as in part 2.
5. Without the port forwarding on A's router: expected on B: "Failed: the host did not answer (hostUnreachable)".
   The Console also says that the host must forward UDP port 27015.
6. A's leaving removes the code: joining it again fails ("no game has this code" or the same message).

## 5. Online leaderboard and the offline fallback (needs the online service)

1. With the service set up as in part 4, race once. Expected: the board title says **Best times (Online)** and lists
   your time; the same board seen from computer B lists both players' best times.
2. Pull the network cable (or turn Wi-Fi off) and race again. Expected: within 8 s the board says **Best times
   (Local)** and still shows your local times; nothing freezes.
3. Plug the network back and race once more. Expected: the board goes back to **Online**, and the time made offline
   is on the online board (it was queued).

## 6. Steam (needs two Steam accounts and the game set up on Steam)

1. Turn Steam on with the app id (`skate op project.setSteamSettings`, 480 for Valve's test app). Export with Steam.
2. On two computers, each logged in to a different Steam account: A hosts. Expected: a code appears at once (a Steam
   lobby, no service), and no port forwarding is needed.
3. B joins with the code. Expected: connected through Steam; race as in part 2.
4. NET-29's steps (`docs/testing/NET-29.md`) cover invites and the game list.

## 7. The AI kit

1. Create a new project (any template). Expected: `.claude/skills/skate-online/SKILL.md` (and the Copilot copy under
   `.github`) exists; `AGENTS.md` lists `skate-online` ("Multiplayer, ctx.net, ctx.leaderboards, join codes and
   boards"); `skate-ship` no longer holds the multiplayer settings and points to `skate-online`.
2. Ask an AI agent in the project to "add a two-player online race with a best-times board". Expected: it reads
   `skate-online`, sets the net actions and the board, and tells you the host must forward UDP 27015.
