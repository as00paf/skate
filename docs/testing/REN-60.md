# REN-60 — Surface types and the surface debug view: how to test

Surface types (REN-44 §3) say what the ground is made of: sand, snow, concrete, coping and so on. Grip, sounds, trails
and particles use them in later tasks (PHY-45, GPL-48, AUD-18, REN-63). This task adds the built-in surfaces, a surface
per terrain layer and per material, the queries those systems will call, and a debug view that shows the surfaces.

Start from a project that has the Feature Showcase (`.\gradlew.bat run`, File > New Project). Open the
`FeatureShowcase` scene.

1. **Terrain.** Fly to the `Terrain` pad and select **`[Terrain] Hills`** in the Hierarchy. In the Properties window,
   under **Tools**, next to *Show Biomes*, there is a new checkbox **Show Surfaces** (hover it: tooltip).
   - Tick **Show Surfaces**. The mound is shaded by surface in flat colours: the gentle slopes **green** (grass, layer
     2) and the steep sides **purple** (rock, layer 3). The small rocks scattered on it turn **purple** too: their
     `rock.skmat` material says `rock`. The colours are picked to tell surfaces apart, not to look like them.
   - Open **Material Layers** > `2. (no material)`. There is a new **Surface** combo after Triplanar. It reads
     **By role (Grass)**: a layer without a surface takes its place in the default set (1 sand, 2 grass, 3 rock,
     4 snow). Pick **Ice**: the gentle slopes turn **light cyan**. **Ctrl+Z** puts it
     back to *By role (Grass)* in one step.
   - The combo lists 19 surfaces: Concrete, Asphalt, Wood, Metal, Grass, Dirt, Gravel, Sand, Snow, Ice, Mud, Rock,
     Water, then the skate ones Park Concrete, Coping, Plywood, Brick, Tile, Carpet.
2. **Meshes.** With Show Surfaces still on, fly to the `Materials` pad. The cubes and spheres turn **concrete grey**:
   their materials name no surface, so they are concrete (the default for meshes). The emissive cube keeps its orange
   glow (emission is added after the tint). Back on the Terrain pad, the purple rocks beside grey meshes show that
   meshes take their own material's surface. (A surface picker for materials comes with EDT-136.)
3. **Off again.** Untick Show Surfaces: everything returns to its normal colours, terrain and meshes.
4. **Save.** Set a layer's surface to Snow, save the scene and reopen it: the layer still says Snow. A layer left on
   *By role* stays *By role*, and older scenes open with every layer *By role*.
5. **French.** Preferences > Language > Français: *Afficher les surfaces*, the Surface combo (*Selon le rôle (Herbe)*,
   *Sable*, *Neige*, *Béton de skatepark*, *Moquette*...) and their tooltips are in French.
6. **Automated.** `.\gradlew.bat :test --tests "com.pafoid.skate.engine.terrain.surface.*"` (registry, the surface at
   a point: dominant layer, water wins, the far fallback, blending at borders, mesh hits, hysteresis) and, on a machine
   with a GPU, `.\gradlew.bat :testGpu --tests "*SurfaceDebugViewGpuTest"` (renders the Showcase Terrain and Materials
   areas with the view off and on, with the Hills set to Water and the textured cube to Carpet, and checks the
   colours).
