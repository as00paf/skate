# NET-24: engine online client (leaderboards with local fallback)

## What a human can test now

Nothing in the editor or a game yet. The client is engine code with no project field, panel, CLI command or script
call reaching it:

- `Project.online` and loading `OnlineConfig` when a project opens: ECS.
- The Online section of Project Settings: EDT. `project.setOnlineSettings`, `skate online sync-boards`: CLI.
- `ctx.leaderboards` for scripts: SCR (NET-22 slice 22h).

The steps for the human (two builds, the deployed service, the network cable pulled) come with those tasks and the
NET-22 test sheet (slice 22j).

## What the agent checked

Unit tests in `engine-runtime`, package `com.pafoid.skate.engine.net.online`, no socket opened:

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.net.online.*" --tests "com.pafoid.skate.engine.platform.*"
```

- `OnlineServiceClientTest`: request and response bodies against the service's golden fixtures
  (`services/online/src/test/resources/api`), routes, bearer, every error status.
- `HttpOnlineHttpTest`: the `HttpURLConnection` transport over fake connections; a waking service (failures, 502 to
  504) is retried until it answers or 75 s pass.
- `OnlineLeaderboardsTest` over `FakeLeaderboardService` (the service's rules, in process): online submit, top and
  around-me; offline answers from the local board; queued scores persist across a restart and reach the service when
  it answers; a service waking from sleep (30 s per request) gets the score in the background; names set offline are
  sent later; refused names; undeclared boards and out-of-bounds scores; a reset service database.
- `LocalLeaderboardsTest`, `OnlineSettingsTest`, `OnlineTest`, `PlatformRuntimeTest` (the run starts the online
  services and the platform pump delivers their callbacks).

Not run by the agent: the real service on Render (not deployed yet), Android.
