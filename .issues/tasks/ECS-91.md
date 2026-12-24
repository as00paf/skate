id: ECS-91
title: Saving a scene outside Scenes/ writes the wrong file and can overwrite another scene
status: doing
priority: P0
assignee: skate-assets
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found by skate-cli in CLI-72, confirmed in the code by the lead: SaveSceneCommand and SceneManager.saveScene write every scene to Scenes/<scene name>.scene, whatever file it was opened from. A listed scene in another folder (Extra/Race.scene, or one moved in the Asset Browser) is saved to the wrong file and overwrites Scenes/Race.scene when that exists. Save a scene to the file it was loaded from. Check autosave, Save As, rename, duplicate, the terrain and .nav files beside a scene, two open scenes with one name, and the CLI's save.
- Done when: a scene in any project folder saves to its own file by every way of saving, and no save writes over another scene's file.
