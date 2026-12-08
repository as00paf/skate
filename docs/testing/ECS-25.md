# ECS-25: scenes are written in the background

Open MainScene (or the Feature Showcase scene).

1. Move an object and press **Ctrl+S**. The editor does not hitch; the tab's unsaved mark goes away and the console
   says "Scene saved to …MainScene.scene".
2. Close the project and reopen it: the moved object is where you left it.
3. Failure: in Windows Explorer make `Scenes/MainScene.scene` read-only, move an object and press **Ctrl+S**. The
   "Could not save the scene" dialog opens and names the file, and the tab is marked unsaved again. Clear the
   read-only flag and save again: it works.
