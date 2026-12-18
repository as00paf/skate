# CLI-33: project.setOnlineSettings and `skate online sync-boards`

What changed: two operations for the Skate online service (docs/design/NET-22.md §5.3, §6.2), in the CLI and as MCP
tools (`project_setOnlineSettings`, `online_syncBoards`).

- `project.setOnlineSettings --settings <json>` sets the project's whole `online` block (`serviceUrl`, `gameId`,
  `leaderboards[]`, `leaderboardBackend`: `service` or `steam`). Undoable; settings with problems (bad URL, bad or
  duplicate board id, min above max) are refused with the problem names.
- `skate online sync-boards <project>` (alias of `online.syncBoards`) sends the declared boards to the service. The
  admin token is read only from `SKATE_ONLINE_ADMIN_TOKEN` in your shell; it is never an argument.

## Steps (Git Bash or WSL, from the engine checkout, with the `skate` CLI installed)

1. Create a throwaway project: `skate create OnlineTest --dir /tmp/skate-online`.
2. Set its Online settings (use your service URL from docs/online-service.md, or a fake one for steps 3-4):
   ```bash
   skate op project.setOnlineSettings /tmp/skate-online/OnlineTest --settings \
     '{"serviceUrl":"https://<your service>.onrender.com","gameId":"onlinetest","leaderboardBackend":"service",
       "leaderboards":[{"id":"laps","order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"}]}'
   ```
   Expected: `{"changed":true}`, and the `.skateproject` file now has an `online` block with the `laps` board.
3. Refused settings: run step 2 with `"serviceUrl":"nope"`. Expected: exit 1 and `SERVICE_URL_INVALID`.
4. No token: `unset SKATE_ONLINE_ADMIN_TOKEN; skate online sync-boards /tmp/skate-online/OnlineTest`. Expected: exit 1,
   `SKATE_ONLINE_ADMIN_TOKEN is not set`.
5. Real sync (needs the deployed service and its admin token):
   ```bash
   export SKATE_ONLINE_ADMIN_TOKEN='<the token>'
   skate online sync-boards /tmp/skate-online/OnlineTest
   curl https://<your service>.onrender.com/v1/games/onlinetest/boards
   ```
   Expected: `{"serviceUrl":...,"gameId":"onlinetest","synced":["laps"]}`, and the curl lists the `laps` board. A wrong
   token fails with `UNAUTHORIZED` or `FORBIDDEN` and `(check SKATE_ONLINE_ADMIN_TOKEN)`.
6. MCP: in an MCP client on the project, `project_setOnlineSettings` and `online_syncBoards` behave as steps 2-5.

## Run by the agent

Steps 2-4 and the MCP tools are covered headless (`OnlineOpsTest`, `OnlineCliTest`, `OnlineToolsTest`); step 5 used an
in-process fake service, not the deployed one (the agent never holds the admin token).
