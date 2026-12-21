# NET-20: Multiplayer export: dedicated server build

Status: **proposed, awaiting design approval**. No code until approved.
Author: `skate-online`.
Related: `docs/design/NET-22.md` (§7 join codes, §7.5 hands the dedicated server to this task), `docs/design/NET-01.md`.

## 1. Scope

The "client-to-client join codes" half of the task is already delivered by NET-22: `ctx.net.host()` publishes a code
(Steam lobby code or service code, `SessionCodes`, `JoinCodes`) and `ctx.net.join(code)` resolves it. This note covers
what is left: **exporting a multiplayer game also exports a headless server build**, and a peer-to-peer game
(listen-server host) keeps working with codes unchanged.

Non-goals: host migration, a traffic relay, server fleets or matchmaking, an in-editor "launch server" button (NET-22
Q4: humans test on a second machine; agents use `NetTestHarness`).

## 2. Decisions to approve

| # | Proposal |
|---|---|
| D1 | The server is **the same game jar** started with `--server` (no second fat jar, no editor classes). The export adds launch scripts, not another binary. |
| D2 | Server mode: no window, no GL/OpenAL context, no rendering or audio systems. It runs the scene loop at the fixed 60 Hz tick with a sleep-based limiter and the net session as host. |
| D3 | A dedicated host has **no local player**: `ctx.net.isHost` is true, `ctx.net.localPlayer` is null (already specified in NET-22 §7.5). Scripts that assume a local player must guard it; the user doc says so. |
| D4 | Export option **"Dedicated server"** (default on when `NetConfig` is enabled, hidden otherwise) writes `server/` next to the game: `start-server.bat`, `start-server.sh`, `server.properties`. The server shares the game's pack and scenes. |
| D5 | `server.properties` holds: `port` (default `NetConfig` port), `maxPlayers`, `visibility` (`public`/`code`), `scene` (default scene), `name`, `tags`. Command-line flags override them (`--port`, `--max-players`, `--scene`, `--code`). |
| D6 | The server publishes a join code through the same resolver as a hosted game and prints it (plus `address:port`) to the log; clients join with `ctx.net.join(code)` or `joinAddress`. |
| D7 | Server exit: stdin `stop`/SIGTERM saves nothing special and closes the session cleanly (clients see `net.disconnected`). Crash-restart is left to the operator (service manager). |
| D8 | The CLI/MCP gains `project.export` option `server` (rule 15 parity); the editor wizard gets a checkbox with `.tooltip` and EN+FR strings. |

## 3. Slices

1. **Headless game loop** (`engine-desktop` launcher): `--server` parsing, loop without Window/RHI/audio, fixed-tick
   limiter, loads the default scene and starts `NetSession.host`. Test: loop steps N ticks with no GL context
   (non-GPU test); `NetTestHarness` client joins it.
2. **Server config**: `ServerSettings` (properties + flags), code publication and logging, clean shutdown.
3. **Export**: `ProjectExporter` writes `server/` scripts and `server.properties`; `ExportOptions.server`; wizard
   checkbox, strings, CLI/MCP option; export summary lists the server files.
4. **Docs and showcase**: user doc section in the online guide and AI kit, Feature Showcase page (rule 9) shows how to
   start a server and join it by code; a showcase scene whose script handles `localPlayer == null`.

Each slice is independently testable and committed separately.

## 4. Risks

- Systems that assume a render or audio context at construction (`Engine`, `Scene` systems): slice 1 audits and makes
  them optional, guarded by a test that builds the scene with no GL.
- Scripts that read local-only state (camera, input) on the host: the server skips camera/input systems; the doc lists
  what is unavailable.
- Port forwarding is the operator's job for a public server (no relay).

## 5. Testing

Slice 1-2 unit tests over `InMemoryNetwork`/`NetTestHarness`; slice 3 export tests (files written, options
persisted, CLI parity); a manual two-machine check by the human per NET-22 Q4.
