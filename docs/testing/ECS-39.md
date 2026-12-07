# ECS-39 — Asset reference fields can offer only one kind of file name: how to test

`@AssetRef` gained an optional file-name filter (`endsWith`). A field marked
`@AssetRef(AssetFolder.DATA, endsWith = ".character.json")` offers only character configs in its inspector picker, and
dropping another data file on it does nothing.

No field uses the filter yet on master. It becomes visible once Skate Trick Input's **Controls Path** field (GPL-35,
round 51) is marked with it; then:

1. Open MainScene, select the skater, and find **Skate Trick Input** in the Inspector.
2. Open the picker next to **Controls Path**. **Expected:** only `*.character.json` files are listed (the project's
   and the engine's skater config), no other JSON files from the Data folder.
3. Drag a non-character JSON from the Asset Browser's Data tab onto the field. **Expected:** the value does not change.
4. Other asset fields (a particle texture, a material) list every file of their type as before.

Automated: `.\gradlew.bat :test --tests "com.pafoid.skate.editor.imgui.AssetRefsTest"`.
