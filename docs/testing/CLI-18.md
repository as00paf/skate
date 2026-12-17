# CLI-18: testing scenario files and `skate test`

Needs an installed engine on the PATH (`tools/herdr/build.sh dist`, or `gradlew.bat installDist`); no window.

1. Make a project with a falling ball:
   ```
   skate create Balls --dir %TEMP%
   cd %TEMP%\Balls
   skate op entity.createPrimitive . --scene MainScene --type CUBE --name Ground --halfExtents 10,0.5,10
   skate op entity.createPrimitive . --scene MainScene --type SPHERE --name Ball --halfExtents 0.5,0.5,0.5 --body DYNAMIC
   skate op entity.transform . --scene MainScene --entity Ball --position 0,6,0
   ```
   (Use the scene name `skate op scene.list .` prints if it is not `MainScene`.)
2. Create `Scenarios\lands.scenario.json`:
   ```json
   {
     "frames": 180,
     "expect": {
       "positions": { "Ball": { "min": [-1, 1.6, -1], "max": [1, 2.2, 1] } }
     }
   }
   ```
3. `skate test .` prints a JSON report with `"passed":1,"failed":0` and exits 0 (`echo %ERRORLEVEL%` shows 0).
4. Change `"min": [-1, 1.6, -1]` to `"min": [-1, 5, -1]` and run `skate test .` again: exit code 1, and stderr shows
   `Scenarios/lands.scenario.json:4: positions.Ball: Ball at [0.000, 1.9xx, 0.000] is outside min ... on y`.
5. Add `Scenarios\window.scenario.json` with `{"seconds": 3, "expect": {"fpsLow1": 20}}`: `skate test .` reports it
   under `skipped`; `skate test . --windowed` opens the game window for about 3 s and checks the frame rate.
6. MCP: with the Skate MCP server connected, the tool `scenario_run` gives the same report.

Not run by the agent: step 5 with `--windowed` (a real game window) and step 6 (an MCP client). Steps 1-4 are what
`ScenarioCliTest` runs headless.
