# CLI-20: testing `editor.select` and `editor.inspector.set` (CLI and MCP)

First slice of CLI-20: selecting objects and editing the selection as the inspector does. `editor.play`, `editor.shot` and `editor.menu` came later (CLI-49, CLI-51); `editor.menu` and the editor-driven `editor.play` need the editor window.

Build the tools first: `gradlew.bat :tools:cli:installDist :tools:mcp:installDist`. Run each command from the
repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). Use a scratch folder such
as `C:\tmp\sel`.

1. **Make a sample.** Run `skate sample feature-showcase --dir C:\tmp\sel`. Expected: JSON naming
   `C:\tmp\sel\FeatureShowcase\FeatureShowcase.skateproject`.
2. **Listed.** Run `skate ops --area editor`. Expected: `editor.inspector.set  [edit]` and `editor.select  [query]`.
3. **The batch script.** Write `C:\tmp\sel\move.jsonl` with these three lines:
   ```jsonl
   {"op": "entity.createPrimitive", "args": {"scene": "FeatureShowcase", "type": "CUBE", "name": "Box"}}
   {"op": "editor.select", "args": {"scene": "FeatureShowcase", "entity": "Box"}}
   {"op": "editor.inspector.set", "args": {"component": "Transform", "fields": {"translation": "2,3,4"}}}
   ```
   Run `skate batch C:\tmp\sel\FeatureShowcase C:\tmp\sel\move.jsonl`. Expected: three results; the second shows
   `"selection":["Box"]`, the third `"changed":true,"objects":1`; exit code 0. The third line names no scene, so it
   uses the open scene (FeatureShowcase).
4. **Saved.** Run `skate op entity.get C:\tmp\sel\FeatureShowcase --scene FeatureShowcase --entity Box`. Expected:
   the Transform's `translation` is `[2.0, 3.0, 4.0]`. Open the project in the editor: the Box stands at 2, 3, 4 and
   its Inspector shows Position 2 / 3 / 4.
5. **Several objects, one undo step.** In the MCP client (step 7), select two objects (`editor_select` with
   `{"entities": ["Box", "<another root entity>"]}`), then call `editor_inspector_set` with
   `{"component": "Transform", "fields": {"scale": "2,2,2"}}`. Expected: `"objects":2`, and both are scaled. One
   `undo` call puts both back.
6. **Errors name the problem.** `editor.inspector.set` with nothing selected fails with "Nothing is selected in
   'FeatureShowcase': run editor.select first". With `"fields": {"position": "1,1,1"}` it fails with "Transform has
   no field 'position' (fields: translation, rotation, scale)". `editor.select` with `"entity": "Nope"` fails with
   "Entity 'Nope' not found" and keeps the selection.
7. **MCP.** In an MCP client connected to `skate-mcp`, call `project_open` with the sample folder, then
   `editor_select` with `{"entity": "Box"}` and `editor_inspector_set` with
   `{"component": "Transform", "fields": {"rotation": "0,45,0"}}`. Expected: the same results as in the CLI; the MCP
   session keeps the selection between calls.

Covered by tests: steps 3 and 4 by `EditorAutomationCliTest` (a real `skate batch` on a generated project, reopened
after the save), steps 2 and 5 to 7 by `EditorAutomationOpsTest` (select modes, a bad path, the Transform and
component edits on several objects in one undo step, undo and redo, the error messages).
