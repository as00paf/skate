---
name: skate-project
description: "Work on MyGame, a Skate engine game project. Covers the project layout, settings, assets and their .meta files, asset references, strings and input actions. Use for project settings, assets, imports, files, input actions and starting a new game. Not for scene content (skate-scenes) or exports (skate-ship)."
---

# Skate project: MyGame

Read `AGENTS.md` at the project root first: it describes the project layout, the asset reference rules, the script
API and the headless `skate` commands.

Checklist for every change:

1. Make sure the Skate editor does not have the project open before editing `.scene`, `.prefab` or `.skateproject`
   files by hand.
2. Keep asset references project-relative (`Assets/...`) or engine references (`engine:...`); never absolute paths.
3. Move or delete an asset together with its `.meta` file.
4. Run `skate validate .` (and `skate run . --frames 120` for gameplay changes) and fix what it reports.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
- [`references/templates.md`](references/templates.md): Project templates
