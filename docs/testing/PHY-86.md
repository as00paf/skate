# PHY-86: mesh collider and broken prefab references survive a rename

Automated: `PhysicsAssetRenameTest` (engine-runtime) saves a scene, renames both files the way the Project window
does, reopens it, builds the collider and instantiates the broken prefab.

Manual steps (editor):

1. Open a project with a model in `Assets/Models` (for example `rock.obj`) and a prefab in `Assets/Prefabs`.
2. Create an entity, add **Mesh Collider 3D**, and in its **Mesh Ref** field pick the model.
3. Add **Destructible**, set **Mode** to `SWAP`, and in **Broken Prefab** pick the prefab.
4. Save the scene. Open the `.scene` file in a text editor: `meshRef` and `brokenPrefab` hold GUIDs (the ones in the files' `.meta` sidecars),
   not file names.
5. In the Project window, rename the model and the prefab (or move them to another folder).
6. Save, close and reopen the project, then open the scene.
7. Check: **Broken Prefab** shows the prefab's new path; **Mesh Ref** shows the model's GUID (slice 9 will show its
   path); the Console has no "collision mesh unavailable" or "Broken prefab ... could not be loaded" message.
8. Press Play and break the destructible (hit it hard, or lower its **Integrity**): it is replaced by the renamed
   broken prefab, and objects still collide with the mesh collider.
