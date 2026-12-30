# CLI-94: deleting a scene deletes its .meta file

In a folder with a Skate project (`skate create Demo` makes one):

1. `skate op scene.create . --name Scratch`
   Expected: `Scratch.scene` and `Scratch.scene.meta` are in the project's scenes folder.
2. `skate op scene.delete . --scene Scratch`
   Expected: both files are gone.

Deleting a scene is not a step of the undo history (Ctrl+Z, MCP `undo`), in the editor either. The command's own undo, which
brings back the scene file, the `.meta` file with its guid and the entry in the scene list, is covered by `SceneFilesTest`.
