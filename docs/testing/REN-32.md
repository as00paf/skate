# REN-32 — Skinned clothes, hidden body parts, tattoo compositing: how to test

This is the engine side of character customization (GPL-24 §6.3–6.4). Nothing in the editor uses it yet: equipping
clothes and applying tattoos come with GPL-28 (`AppearanceSystem`, tattoos). Until then, check the automated tests and
the frames they write.

What the renderer now does:
- **Skinned child meshes.** A child object with a skinned mesh (it has joint weights) and no skeleton of its own is
  skinned with its nearest ancestor's skeleton, and drawn with that ancestor's world matrix. This is how a jacket
  follows the skater. Rigid children without joints (a cap on a head socket) keep their own transform. This applies
  to the scene colour, transparent, shadow, picking and selection outline passes.
- **Hidden parts.** `RenderComponent.hiddenParts` lists mesh part names that no pass draws (a hoodie hides the torso).
- **Material overrides.** `RenderComponent.materialOverrides` replaces a part's material by material name (a shirt
  colour, a tinted lens, a tattooed skin). It wins over the component's whole-model material. Picking and the
  selection outline keep the part's own material.
- **Tattoo compositing.** `TextureComposite.set(base, layers)` bakes the layers over the base colour texture at the
  start of the next frame, into one per-character texture (`composite.texture`). Each layer has a UV offset, scale,
  rotation and opacity. The bake runs once per change, with no per-frame cost.

Both new `RenderComponent` lists are runtime state. They are not saved with the scene; the equipment system rebuilds
them when a scene loads.

## Automated

1. `.\gradlew.bat :test --tests "com.pafoid.skate.engine.render.renderer.SkinnedChildMeshTest"`:
   - a jacket under the skater gets the skater's skeleton and world matrix, also under an intermediate group;
   - a cap without joints keeps its own transform;
   - a skinned mesh with no skeleton above it is not skinned;
   - hidden parts are not drawn in colour, picking or shadows, and hiding one re-renders the cached shadow layer;
   - a material override applies only to parts using that material name.
2. `.\gradlew.bat :test --tests "com.pafoid.skate.engine.render.material.TextureCompositorTest"`:
   - layers are placed by offset, scale and rotation;
   - a change bakes once, into the same texture object;
   - `release()` frees the texture;
   - nothing bakes until the shader is available.
3. GPU: `.\gradlew.bat :testGpu --tests "com.pafoid.skate.engine.render.renderer.SkinnedClothesGpuTest"` renders the
   main scene's animated skater and writes `build/ren32/<view>.png`. Open them:
   - `skater.png`: the skater as usual.
   - `hidden.png`: every part of the skater hidden, so the skater is gone.
   - `jacket.png`: the skater hidden and a red copy of its mesh added as a child with no skeleton of its own. The red
     figure has exactly the skater's pose (the test measures 0.99 overlap).
   - `bind.png`: the same red mesh placed beside the skater instead of under it. It stands in its T-pose, which shows
     the jacket's pose comes from the skater's skeleton.
   - `white.png` and `tattoo.png`: the skater with a white skin texture, without and with a green layer over the lower
     half of its texture. Green shows on the skater only in `tattoo.png`.
