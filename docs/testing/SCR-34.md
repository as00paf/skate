# SCR-34: scripts read the `--input` timeline of `skate run`

Build the CLI first: `gradlew.bat :tools:cli:installDist`, then run `tools\cli\build\install\skate\bin\skate.bat`
(written `skate` below) from the repository root. No window or GPU is needed.

1. In an empty folder such as `C:\tmp`, create a project: `skate create InputCheck --dir C:\tmp`. The project folder
   is `C:\tmp\InputCheck` and its default scene `MainScene`.
2. Create `C:\tmp\InputCheck\Assets\Scripts\Reader.lua`:

   ```lua
   function onUpdate(ctx, dt)
     if ctx.input.isActionDown("jump") then error("saw jump") end
   end
   ```

3. Attach it to a new object of the scene:
   - `skate op entity.create C:\tmp\InputCheck --scene MainScene --name Reader`
   - `skate op component.add C:\tmp\InputCheck --scene MainScene --entity Reader --type ScriptComponent`
   - `skate op script.setPath C:\tmp\InputCheck --scene MainScene --entity Reader --path Assets/Scripts/Reader.lua`
4. `skate run C:\tmp\InputCheck --frames 10`. Expected: exit code 0 (`echo %ERRORLEVEL%` prints `0`): with no
   timeline nothing presses `jump`.
5. Write `C:\tmp\InputCheck\moves.jsonl` with the single line `{"frame": 2, "action": "jump", "press": true}` and run
   `skate run C:\tmp\InputCheck --frames 10 --input C:\tmp\InputCheck\moves.jsonl`. Expected: the run fails with
   `Script errors in scene 'MainScene':` followed by `Assets/Scripts/Reader.lua:2: ... saw jump`, and the exit code
   is not `0`: the script read the scripted action.
6. Change the timeline's frame to `20` (after the last frame) and run step 5 again. Expected: exit code 0.

Covered headlessly by `SceneRunOpTest.SceneRun_GivesScriptsTheTimelinesActions` (steps 4 and 5 on a created project)
and `SceneScriptsTest.Update_ScriptsReadTheGivenServicesInput`. The agent did not run the CLI by hand.
