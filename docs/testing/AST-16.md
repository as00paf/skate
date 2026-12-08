# AST-16 slice a: Asset Store window (Poly Haven), manual test

Needs an internet connection. Poly Haven is CC0 and needs no login.

1. Run `.\gradlew.bat run` and open (or create) a project.
2. **View > Windows > Asset Store**. The window shows Source **Poly Haven**, Type **Models**, License **Commercial use allowed**, and the line "Powered by Poly Haven (polyhaven.com). Assets are CC0.". A grid of models fills in, most-downloaded first; thumbnails appear after a moment (blank tiles until then).
3. Type `table`, press **Enter**. The results are ranked tables. Hover a tile: its title shows. Scroll down and click **Load more** if present.
4. Click **Wooden Table 01**. The details pane shows the preview, "By Ethan Place", a green star with **CC0 1.0 Universal** and its explanation, the description, a **Variant** list (1k, 2k, 4k with sizes), **Import**, **Open on website** (opens polyhaven.com/a/WoodenTable_01) and **License text**.
5. Pick **1k**, click **Import**. A progress bar shows "Downloading Wooden Table 01", then "Imported Wooden Table 01 into Assets/Store".
6. In Explorer: `<project>\Assets\Store\polyhaven\woodentable_01\` holds `WoodenTable_01_1k.gltf`, `WoodenTable_01.bin`, `textures\*.jpg`, each with a `.meta` whose `settings` has `store.provider = polyhaven`, `store.sourceId`, `store.license = CC0-1.0`. `<project>\.skate\attribution.json` has one entry (title, URL, author, `CC0-1.0`, the GUIDs). Staging files are under `<project>\.skate\cache\store\`.
7. In the Project window the `.gltf` shows as a 3D model. Drag it into the viewport the way you add any project model: the textured table loads.
8. **Attribution** tab: one row, Wooden Table 01 / polyhaven / CC0-1.0 / Ethan Place.
9. **Edit > Undo** (Command History shows "Import from Asset Store  Wooden Table 01"): the `woodentable_01` folder and its `.meta` files are gone, and `attribution.json` has no entry. **Redo** brings them back.
10. Type **Textures**, search `rock wall`, open **Rock Wall 08**, import **1k**. `Assets\Store\polyhaven\rock_wall_08\` holds `rock_wall_08_diff_1k.jpg`, `rock_wall_08_nor_gl_1k.jpg`, `rock_wall_08_arm_1k.jpg` and `rock_wall_08.skmat`. Assign the `.skmat` to a cube: it shows the stone wall.
11. Import Wooden Table 01 again at **2k**: the same folder is updated in place, and the `.meta` GUIDs of `WoodenTable_01.bin` are unchanged. Undo restores the 1k version.
12. Start an import and click **Cancel download**: nothing is added under `Assets\Store`.
13. Switch the editor to French: every label in the window is translated.

## Slice b: ambientCG

14. In the Asset Store, set Source to **ambientCG**. Type switches to **Textures**, the credit line reads "Materials from ambientCG.com (CC0)…", and popular materials fill the grid with thumbnails.
15. Search `brick`, open **Bricks 059**. The license is CC0, the author is ambientCG, **Open on website** opens ambientcg.com/view?id=Bricks059, and the Variant list starts `1K (… MB)` with JPG before PNG at each size.
16. Import **1K-JPG**. `Assets\Store\ambientcg\bricks059\` holds `Bricks059_1K-JPG_Color.jpg`, `Bricks059_1K-JPG_NormalGL.jpg`, `Bricks059_1K-JPG_ORM.png` and `bricks059.skmat`, each with a `.meta`. No `.usdc`, `.blend` or displacement map is imported.
17. Open `Bricks059_1K-JPG_ORM.png`: it is reddish/greenish (R = AO, G = roughness, B = 0 for a non-metal). Assign `bricks059.skmat` to a cube: red bricks with visible normal detail, not shiny. Import a metal (search `metal`, e.g. **Metal 032**): its ORM has a strong blue channel and the cube looks metallic.
18. The Attribution tab lists Bricks 059 / ambientcg / CC0-1.0 / ambientCG. Undo removes the folder and the entry.
19. Disconnect the network and search ambientCG: a red "Search failed" line appears in the grid, and switching back to Poly Haven still works once the network is back.

## Review fixes (slice a)

20. During a 4k import the editor stays responsive (the copy runs in the background). Command History shows "Import from Asset Store" (translated in French).
21. `<project>\.skate\.gitignore` contains `cache/`. In git, `attribution.json` shows as new and nothing under `.skate\cache` does.
22. After **Undo** and **Redo** of an import, the Project window and the Attribution tab update without a manual refresh. (The Asset Browser refresh is AST-22, skate-assets.)
23. Import the same model five or more times: `.skate\cache\store\polyhaven\woodentable_01\` keeps at most 5 `backup-*` folders. Close the project: all `backup-*` folders are gone, and the variant folders stay.
24. Start an import, and switch project before it finishes: nothing is written to either project, and an error says the project changed.
25. Scroll through several pages of results, then close the window: the console shows no texture errors (thumbnails are freed; at most 96 are kept on the GPU).

## Slice d: Kenney and Quaternius packs

26. Source **Kenney**: the grid lists the curated kits (blank tiles, with titles on hover) and the credit "Packs by Kenney (kenney.nl), CC0…". Search `skate` finds **Mini Skate**.
27. Open Mini Skate: CC0 badge, author Kenney, the hint explaining the manual download, no Variant list, and **Import downloaded pack...**. **Open on website** opens kenney.nl/assets/mini-skate. Download the zip there.
28. Click **Import downloaded pack...**, pick the zip. `Assets\Store\kenney\mini-skate\` receives the pack's GLB/glTF models (or OBJ+MTL if it has no glTF) with their textures folder, no FBX. Drop one model in the scene: it is textured. The Attribution tab lists Mini Skate / kenney / CC0-1.0 / Kenney. Undo removes it.
29. With Mini Skate selected, pick a different Kenney zip (e.g. the Car Kit): an error says the zip looks like `car-kit`. With nothing selected, the toolbar's **Import downloaded pack...** recognises the Car Kit zip from its name.
30. Source **Quaternius**: open **Downtown City MegaKit**, download it from its page, import it: glTF models land in `Assets\Store\quaternius\downtowncitymegakit\`. A pack with only FBX/Blend files is refused with "no glTF, GLB or OBJ models".

## Slice e: NVIDIA SimReady (USD converted with Blender)

Needs Blender 4.2 or newer installed. The first search lists the dataset once (a few seconds); the download is about 0.9 MB.

31. **Settings > Editor Settings > Blender**: leave **Blender executable** empty or point it at `blender.exe`. The line under it says "Blender 4.x found: …".
32. In the Asset Store, Source **NVIDIA SimReady**. The credit line reads "SimReady assets by NVIDIA, from Hugging Face (CC-BY-4.0: credit NVIDIA). USD is converted to glTF with Blender 4.2+ on import." Search `soap`: **cleaning barSoap d01** and **cleaning barSoap a01** are listed.
33. Open **cleaning barSoap d01**: author NVIDIA, the **CC BY 4.0** badge, the description `nvidia/simready-assets · simready_usd/sm_cleaning_barsoap_d01_01.usd`, one **USD** variant (under 1 MB), a thumbnail of the soap, and **Import** enabled.
34. Click **Import**. The status shows "Downloading…", then "Converting cleaning barSoap d01 to glTF with Blender...", then "Imported cleaning barSoap d01 into the project's Assets folders". Warnings about materials imported with default PBR values may appear: SimReady materials that have only MDL (OmniPBR) shading are expected to fall back.
35. In the Asset Browser, **Models** has `cleaning_barsoap_d01/` with `cleaning_barsoap_d01.gltf`, its `.bin` and the textures. There is no `.usd` file and no `Assets/Store` folder.
36. Drag the `.gltf` into the scene next to a default 1 m cube:
    - the soap is a few centimetres long, the size of a real bar of soap, not 100 times too big: SimReady files are in centimetres;
    - it lies flat on its wide side, not tipped on its edge: SimReady files are Z-up;
    - it shows its teal colour, not plain grey.
37. **Attribution** tab: cleaning barSoap d01 / simready / CC-BY-4.0 / NVIDIA. In `<project>\.skate\attribution.json` its entry has `"modifications": ["converted USD -> glTF via Blender"]` and `"folders": ["Assets/Models/cleaning_barsoap_d01"]`.
38. **Edit > Undo**: the `cleaning_barsoap_d01` folder is gone. **Redo** brings it back.
39. On a machine without Blender 4.2+ (the editor also finds Blender through PATH, the `.blend` file association and Program Files, so a wrong path in the setting is not enough), open the soap: the details say "Cannot import: Blender 4.2+ is needed to convert USD; set its path in Editor Settings", and **Import** is disabled.

Automated (SimReady: `SimReadyProviderTest` on the recorded Hub responses in `src/test/resources/assetstore/simready/`, `UsdConverterTest` with a fake Blender process, and the SimReady case of `StoreTypedFoldersTest`; recorded Poly Haven and ambientCG fixtures in `src/test/resources/assetstore/`, generated zips, no sockets):
`.\gradlew.bat :test --tests "com.pafoid.skate.editor.assetstore.*"`.
