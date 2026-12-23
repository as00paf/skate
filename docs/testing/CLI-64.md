# CLI-64: every headless run starts as a new player

There is no new scene content: the steps use the Feature Showcase's own Achievements station. In a checkout that has
CLI-64, run `tools/herdr/build.sh dist` and open a terminal where `skate` is that install (`bin/skate`, see
docs/cli.md), then `skate sample --dir <folder>`. It prints the project folder, `<project>`.

1. In `<project>/Scenarios/areas`, copy `achievements.scenario.json` to `achievements2.scenario.json`. It takes two of
   the three stars and checks that the third is still there.
2. Run `skate test <project> Scenarios/areas/achievements.scenario.json Scenarios/areas/achievements2.scenario.json`.
   Expected: exit code 0 and `"passed":2`. Before, the second scenario started with two stars taken, so it took the
   third and failed on `positions.[Achievements] Area/[Achievements] Star 3`.

Quests, currencies, shop stock and the local leaderboard start fresh the same way. The progress of your own exported
games is not touched: runs only reset their temporary folder.
