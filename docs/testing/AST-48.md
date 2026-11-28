# AST-48 — Input actions packed in exports: how to test

Needs a **new project** and a branch with INP-11.

1. In the Key Bindings panel add a project action (for example `jump_twice`) bound to a key, then save the project. `Assets/Data/input.actions.json` appears.
2. Export with **Pack only** (or Windows) with "only referenced assets" on.
3. The export's `manifest.json` lists `Assets/Data/input.actions.json`.
4. Run the exported game: the console shows no "Input actions ... could not be read" warning and the action responds to its key.
5. Automated: `cmd.exe /c gradlew.bat :test --tests "*EngineDefaultsPackingTest"`.
