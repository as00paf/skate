# ECS-92: a moved project keeps its prefab instances and scene files

Moving, copying or cloning a project no longer rebuilds its prefab instances, and saving gives the same scene file.
The Feature Showcase's `[City] OSM City` is an instance of a prefab that uses models of the project.

1. Create a project from the **Feature Showcase** template, move `[City] OSM City` a little, save (Ctrl+S) and close the
   editor.
2. Copy the whole project folder to another place with Explorer. Open the copy: the scene tab shows no unsaved mark, and
   the city is where you put it. Save.
3. Compare `Scenes/FeatureShowcase.scene` of the copy with the original (for example `fc /b` in a command prompt): no
   difference.
4. Close the editor. In the copy, move one `.glb` file of the city out of its folder under `Assets/Models` (leave its
   `.meta` file). Open the copy and save: that part of the city is a cube, and the scene file is still the same. Put the
   file back and open the project again: the part is back.
5. In the **Project** window, open `Assets/Prefabs` and double-click the city's `.prefab`. Rename one of its chunks, save,
   go back to the scene, move the city again and save. Open the project again: the city is where you moved it last.

A scene saved by an older version changes once, at its first save: the `templateHash` lines of its prefab instances.
Opening it alone changes nothing.
