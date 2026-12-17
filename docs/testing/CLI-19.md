# CLI-19: testing scenario image expectations and `--update-baselines`

Needs an installed engine on the PATH (`tools/herdr/build.sh dist`, or `gradlew.bat installDist`) and a desktop
session with a GPU: the capture opens a hidden window (nothing shows on screen).

1. Make a project with a cube and a camera that sees it:
   ```
   skate create Looks --dir %TEMP%
   cd %TEMP%\Looks
   skate op scene.list .
   skate op entity.createPrimitive . --scene MainScene --type CUBE --name Box
   skate op entity.create . --scene MainScene --name ShotCam --position 0,1,5
   skate op component.add . --scene MainScene --entity ShotCam --type CameraComponent
   skate op material.assign . --scene MainScene --entity Box --kind override
   skate op material.edit . --scene MainScene --entity Box --values "{\"baseColor\":[0.2,0.6,0.9,1]}"
   ```
   (Use the scene name `scene.list` prints if it is not `MainScene`.)
2. Create `Scenarios\box.scenario.json`:
   ```json
   {
     "frames": 3,
     "expect": {
       "images": { "at": [0, 3], "camera": "ShotCam", "width": 320, "height": 180 }
     }
   }
   ```
3. `skate test .`: exit code 1; stderr shows `Scenarios/box.scenario.json:4: images[0]: no baseline
   Scenarios/box.baselines/frame-0000.png: check the shot ..., then run skate test --update-baselines` (and the same
   for `images[3]`).
4. `skate test . --update-baselines`: exit code 0; `Scenarios\box.baselines\frame-0000.png` and `frame-0003.png`
   exist and show a blue cube.
5. Run `skate test .` three times: each exits 0, and each `images[...]` check says `0 of 57600 pixels differ`.
6. Change the colour: `skate op material.edit . --scene MainScene --entity Box --values "{\"baseColor\":[0.9,0.2,0.2,1]}"`.
   `skate test .`: exit code 1; stderr shows `images[3]: 2316 of 57600 pixels differ (4.021%), ...; diff
   Captures/scenarios/box-<time>/diff-0003.png, sheet Captures/scenarios/box-<time>/compare.png ...` (the counts depend
   on the cube's size on screen). Open `compare.png`: per shot, the blue baseline, the red shot and the diff with the
   cube in red on a pale background.
7. Add `"masks": [[100, 40, 120, 100]]` to `images` (a box over the cube) and run `skate test .`: exit 0, the cube is
   left out. Remove the mask; add `"maxDiff": 0.05` instead: exit 0 (about 4% differ).
8. MCP: with the Skate MCP server connected, `scenario_run` on the failing scenario returns the report and the
   `compare.png` sheet as an image; `scenario_run` with `updateBaselines: true` rewrites the baselines.

Run by the agent: steps 3-6 as `ScenarioImagesGpuTest` (the real GL capture host: baselines written, three unchanged
runs pass at the strict defaults, a base colour change fails with 2316 differing pixels, a diff and the compare sheet)
and `ScenarioImagesTest` (missing baselines, update, three passing runs, a changed corner, a capture failure). Not run by the agent:
the installed `skate` binary itself (step 1's commands), step 7 by hand and step 8 (an MCP client).
