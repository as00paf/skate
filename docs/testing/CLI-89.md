# CLI-89: `skate online clear-board`

What changed: `skate online clear-board <project> <board> --confirm` (operation `online.clearBoard`, MCP tool
`online_clearBoard`) deletes every score of one leaderboard on the online service. It cannot be undone. You run it,
never an agent.

## Steps (Git Bash or WSL, with the `skate` CLI installed)

Steps 1 to 4 send nothing. Step 5 needs the deployed service (with NET-43) and its admin token.

1. Create a throwaway project and give it an online service and a board:
   ```bash
   skate create ClearTest --dir /tmp/skate-clear
   skate op project.setOnlineSettings /tmp/skate-clear/ClearTest --settings \
     '{"serviceUrl":"https://<your service>.onrender.com","gameId":"cleartest",
       "leaderboards":[{"id":"laps","order":"ascending","minScore":1000,"maxScore":600000,"display":"timeMs"}]}'
   ```
2. No confirmation: `skate online clear-board /tmp/skate-clear/ClearTest laps`. Expected: exit 1, `Nothing was sent`, the
   board `laps`, the game, the service address and `cannot be undone`.
3. Dry run: `skate op online.clearBoard /tmp/skate-clear/ClearTest --board laps --confirm --dry-run`. Expected: exit 1,
   `Nothing was sent: a dry run cannot clear`.
4. No token: `unset SKATE_ONLINE_ADMIN_TOKEN`, then `skate online clear-board /tmp/skate-clear/ClearTest laps --confirm`.
   Expected: exit 1, `SKATE_ONLINE_ADMIN_TOKEN is not set`.
5. For real, on the throwaway game `cleartest` only:
   ```bash
   export SKATE_ONLINE_ADMIN_TOKEN='<the token>'
   skate online sync-boards /tmp/skate-clear/ClearTest
   skate online clear-board /tmp/skate-clear/ClearTest laps --confirm
   ```
   Expected: `{"serviceUrl":...,"gameId":"cleartest","board":"laps","cleared":0}` (the new board has no scores). With the
   board `nope` instead of `laps`: exit 1, `NOT_FOUND`.

## Run by the agent

The request, the refusals (no confirmation, no token, dry run, 401, 403, 404) and a lost answer are covered against a
fake service (`OnlineOpsTest`, `OnlineServiceClientTest`, `CliArgumentsTest`, `OperationCommandsTest`). Step 5 was not
run: the agent never holds the admin token and never calls the live service.
