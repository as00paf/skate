# PHY-90: a Cloth component draws its own sheet

Create a **new** project from the **Feature Showcase** template (an older one has no banner) and open the
`FeatureShowcase` scene.

## The banner

1. In the Hierarchy search, type `Banner` and select **[Nature] Banner (cloth: Cycle wind)**. Hover the viewport and press
   **F**. Check: a blue banner hangs from a wooden frame, flat, with an orange outline and the cloth's lines over it.
2. Press **Play**. In *Demo areas*, click **+ World**, then **Nature (pool, flag, cape: Cycle wind)**. Check: the banner,
   to the right of the caped figure, sways, and its shadow on the ground moves with it.
3. Click **Cycle wind**: in a storm it flies up. Both sides are blue and lit. Press **Stop**: it is flat again.

## A new sheet

1. Create an empty object, move it 2 m above the ground and add **Cloth** (**Add Component > Physics**). Check: a white
   sheet hangs from it. The inspector no longer says that it has no mesh.
2. Press **Play** with the game camera facing it. Check: it moves in the wind and casts a shadow. Press **Stop**.
3. Add a **Mesh Renderer** to the object, leave its model empty, click **Override Material** and pick a colour or a
   **Base Color Texture**. Check: the sheet shows it, the image upright from the front.
4. Turn off **Cast Shadow** on the Mesh Renderer: the shadow goes. Click the sheet in the viewport: it is selected.
5. Open **Read the guide** in the inspector, in English and French. Check: it explains sheets and no longer says that they
   are not drawn.

## Worn garments

The caped figure, the flag on its pole and the skater's jacket look as before.

## Run by the agent

- `ClothSheetMeshTest`, `ClothSheetSystemTest`, `ClothInspectorTest`, `FeatureShowcaseSmokeTest`, `ShowcaseCoverageTest`.
- `templates.showcase.ClothSheetParityGpuTest` with `--rhi vulkan`: the same sheet, image, shadow and movement on OpenGL, OpenGL ES and
  Vulkan. Images in `build/phy90-vulkan` and `build/phy90-gles`.
- `docs/testing/PHY-90.jsonl` in the run lane: a new sheet, steps 1 and 2, with the banner in view.

## Not run in a window by the agent

The storm on the banner, a new sheet's steps 3 to 5 (the material and the shadow switch are covered by the GPU test), and
the French interface.
