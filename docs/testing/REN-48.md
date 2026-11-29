# REN-48 — `.skmat` file inspector: how to test

Start from a project that has the Feature Showcase (`.\gradlew.bat run`, File > New Project). Open the
`FeatureShowcase` scene and fly to the `Materials` pad: the green sphere `[Materials] Asset` is linked to
`Assets/Materials/ShowcaseJade.skmat`.

1. **Select the file.** In the Project window, open `Assets/Materials` and click `ShowcaseJade.skmat`. The Properties
   window shows the file name, the line "Apply saves the file and updates every object that uses it", then
   **Name**, the material rows (Base Color picker, Base Color Factor drag, Metallic / Roughness sliders, Emissive HDR
   colour, Alpha Mode combo, Alpha Cutoff slider only in Mask mode, Double Side box, Shader combo) and five texture
   rows (Base Color, Normal Map, Metallic Roughness, Ambient Occlusion, Emissive) with a picker and drop target.
   Hover each label: every row has a tooltip, in English and in French (Preferences > Language).
2. **Edit and apply.** Set Base Color to red and Metallic to 0.8. Nothing changes in the viewport yet and Revert /
   Apply become active. Press **Apply**: the sphere turns red and metallic. Open the `.skmat` in a text editor:
   `baseColor` and `metallicFactor` hold the new values.
3. **Texture.** Drag a texture from the Asset Browser onto the Base Color texture row (or pick it in the combo), then
   Apply: the sphere shows it, and the file stores the project-relative path (`Assets/Textures/...`).
4. **Undo.** Ctrl+Z: the file and the sphere go back to the previous values in one step (Edit > Command History shows
   "Edit Material" / "Modifier le matériau" on `ShowcaseJade.skmat`). Ctrl+Y redoes it.
5. **Revert.** Change a value, then press **Revert**: the rows show the file's values again and nothing was saved.
6. **Selection.** Click an object in the Hierarchy: the Properties window shows that object again.
7. **Automated.** `.\gradlew.bat :test --tests "*MaterialFileInspectorTest"`
