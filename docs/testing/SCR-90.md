# SCR-90: script hot reload without a hitch

1. In the editor, create a project from the **Feature Showcase** template, open the `FeatureShowcase` scene and press **Play**.
   Wait until the scripts run: **P** raises the number on the `[Input]` label.
2. While it plays, open `Assets/Scripts/ShowcaseInput.kts` of the project in any text editor, change `presses += step` to
   `presses += step + 9` and save. Within a few seconds the console shows `Reloaded` for the script and the number is back
   at 0; the game keeps running. **P** now adds 10.
3. Undo the change and save: `Reloaded` again, and **P** adds 1.
4. Save the file without changing it: nothing is reloaded.

An exported game has no hot reload; there is nothing to see but the steadier frame time. Times: BUG-048 in `docs/bugs.md`.
