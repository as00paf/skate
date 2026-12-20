# SCR-55: `ctx.leaderboards` in headless runs

## Cause

`ctx.leaderboards` reads `Online.leaderboards`. In Play and the exported game, `PlatformRuntime.start` calls
`Online.start` (the project's Online settings), and `PlatformSystem` calls `Online.pump()` every frame, which runs
the answers. The headless engine of `scene.run` / `skate test` (`HeadlessPlayEngine`, `editor/operations/ScenePlayer.kt`)
creates no `PlatformRuntime`, so:

1. nothing ever pumps the client: no callback ever runs (the game stays on "Leaderboard: loading...");
2. `Online.leaderboards` falls back to a default client with blank settings, so even a project service URL pointing
   at a local fake is never called.

Headless frames are also not paced in real time: 200 frames can run in a fraction of a second, before any HTTP
answer could arrive, so a run's result would depend on the wall clock.

## Scripting side (this task)

- `ScriptingSystem` (through `OnlineAnswers`) pumps `ctx.leaderboards`' client before the scripts of each running frame, while a script call
  waits for its answer (`ScriptRuntime.pendingOnline`, counted by `GameScriptLeaderboards`). A run without calls
  never asks for the client, so it starts no online thread. In Play, `PlatformSystem` already pumped; the second pump
  has nothing left to run.
- `ScriptingSystem.waitForOnline` (off by default; the headless engine turns it on): before the scripts update, wait
  up to `onlineWaitMillis` (10 s, past the client's own 8 s answer timeout after which the local board answers) until
  every pending call has its answer. Each callback then runs the frame after its call, whatever the wall clock. Calls
  still unanswered at the limit are forgotten (one console warning), so a dead client cannot stall every frame.
  `ScriptRuntime.stop` also forgets them.
- Test: `engine-runtime/.../scripting/HeadlessLeaderboardsTest` drives a Lua script through `SceneScripts` (the
  headless runner) against the real `OnlineLeaderboards` over `FakeLeaderboardService`. The fake answers 60 ms late
  on the client's own thread, and the top list reaches the script's callback on frame 2.

## Headless wiring (CLI, `HeadlessPlayEngine`)

Not in this branch: `ScenePlayer.kt` belongs to skate-cli. What the headless engine must do, with the hunk below:

- start the run's online client from the project's Online settings, **but never against the live service**: the
  service URL comes only from `SKATE_ONLINE_URL` (a test service: a local fake); without it, the URL is blank and the
  local board answers. Tests must never register installs or post scores on the live service;
- keep the online files (identity, local boards) in the run's temp folder (`savesDir`), so a run starts from an empty
  board and never writes a test token into the player's real identity file;
- turn on `waitForOnline`;
- shut the client down on `close`.

```kotlin
// ScenePlayer.kt, HeadlessPlayEngine.init, after `savesDir = RunSaves.redirect(...)`:
            // SCR-55: ctx.leaderboards in headless runs. Never the live service: SKATE_ONLINE_URL names a test
            // service, otherwise the local board answers. Files stay in the run's folder; each answer reaches its
            // script the frame after the call.
            val online = OnlineConfig.settings.copy(serviceUrl = System.getenv(ONLINE_URL_ENV).orEmpty().trim())
            Online.start(online, directory = savesDir?.let { File(it, "Online") }, platform = NoOpPlatformServices(),
                log = { engine.logger.log(it, LoggerService.LogLevel.WARN, source = "engine") })
            engine.systemManager.getSystem<ScriptingSystem>()?.waitForOnline = true

// HeadlessPlayEngine.close, before engine.destroy():
            Online.shutdown()

// HeadlessPlayEngine companion (or a top-level const):
        /** A test service for `ctx.leaderboards` in headless runs (docs/scripting-api.md, SCR-55). */
        const val ONLINE_URL_ENV = "SKATE_ONLINE_URL"
```

`Online` is one per process. `NetSceneRun` builds several `HeadlessPlayEngine`s at once (host and clients): they
start the same settings and directory family, so it should start and shut `Online` once for the whole run (or count
the engines), not once per engine. Otherwise the first engine to close shuts the client down for the others. With a
single engine (`scene.run`, `skate test`), the hunk is enough.

A CLI test: a project with one board and a Lua script whose `top` callback logs the rows. `SKATE_ONLINE_URL` is not
settable from a JVM test, so read it through a parameter (`HeadlessPlayEngine(..., onlineUrl = System.getenv(...))`)
that the test passes. Point it at `FakeLeaderboardService` behind a JDK `HttpServer`, or check the local-board path
with no URL (`online = false`, the score submitted earlier in the run).
