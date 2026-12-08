# AST-28: Manual test steps (Asset Store imports go to their type folders)

Asset Store imports now land in the project's type folders instead of `Assets/Store/<provider>/<item>/`:

| What you import | Where it goes |
|---|---|
| A model (Poly Haven glTF) | `Assets/Models/<item>/` with its `.bin` and `textures/` |
| A Kenney or Quaternius pack (downloaded zip) | `Assets/Models/<pack>/`, the pack's own folder layout kept |
| A texture set (ambientCG, Poly Haven textures) | maps in `Assets/Textures/<item>/`, material in `Assets/Materials/<item>.skmat` |
| A single texture or HDRI | `Assets/Textures/<item>.<ext>` |

`<item>` is the store ID in lowercase (`woodentable_01`, `bricks059`). If those names are already used by other files, the import adds `_2`, `_3`, … A pack stays in one folder: its models share texture files (`colormap.png`), so it is not split per model.

Projects whose `.skate/attribution.json` was written before this change (imports under `Assets/Store`) are not converted. Importing there reports that the ledger is unsupported; delete `.skate/attribution.json` to import again.

Start the editor the way you usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows). Create a **new project**. You need internet access for steps 1–3.

## 1. Poly Haven model

1. **Window › Asset Store**, source **Poly Haven**, type **Models**, search `table`, pick **Wooden Table 01**, variant 1k glTF, click **Import**.
   - The status line says "Imported Wooden Table 01 into the project's Assets folders".
   - In the Asset Browser, **Models** shows `woodentable_01/` with the `.gltf`, `.bin` and `textures/`. There is no `Assets/Store` folder.
2. Drag the `.gltf` into the scene: the table shows its wood texture, not grey.
3. Press **Ctrl+Z**: the `woodentable_01` folder disappears. **Ctrl+Y** brings it back.

## 2. Texture set (ambientCG and Poly Haven)

1. In the Asset Store, source **ambientCG**, search `bricks`, pick **Bricks 059**, 1K-JPG, **Import**.
   - **Textures** has `bricks059/` with `_Color`, `_NormalGL` and `_ORM` maps. **Materials** has `bricks059.skmat`.
2. Select `bricks059.skmat`: the material inspector shows all three maps filled in. Assign it to a cube: the cube shows bricks.
3. Import **Bricks 059** again with the 2K-JPG variant. The same `bricks059/` folder and `bricks059.skmat` are updated (no `bricks059_2`), and the cube still shows bricks. Ctrl+Z goes back to the 1K maps.
4. Do the same with Poly Haven **Textures** › **rock_wall_08**: `Textures/rock_wall_08/` and `Materials/rock_wall_08.skmat`.

## 3. Kenney or Quaternius pack

1. Download a Kenney pack zip (for example **Mini Skate** from kenney.nl). In the Asset Store, source **Kenney**, pick the pack, **Import downloaded pack…**, choose the zip.
   - **Models** has `mini-skate/` with the pack's models and its `Textures/` folder.
2. Drag a model into the scene: it shows its colours (the shared `colormap.png`).
3. A Quaternius zip works the same way: it lands in `Models/<pack>/`.

## 4. Attribution

1. **File › Export** the project with an imported item used in the scene. The credits file lists the item, its author and its license as before.
2. Delete an imported texture in the Asset Browser, then undo: the credits entry goes away and comes back.

## 5. Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.editor.assetstore.*" --tests "com.pafoid.skate.editor.commands.assetstore.*"
```

- `StoreTypedFoldersTest` imports small real fixtures and checks each provider's target folders and the ledger `folders`:
  - **Poly Haven glTF model:** loaded with the engine's model loader; its base colour texture is the imported file.
  - **Poly Haven texture set:** the material's maps all resolve; re-import keeps GUIDs, removes a dropped map, and undo restores it; undo of the first import empties the item folder but keeps the type folders.
  - **HDRI (single file):** imported, re-imported in place and undone.
  - **Name clash:** another item's `.skmat` gets the new item a `_2` suffix.
  - **Kenney glTF pack:** loads textured.
  - **Quaternius OBJ pack:** loads textured through its `.mtl`.
- `AmbientCgProviderTest.AmbientCg_EndToEnd_DownloadStageAndImportMaterial`: an ambientCG download goes to `Textures/` and `Materials/`, and the material finds its maps.
- `StoreImporterTest`: model folder, ledger folders, re-import in place, undo. A ledger path outside the type folders, or a type folder itself, is not trusted.
- `AttributionLedgerTest`: ledger schema 2; a schema 1 ledger is reported as unsupported.
