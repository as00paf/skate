# REN-39: infinite ocean and underwater view, how to test

What changed:
- **Ocean:** a scene can have one **Ocean** component, a sea that follows the camera to the horizon. Over a terrain,
  it floods only the low ground connected to the open sea. A valley below sea level in the middle of an island stays
  dry. Close to the shore the waves flatten and break into foam.
- **Underwater:** when the camera goes below a water surface (a pool or the ocean), the whole view takes the water's
  colour and fades with distance. Looking up, you see the world above through a bright circle in the surface (Snell's
  window), and a darker mirror around it. There are no caustics, light rays or underwater sounds yet.

**Before you start:** the Ocean component isn't in Add Component yet; its registration is requested from skate-ecs.
Until it lands, only part A applies. Setting the camera's far plane to 4 km when you add an ocean is requested from
skate-editor, so in part B set it yourself.

## A. Under a pool (works now)

1. Open a scene and add a **Water** component to an empty object at (0, 1, 0): Size 10 × 10, Depth 3, Preset `Calm
   Pool`.
2. Fly the editor camera down into the pool, about 1 m under the surface, and look sideways.
   - Expected: the view turns pool blue. Things further away fade into that blue. The pool's sides and objects in it
     are still visible close by.
3. Look straight up.
   - Expected: a bright patch overhead shows the sky and anything above the pool. Around it, the surface is a darker
     blue mirror.
4. Fly back up out of the water.
   - Expected: the normal view returns as soon as the camera is above the surface.

## B. The ocean around an island (needs the ECS registration)

1. Open a scene with a procedural terrain using the `Island` preset (size 1024 m or more). On the scene's camera object,
   set the Camera component's Far Plane to 4000; the editor camera uses it too.
2. Create an empty object and add an **Ocean** component. Keep Sea Level 0 and Shore Mask `Auto`.
   - Expected: a sea surrounds the island and fills the low ground connected to it. The coastline follows the terrain,
     with a band of foam along it.
   - Expected: beyond the terrain's edge, the sea goes on to the horizon.
3. Add a terrain stamp in the middle of the island: mode `Lower to`, Y −10, 30 × 30 m.
   - Expected: the hole stays dry. It is below sea level but not connected to the sea.
4. Fly the camera high up (500 m), then back down.
   - Expected: the sea stays seamless, with no gaps or cracks between rings, and the waves still move near the camera.
5. Add a pool (Water component) on the sea at (200, 0, 200), 20 × 20 m, with Cuts Ocean on.
   - Expected: the ocean doesn't show through the pool. Turn Cuts Ocean off and the two surfaces overlap.
6. Set Shore Mask to `None`.
   - Expected: the sea is everywhere, under the island too. The land still hides it, and the dry hole of step 3 now
     floods.
7. Take the camera under the sea, away from the island, and repeat steps A2 and A3.
   - Expected: ocean blue instead of pool blue. The window overhead shows the sky.

Automated:
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.environment.OceanMaskTest" --tests "com.pafoid.skate.engine.render.water.*"`:
  - the flood fill: the sea from the border, dry inland basins, channels that connect, no diagonal leaks;
  - the clipmap: ring sizes, snapping, overlap without cracks, a full geomorph where rings meet, rings skipped high
    up;
  - the draws: quadrant culling, at most 33 draws, one mask upload per change, cut-outs;
  - the underwater detection: inside a pool, under the ocean, a dry basin, a pool cutting the ocean;
  - the fog colour, and fog counted only below the surface.
- `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.water.OceanGpuTest"`: an island in MainScene with
  the ocean:
  - open sea and the shallow shelf are drawn, and the inland basin stays dry;
  - under water, the view is water-coloured;
  - looking up, Snell's window is brighter than the surface around it.

  The images are in `build/ren39/` (`island-dry`, `island-sea`, `under-ahead`, `under-up`).
