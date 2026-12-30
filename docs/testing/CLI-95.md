# CLI-95: the Tests window runs scenarios in a process of their own

The window now runs scenarios as `skate test` does: with the project's `Code/`, with image checks, and outside the editor.

1. Create a project from the **Feature Showcase** template and open it.
2. **View > Windows > Tests**, then **Run All** (about four minutes).
   Expected: results appear one by one while the editor stays usable. At the end the line above the list says
   **42 passed, 0 failed, 0 skipped**. The two "opened from the legend, T takes ..." scenarios (Swim and Weapons) pass.
3. Click one of the two `Shot:` scenarios at the end of the list.
   Expected: an `images[...]` line says that the shot matches its baseline.
4. Click **Run All** again, wait for the first results (they can take half a minute), then click **Stop**.
   Expected: the results so far stay, the other scenarios are "not run", and in the Task Manager the second Java process of
   the editor is gone.
5. Click **Run All** and close the editor while it runs.
   Expected: no Java process of the editor stays.
6. Open the project again, add a sphere to the scene without saving, and look at the Tests window.
   Expected: a yellow line says that tests run the saved files. It goes away when you save.

`ScenarioProcessTest` covers a crash: the scenario that ran fails with the process's last output, and the others still run in a
new process.

Scripted version of one scenario and of **Stop** (the run lane closes the window after 120 s, too soon for **Run All**):

```
tools/herdr/build.sh project feature-showcase build/projects/cli95
tools/herdr/build.sh run editor --project build/projects/cli95 --script docs/testing/CLI-95.jsonl --seconds 100
```
