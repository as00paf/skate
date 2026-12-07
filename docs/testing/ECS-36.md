# ECS-36: opening a project sets its scenes up behind the loading screen

1. **Open Project** on a project with MainScene (e.g. one made from the skateboarding template). The loading screen's
   "Reading project" step takes a little longer and the final step is shorter; the editor does not freeze at the end.
2. The scene looks and behaves as before: hierarchy, transforms, models, the player's animations, and Play.
3. Feature Showcase project: edit `Assets/Prefabs/ShowcaseCrate.prefab` in its prefab tab (e.g. scale 2), save, close
   the project, reopen it: `[Prefabs] Instance` follows the prefab (scale 2, still orange) and the scene tab shows
   unsaved changes.
