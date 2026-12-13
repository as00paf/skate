# REN-84: Big Island and Feature Showcase sea rendering, how to test

Four rendering fixes, found by rendering both scenes from several viewpoints:

| Defect | Cause | Fix |
|---|---|---|
| Thin bright lines across the sea (Big Island, any open sea), at fixed distances around the camera | The ocean's clipmap rings did not meet: the outer ring's inner edge was already partly geomorphed while the inner ring's outer edge was fully geomorphed, so their vertices and wave fades differed and the sky showed through | The morph window now starts at 55 % of a ring (was 40 %) and completes at 80 %: the overlap is fully morphed on the inner ring and not morphed on the outer one |
| Concentric moire on distant water, grainy noise on far foam | The procedural ripples and foam pattern (the ocean material has no normal or foam texture) were sampled per pixel at any distance | Each ripple and the foam pattern fade out once a pixel covers more than a quarter of their wavelength |
| A sheet of white foam over the whole shallow shelf around the Showcase island, ending in a straight line | Breaking foam covered everything shallower than 35 % of the shoaling depth (2.8 m), whatever the waves; the shelf is 0.6 m deep up to the terrain's square edge | Surf starts at the breaking depth of the sea's actual waves (1.28 × their height: none on a calm sea). The shore mask ends with the terrain, not at a coast, so waves, surf and the shallow colour return to open sea over its outer 6 % |
| Dark teardrop blotches in rows on the Showcase island's slopes | The terrain cast its shadow one LOD coarser than it drew, so the coarse caster stood above the drawn surface and shadowed it | The terrain casts its shadow at the LOD it draws |

Not fixed here (template content, reported to TLG): Big Island's start view and plateau sit among high spiky peaks,
and most of the island shades as grey rock (TLG-67 is reshaping the terrain); the Showcase island's 0.6 m shelf runs
flat to the terrain's square edge, so the sea still changes colour along that square.

**Before you start:** create one project with the Feature Showcase (the default new project) and one from the
**Big Island** sample.

## Feature Showcase: the island's sea

1. Open the Feature Showcase scene. In the Scene view, fly the camera behind the grey floor (towards -Z) until you see
   the island and the sea around it, about 40 m up.
   - Expected: the shallow water around the island is light turquoise with a thin band of foam along the beaches. There
     is no white noisy sheet over the whole shelf, and no white line along the square around the island.
2. Look at the island's slopes facing the camera.
   - Expected: smooth shading. No rows of dark teardrop blotches on the slopes.
3. Press Play and press the **Cycle wind** button until the wind is calm.
   - Expected: the surf along the beaches fades away. Cycle to the storm: the surf band widens.

## Big Island: the open sea

4. Open the Big Island scene. In the Scene view, fly out over the sea beyond the coast (south, +Z, about 2.3 km from
   the centre) and look back at the island from about 10 m above the water.
   - Expected: no thin bright or grey lines across the water, even while you move or turn the camera.
5. Rise to about 600 m and look across the island to the sea on the far side.
   - Expected: the distant sea is smooth blue with reflections. No concentric ring pattern (moire) on it.

Automated:
- `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.water.IslandScenesGpuTest"` renders both scenes
  from 11 views (`build/ren84/*.png`) once the resident terrain chunks and the shore mask are stable, and checks that:
  the Showcase sea has under 12 % foam (25 % before) and under 4 % seen from above (7 % before); the island's slopes
  carry no self-shadow (0.6 % before); and Big Island's distant sea is smooth, with and without the terrain drawn
  (roughness 23 to 25 before, under 9 after).
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.water.*"`: rings overlap where the inner ring is
  fully morphed and the outer one not at all; `water.glsl` uses the same morph window as `OceanMeshBuilder`; the surf
  depth follows the waves' height and the ocean uploads it.
