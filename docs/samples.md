# Sample projects

## Default project (`New Project` in the editor)

`ProjectManager.createProject` copies the engine-bundled assets into `Assets/EngineDefaults` and calls `PrefabsGenerator.createDefaultScenes`, which writes two scenes: `MainScene` (the project's default scene, below) and `FeatureShowcase` (next section). Both scenes open with the project; `MainScene` is active. Keep them current with engine features; old projects are not migrated (GameEngine.md rule 8).

| Part | Contents |
|------|----------|
| Scene components | `ScenePhysicsComponent` (gravity, debug draw off: toggle it to see colliders), `GridLines`, `EnvironmentComponent` with the bundled HDRI sky, `AmbientLightComponent`, `DayNightCycleComponent`, `DirectionalLightComponent` (sun). |
| `Camera` | Default `CameraComponent` with a `FollowCameraComponent` (GPL-05) on `Skater`: it follows and orbits the skater, blends the walk/ride framing, pulls in when its spring arm hits an obstacle and shakes on hard impacts. Tune it in Properties (docs/camera.md). Its `CameraCycleComponent` (GPL-22) cycles `Camera` → `FirstPersonCamera` → `FixedCamera` with the `camera.cycle` action (C, gamepad Back); there is no HUD button (GPL-30). |
| `FirstPersonCamera`, `FixedCamera` | `FirstPersonCamera`: 70° camera at the skater's eyes (`FirstPersonCameraComponent`). `FixedCamera`: a static camera at (5, 3.5, 7) looking at the spawn. |
| `Skateboard`, `Skater` | Bundled board and character prefabs (`Skateboard`, `Skater` with the default animation set). |
| `Floor` | 20 x 20 m static asphalt slab, top surface at y = 0, box collider. |
| `Concrete_Ledge` | Static concrete ledge at (3, 0.25, -3) with a box collider, to grind. |
| `QuarterPipe`, `Funbox` | GPL-04 prefabs: a wooden quarter pipe 6 m behind the spawn (riding face toward the skater) and a concrete funbox at (-4, 0, 4). They also give the follow camera's spring arm something to collide with. |

**Scenarios (SMP-12).** A project from the **Skate** template (`skate-game`) ships `Scenarios/` with one headless scenario per MainScene skate feature, each with an input timeline and tracked positions of `Skater`, `Skateboard` and `Camera`: `walk` (`moveY`), `jump` (`jump`, in the air), `mount` (`toggle_mount`, on the board), `push` (`skate.push`, rides forward, the follow camera follows), `steer` (`skate.steer`), `brake` (`skate.brake`, stops short of the coasting distance), `ollie` (`skate.ollie`, skater and board in the air) and `swim` (SMP-16: walks west and south, recalls the board and rides off the floor's south edge into the basin, treads, recalls the board again, swims back at half stick and jumps once within reach of the coping; ends standing on the floor north of `BASIN_NORTH_Z`, board in hand). Run them with `skate test <project>`; the template copies them from `src/main/resources/templates/skate/scenarios/`.

No 2D sprites or test cubes. Feature demos live in `FeatureShowcase`, not in `MainScene`.

## Feature showcase (`FeatureShowcase`)

A manual regression suite: one labelled area per engine feature in a single scene, built only from public engine components. Create it from the **Feature Showcase** template in the New Project wizard (`FeatureShowcaseTemplate`; since EDT-59 it is no longer added to every new project), or with the CLI as a stand-alone sample:

```
skate sample --dir <folder>        # creates <folder>/FeatureShowcase (same as `skate sample feature-showcase`)
skate validate <folder>/FeatureShowcase
skate run <folder>/FeatureShowcase --frames 120
```

One builder serves both: `FeatureShowcase` in the editor's `src/main/kotlin/com/pafoid/skate/templates/showcase/` (its scripts in `src/main/resources/templates/showcase/`; TLG-85 S4 moved both out of the engine), called by `FeatureShowcaseTemplate` through the shared `ProjectCreator` (the editor with assets loaded, the CLI headless with a path-only `PrefabsGenerator`). The clip catalogs it plays (`MixamoParkourClips`, `MixamoSwimClips`, `ParkourClips`) are engine defaults in `engine/assets/defaults/clips` (the skater uses them too). The template also writes the showcase's scripts, its project input actions (`Assets/Data/input.actions.json`) and its game code (`Code/`, below). **When a feature lands, add an area there, a row below and a line in the [feature checklist](#feature-checklist-rule-9)** (GameEngine.md rules 8 and 9).

`FeatureShowcaseSmokeTest` (QA-13, `src/test/kotlin/com/pafoid/skate/templates/showcase/`) creates a new project, loads this scene from disk and plays 5 s with the real systems, then checks each area's visible effect (particles alive, bodies settled, joints moving, car on its wheels, animation time advancing, audio sources started, every legend button flying the camera). **A new area also adds a `Showcase_<Area>_<Effect>` test there**, so a demo that ships inert fails `gradlew test`.

**Scenarios (SMP-12, docs/scenarios.md).** The project ships `Scenarios/`: `areas/<key>.scenario.json`, one per area of `FeatureShowcase.AREAS` (including `coop`, two players driven by one timeline (SMP-19), `ratios`, which taps `camera.cycle` three times to reach the FIT camera (SMP-25), and `online` (SMP-20), which taps `showcase.online.start` and holds `showcase.online.run`: lane 1 finishes while the pacer is still running; plus `vehicle-drive`, which drives the car with `showcase.drive` until the assist stops it before the barrier; `vehicle-brake` (SMP-16), 1 s of `showcase.drive` then 1 s of `showcase.brake`, ending short of where coasting would; `vehicle-steer` (SMP-16), reverse 1.5 s then 1 s of `showcase.drive` with `showcase.steer` right, ending off the straight line towards -X; and `walker`), each playing the scene headless with its input and checking the area's tracked positions and that no ERROR is logged; and `shots/overview` and `shots/surfaces`, two baseline images (start camera, `[Surfaces] Camera`; UI off) from frame 40. Run them with `skate test <project>` (about a minute). `netcode` taps `camera.cycle` so the camera is near the demo, which only runs within its radius of the camera. `terrain` streams, so it checks positions only. The template copies them from `src/main/resources/templates/showcase/scenarios/` (listed in its `files.txt`, `TemplateScenarios`), and gives every showcase project the same `randomSeed` (`FeatureShowcaseTemplate.RANDOM_SEED`) so the island and scatter, and so the shots, match in any new showcase. Shots sort after the areas and stop before frame 50: a headless run that breaks a destructible after a capture in the same `skate test` aborts the JVM (reported to skate-cli). **A new area also adds `areas/<key>.scenario.json`** (`TemplateScenariosTest` fails without it); a docs/testing step names the scenario that covers it.

Layout: a 60 x 70 m grey floor (five rows of areas; the far row, behind the back row, holds `Nature`, `City`, `Terrain`, `Items` and `PostFX`; the near row, in front of the front row, holds `Surfaces`). The default camera starts at an overview of every pad, from (0, 40, 72) looking down at the floor centre. Each area is a group `[Area] Area` (an empty at the origin, so a child's position is its world position; SMP-31) holding its coloured ground pad `[Area] Pad` and the area's objects, each named `[Area] ...`: **Collapse All** folds the Hierarchy to one row per area. Scenario positions, `--track` and `entity.*` paths name a grouped object as `[Area] Area/[Area] <name>`, for example `[Physics] Area/[Physics] Box_0`. The UI overlay legend (top-left) has one button per area plus **Overview**. In **Play** (editor or game), clicking one smoothly flies the camera to frame that area's pad from the +Z side, 35 degrees down; **Overview** returns to the start view. The `City` button is the exception: the city stands behind the island, far from its pad, so it flies to a view of the whole city tile (340 m back, 35 degrees down) instead. Press **Play** for anything that moves.

**Free-fly in Play** (`FreeFlyCameraComponent` on `Camera`), like the editor camera: W/S move along the view, A/D strafe, E/Q go up and down, Shift is 4x faster, and right-mouse drag over the game view looks around. Any fly or look input cancels a focus glide, so you can click an area and keep flying from there.

Both components are driven by the engine's `CameraControlSystem`, in editor Play and in the standalone game. `CameraFocusComponent` holds the named viewpoints. The system binds each one to its runtime UI button by name, looking the button up in the scene, and moves the camera. Motion uses `CameraMotion`, the EDT-34 math the editor camera also uses: units per second, exponential smoothing (sharpness 4/s) and frame delta clamped to 0.1 s. Views are built with `CameraFocusTarget.lookingAt`, which uses `Transform.lookAt`. The camera's rotation is the view rotation, so **positive X pitch looks down**. Never hand-write camera angles in samples.

| Area (position) | What to look for |
|------|------------------|
| `Lights` (back row, far left) | Red and blue point lights tint the sphere and pad from opposite sides; a green spot light makes a circular pool with a soft edge. No flicker or clipping as the camera moves. |
| `Shadows` (back row, centre left) | Sun (the `Sun` entity, linked to the day/night cycle) cascaded shadows from `Caster` and `TallPillar`, stable while the camera moves (no shimmer, acne or peter-panning). `NoCaster` (cast shadow off) casts none. The spot light above `SpotTarget` and the warm point light near `Caster` each cast their own shadow (REN-07). `Group` has no mesh; its child cube `GroupChild` and grandchild sphere `GroupGrandchild` cast shadows, and moving `Group` moves both shadows (REN-20). |
| `Materials` (back row, centre right) | A chrome sphere `Mirror` (back left) that mirrors the sky and clouds (image-based lighting, REN-27); five gold spheres from rough/dielectric to smooth/metallic, whose sky reflections sharpen as they get smoother; an emissive orange cube that glows (bloom); an asphalt-textured cube; a translucent blue cube (alpha blend); a jade sphere `Asset` whose material comes from `Assets/Materials/ShowcaseJade.skmat` (EDT-17: edit that file, reopen the scene, and the sphere follows). |
| `Particles` (back row, far right) | Play: `Fire` (additive, orange to red), `Smoke` (alpha, grows and fades), `Sparks` (a 60-particle burst every 1.5 s, falling under gravity), `Fountain` (blue jet that arcs back down). |
| `Physics` (middle row, far left) | Play: five stacked boxes settle without jitter or tunnelling, the ball drops and rolls, the `Crate` and `Barrel` prefabs stay upright and can be knocked over. Turn on debug draw in the scene's `ScenePhysicsComponent` to see colliders. The ball's Lua script `Assets/Scripts/ShowcaseContacts.lua` (SCR-45) logs `Ball hit <entity> (impulse N)` and `Ball left <entity>` in the Console as it lands and bounces. |
| `Joints` (middle row, centre left) | Play: `HingePendulum` swings in its plane within about +/-69 degrees; `ConeTwistLamp` swings and circles under its pivot; `SliderBlock` drops 2 m along a vertical rail and stops at its lower limit (PHY-41 fixed the Bullet slider limits). All are anchored to the world. |
| `Vehicle` (middle row, centre right) | Play: the blue toy `[Vehicle] Car` (`VehicleComponent`, four raycast wheels, PHY-09; 0.9 x 1.6 m, 120 kg) drops onto its suspension and rests level, 5 m behind the yellow `[Vehicle] Barrier Front`. Its script `Assets/Scripts/ShowcaseVehicle.kts` (SCR-12) drives it from the project actions `showcase.drive` (I forward, K reverse), `showcase.steer` (J/L) and `showcase.brake` (N; B opens the equip screen); the legend row lists the keys. No game-view click is needed, only no text field active in the editor. Every fixed step it runs an overlap query in front of the car (behind it while reversing): a barrier inside it turns red, and with the script parameter `assist` on the car brakes before it. Parameters on the car's Script component: `power` (throttle scale, 0.8), `maxSpeed` (4 m/s), `assist` (on), `lookAhead` (query length, 1.5 m). On the first Play of a new project the script compiles for a few seconds first: the status bar shows "Compiling scripts…" and the console says when it runs. The scenarios `Scenarios/areas/vehicle-drive` (the assist stops it before the barrier), `vehicle-brake` and `vehicle-steer` (SMP-16) drive it headless with real physics through these actions (`skate test <project>`). |
| `Audio` (middle row, far right) | Play: `Emitter3D` (the cyan sphere) plays the bundled song `Assets/Sounds/Music/aquarela do brasil.mp3` (the project's copy of `engine:Sounds/Music/aquarela do brasil.mp3`; reference-mode projects get just this copy) on loop (AUD-10). Its sound import settings come with the project (TLG-26): **Stream** *Always*, loop 5–10 s, so it plays from 0 to 10 s, then repeats 5–10 s, in the editor and in an exported game (AST-52). It is positional: streamed on the music bus and downmixed to mono, so it gets louder from 25 m down to 1 m and pans as the camera moves around it. `playOnAwake` (the default) starts it on Play; it is silent while editing, and Stop silences it. |
| `Prefabs` (front row, left) | The prefab library (GPL-04): ledge, hubba, manual pad, grind box, funbox, rail, handrail, kinked rail, 3- and 5-stair sets, kicker, bank, quarter pipe, crate, barrel and bench, in concrete and two woods. Each is static with its hull colliders (debug draw shows them). At the end of the second row, `[Prefabs] Instance` is an instance of the project prefab `Assets/Prefabs/ShowcaseCrate.prefab` (a grey `Crate`) that overrides its name, colour (orange) and place: select it, the inspector's Overrides list shows all three; Revert on `RenderComponent › material` turns it grey, Ctrl+Z brings the orange back (ECS-28). |
| `Netcode` (front row, centre) | Play: client-side prediction (NET-03) with the kinematic skater step (GPL-17). A server and two clients run in-process over a simulated link (120 ms one way). The rider pushes, carves a circle and ollies every 2.5 s. **Green ghost** = server state; **blue** = the owning client's prediction, which moves on its own inputs at once and stays just ahead of the ghost; **orange** = the copy another client interpolates, visibly behind. Select `[Netcode] Session` to change `Latency` or `Packet Loss` in Play (the session restarts) and read `Prediction Error` / `Interpolation Lag`. Under loss an input can be dropped in all its redundant copies; the blue box is then corrected and eased back onto the server path over 0.1 s. The session uses the project's **Project Settings › Network** values and restarts when they change (NET-08). `[Netcode] Replicated Object` shows how a replicated object is set up: `Network Identity` (Prefab Id `player`) and `Network State` (read-only values). |
| `Animation` (front row, right) | `Character`: the bundled character looping the walking clip in place. `Upper-body mask`: walking legs, skater-controller upper body (EDT-16). `Blend tree` (TLG-24, ANI-23): its controller `Assets/Animations/ShowcaseBlend.controller.json` has one state, a 1D blend tree on the float parameter `speed` from walking (-1) to running (+1). Parameters start at 0, so in Play it jogs half walking, half running. Open the Animator window on it to see and edit the tree (thresholds, children, live preview) and its parameters (ANI-26). `LOD (back away: choppier)` (ANI-37): walks with a short-range Animation LOD (near 4 m, far 8 m, 8 Hz / 2 Hz, off-screen 1 Hz); back the camera away in Play and its walk turns choppy. Edit the values in the Animator inspector's Animation LOD section. |
| `Fog` (front row, far right) | Eight orange `Post_*` pillars recede along the right edge of the floor. In Play, the overlay's **Cycle fog** button (top right) steps the scene fog through off, linear, exp, exp² and exp² with height fog. Models, the floor, the sky and particles fog alike. The sky fogs like geometry at the far plane, and height fog keeps the sky clear overhead. In the editor, set the same options on the scene's `EnvironmentComponent` (`renderFog`, `fogMode`, `fogDensity`, `fogStart`/`fogEnd`, `fogHeight`, `fogHeightFalloff`) (REN-09). |
| `Nature` (far row, left) | Part 1 of the REN-29 area (TLG-17). `Pool`: a raised 10 x 6 m pool, 1.5 m deep (`WaterComponent`, `material = WaterMaterials.POOL`, calm-pool waves). Check that the water reflects the sky and nearby objects (IBL, SSR), refracts the pale pool floor (the area pad), and shows shore foam where it meets the walls and the three `StepIn_*` steps; three `StepOut_*` steps climb the west wall from outside. In Play the floating props drop in and float (PHY-16 buoyancy): `CrateLight`, `CrateMedium` and `CrateHeavy` (200, 500 and 850 kg/m³) bob and settle, the lighter riding higher; the red beach `Ball` (100 kg/m³) sits almost on top of the water; the `Log` (600 kg/m³, cylinder collider) floats on its side and rolls. The pool's waves are wind-driven: the overlay's **Cycle wind** button (top right, `EnvironmentComponent.windCycleButton = WindToggle`) steps the wind calm, breeze, storm (`WindCycle`), and the ripples and the bobbing grow with it (calm about 0.2x, storm 3x the breeze amplitude). In the editor, the same fields are on the scene's `EnvironmentComponent` (`windSpeed`, `windDirection`, gusts) and on `Pool`'s `WaterComponent`. Check the look on both the OpenGL and the Vulkan renderer (VK-08). Water sounds (AUD-15, checked by TLG-25): `Pool` sets its own **Ambience Clip**, **Ambience Volume** and **Splash Clips** (Properties > `WaterComponent` > **Audio**, the bundled `engine:Sounds/Water/` clips); in Play each prop falling in splashes and a loop is heard within 30 m of the edge. The scene camera starts about 88 m away, out of reach: move `Camera` next to the pool before Play (steps in `docs/testing/TLG-25.md`). Grass, trees and bushes come in part 2 (REN-29 task 13b). `[Nature] Grass (Foliage)` (TLG-48, REN-38): a 14 x 1.4 m strip of the built-in grass (a **Foliage** component, flat placement) along the pool's front edge; it sways in the scene wind, harder after **Cycle wind**. |
| `Terrain` (far row, right of Nature) | TLG-23 (REN-36, REN-37, REN-43, PHY-26). `[Terrain] Hills`: an 8 x 8 m island mound up to 2.5 m high (`TerrainComponent`, `streaming = ON`, 2 x 2 chunks of 4 m), one biome (`Showcase hills`: grass on flat ground, rock on slopes over 30 degrees) with one scatter rule, `rocks`, using the engine's grey rock material (`engine:Materials/rock.skmat`): small grey rocks on the mound, in the editor and in Play. In Play the yellow `[Terrain] Ball` drops onto the mound and rolls off; it carries a `StreamingFocus`, so the heightfield collider (the physics ring) streams around it. Select the ball to try the `@Range` slider on `StreamingFocus.radiusScale` (ECS-29). TLG-18 (REN-28 §11): `[Terrain] Island`, a 96 m procedural island (`showcaseIslandTerrain()`, 0.5 m spacing, every chunk resident) with the three default biomes (sand beach, grass with rocks, rocky peak), centred at (0, 0, -84), just behind the floor's back edge. Its stamp flattens an 8 x 12 m pad 3 m up at local (-18, 10); `[Terrain] Island Ramp` (a light wood kicker) stands on it. Select the island and press **Reroll Seed** in Properties (or edit **Seed Offset**): the ground changes, the pad and ramp stay, and the same value gives the same island back. In Play (editor or export) the overlay's **Reroll island** button (top right, under the input counter; `RerollIsland`, bound through `TerrainComponent.rerollButton`, REN-66) does the same. `[Terrain] Sea` (TLG-53, REN-39): the scene's **Ocean** (`OceanComponent`), 1 m below the floor's top, with the **Auto** shore mask: it follows the largest terrain, the island, so the island's edge is flooded into a shallow shelf with foam along its beaches, the pad and ramp stay dry, and the sea goes on to the horizon with the floor standing over it like a pier. Its waves are a quarter of the ocean swell and wind-driven: flat when calm, rough after **Cycle wind** steps to the storm, the crests still under the floor. |
| `Items` (far row, right of Terrain) | TLG-24 (GPL-27). `[Items] Mannequin`: the bundled character with an `EquipmentComponent` wearing the bundled hat (`HEAD`) and glasses (`EYES`); in Play `AppearanceSystem` shows them on its head. It also has an `InventoryComponent` (4 slots, a spare pair of glasses) and a `HealthComponent` at 65 / 100. `[Items] Chest`: a wooden box whose `InventoryComponent` holds two hats and a pair of glasses. Select each to see the item rows in Properties. GPL-28 added the combat demo around them (turret, hammer, mine, target crates). TLG-15: `[Items] Player (T, then F picks up, B opens the equip screen)`, an engine-only character (`CharacterBody3D`, `PlayerController`, Take Control, its own follow camera) carrying the jacket in a 6-slot inventory, with nothing worn. Walked up its lane with WASD, it picks up `[Items] Pickup: hat (F)` with F (`InteractionFocusChanged` carries "Pick up" while it is in reach; SMP-4: the overlay's `PromptLabel` shows "F: Pick up", "F: Open" at the chest) and `[Items] Pickup: glasses (walk into them)` on contact; B opens the equip screen on it, where the jacket, hat and glasses equip to TORSO, HEAD and EYES and show on it. Within 2 m of `[Items] Chest` (an `open` Interactable, GPL-64), F ("Open") shows the container screen (GUI-29): the player's items beside the chest's, one click moves a stack across, and walking away closes it. |
| `PostFX` (far row, far right) | TLG-24 (REN-24, REN-45). The scene has a `PostProcessComponent` that overrides two project settings: SSAO on, bloom intensity 0.2 (project default 0.05). Look for contact darkening where `CornerSphere` meets `BackWall`, `SideWall` and the floor (SSAO), a halo around the three `Glow_*` cubes (bloom) and smooth edges on the four thin tilted `Bar_*` (FXAA, on by default). Select the scene (or open the Post-Processing window) and untick an override to compare with the project look; tick it again and the stored value comes back. There is no Play button for this yet, unlike fog and wind. |
| `City` (far row, between Nature and Terrain; the city itself behind the island) | TLG-42 (AST-34, AST-53), TLG-66. When the project is created, the template generates a city from the engine's bundled OpenStreetMap tile of the MACBA square in Barcelona (`CityGenerator.generateSample(OsmSamples.BARCELONA_MACBA, backend)`, no network): the prefab `Assets/Prefabs/macba_barcelona.prefab`, its chunk models under `Assets/Models/macba_barcelona/`, its materials and the snapshot. `[City] OSM City` is an instance of that prefab at full size (1:1; the tile is about 284 x 267 m, buildings up to 30 m), standing behind the island, right of centre in the overview's background (`FeatureShowcase.CITY_CENTER`, about (138, 0.02, -305)). Its streets use the generator's asphalt texture and its walls, paths and squares its concrete texture; roofs, grass and the open ground are plain colours (no bundled texture for them yet). Buildings whose centroid lies inside the tile overhang its edge, so the city stands on `[City] Outskirts`, a ground-coloured apron 36 m deep in front of it. To walk or drive there from the `City` pad: go to the floor's back edge, follow it right to the back-right corner, take `[City] Causeway East` (8 m wide, level with the floor) past the island's east side, then `[City] Causeway North` to the outskirts; the causeway ends in line with the tile's way in (local x = -82 m; the street grid runs diagonally, so no street runs straight in). The overlay's bottom centre shows the map data notice, `City map data (MACBA, Barcelona): © OpenStreetMap contributors, ODbL 1.0` (`CityAttribution`). An export writes the same notice into `CREDITS.txt`. The city's static colliders sit on its `Chunk_*` children; physics builds nested bodies (PHY-49), so the city is solid in Play (`Showcase_City_HoldsTheGeneratedCityPrefabAndShowsItsAttribution` casts rays onto it, TLG-43; `Showcase_City_IsReachableOnFootFromTheCityPad` checks the route; `FeatureShowcaseCityGpuTest` writes `build/showcase-city/*.png`). |
| `Surfaces` (near row, in front of Prefabs) | TLG-35 (REN-44: REN-60, PHY-46, GPL-49, AUD-19, REN-61). A row of grounds to ride across, looking down -Z from the start line, left to right: `[Surfaces] Sand pit` and `[Surfaces] Ice patch` (8 x 8 m flat terrains, every layer's **Surface** set to Sand or Ice; the ice has a translucent `[Surfaces] Ice sheen` over it, no collider), `[Surfaces] Snow slope` (a 12 x 12 m snow terrain with a 1.2 m ridge near the start line: walk up, ride down toward -Z), then six 1.5 m lanes `[Surfaces] Lane: concrete`, `park_concrete`, `plywood`, `brick`, `tile` and `carpet` (static boxes whose material names the surface) with a grindable `[Surfaces] Coping ledge` along the park concrete lane. `[Surfaces] Skater` (the Skater prefab) stands at the start line with `[Surfaces] Skateboard` a metre ahead; like the Walker its **Input State** source is None, so in Play set it to **Local**, then press **C** twice to reach `[Surfaces] Camera`, which follows it. Ride onto each ground: sand slows the board hard and the skater steps off below walking pace, ice and snow slide when carving and snow has no push, carpet has no push either, and the board's roll, slide and landing sounds change with the surface (GPL-52). Trails in the sand and snow come with GPL-50 (stamp writers). With **Show Surfaces** (the terrain's Tools) each ground takes its debug colour. `Showcase_Surfaces_*` in `FeatureShowcaseSmokeTest` cast the skater's own ground probe over every ground. SMP-9 (game code, see *Game code* below): `[Surfaces] Coin 1` to `3` float 0.6 m up straight ahead of the skater, 3.5, 6 and 8.5 m from its start; they spin (`Code/Spinner.kt`), and riding or walking through one collects it: it disappears, `CoinLabel` shows **Coins: N / 3** and the console logs `coin collected: N` (`Code/Coins.lua`). Landing an air trick shows its name (`TrickLabel`). |
| `Destruction` (near row, right of Surfaces, in front of Fog) | TLG-46 (PHY-29: PHY-51, PHY-52, PHY-54, AUD-21, REN-72, REN-73, ECS-41). Every prop has a **Destructible** component. Three crates of three strengths (`[Destruction] Crate: weak`, `medium`, `strong`) start 4 m up and fall when Play starts: the weak one shatters on landing, the medium one cracks (crack sound) and holds, the strong one takes nothing. `[Destruction] Glass pane`, `[Destruction] Fence panel 1` and `2` and `[Destruction] Statue (runtime fracture)` (on `[Destruction] Plinth`) are static: **Break now** in their inspector (Play) cuts them at runtime and leaves their base standing. The crates, the pane, the fence and the statue are all cut at runtime from the project's own closed models, `Assets/Models/ShowcaseBlock.obj` and `ShowcaseStatue.obj`, written with the project. Pieces carry the break and crack sounds (AUD-21) and dust (REN-73) of their surface (crate, glass, wood, stone). `[Destruction] Explosive barrel` (metal) is removed when it breaks and explodes (PHY-56, TLG-47): radius 3 m, damage 300, push 400 N·s, which dents and throws the strong crate 2.4 m away. `Showcase_Destruction_*` in `FeatureShowcaseSmokeTest` break each prop. |
| `Swim` (near row, left of Surfaces) | TLG-54 (GPL-29 t1: GPL-67 to GPL-71, ANI-52 to ANI-54). `[Swim] Basin water`: a 10 x 11 m basin sunk just past the floor's west edge, **3.5 m deep** (the Nature pool has 1.5 m), its surface 0.3 m under the floor's top (`WaterComponent`, calm pool, `cutsOcean` so the showcase sea does not show through). Along its deep (north) part the floor's edge goes straight down: a treading swimmer climbs out there with **Space** (the edge is 0.3 m above the water, within `SwimComponent.climbOutMinHeight`..`climbOutMaxHeight`). Its south part is `[Swim] Wade-out slope`, a 21 degree ramp from the basin's floor up to the floor's top, to wade out. The Surfaces skater swims (`PlayerController.waterResponse = SWIM`, a `SwimComponent`): take control (**T**), walk or ride it into the basin; **Ctrl** dives (and sinks), **Space** rises, **Shift** strokes faster, the stick or WASD swims where the camera looks underwater. The breath (`BreathChanged`; SMP-4: the overlay's `BreathLabel` shows "Breath 73%" under water, red with "surface!" on the warning, hidden when full) drains while the head is under, warns below 30 % and bails and respawns at 0. **R** (gamepad **Y**) recalls the board into the skater's hand, from wherever it floats. |
| `AI` (between Fog and Destruction, east of the Walker) | TLG-60 (GPL-74: GPL-77, ANI-57, EDT-167). `[AI] Navigation (select me: Bake)`: a Navigation (debug draw on) over the pad, a 0.5 m thick `[AI] Wall` and a closed `[AI] Pen` (1 m fences, below the eyes). Its grid bakes at Play when no `.nav` is saved; **Bake** in its inspector saves one. `[AI] Patrol guard (Shooter)` (blue skin): an Enemy AI with the Shooter tuning (keeps 6 m, strafes, flees under 25 %, sight 8 m) walks `[AI] Guard route` (four child points) round the wall, and fires `[AI] Guard pistol` slowly (2 damage, 1.5 s). `[AI] Rusher (in its pen)` (red skin): melee, never flees, sight 10 m; it runs at you but cannot leave its pen. `[AI] Follower (Nav Agent: follows the Walker)` (green skin): a plain Nav Agent whose target is the Walker. All three are characters like the Walker with their Input State source **AI**. The Walker now has 200 health, so the enemies take it for a target: **T** on the Walker, walk east out of the Animation area into the AI pad; the guard spots you, chases and shoots, the Rusher presses against its fence, the follower trails you. The guard and the Rusher animate on the humanoid controller (`engine:Animations/humanoid.controller.json`, SMP-2, GPL-85): the guard raises its pistol while it attacks (its arms pitch towards you, each shot recoils), the Rusher punches at each blow, and both flinch when hit. Hit them back with G, H, V; a dead enemy goes limp (ragdoll) and is removed after 5 s; with its Ragdoll removed it plays the death clip instead. `FeatureShowcaseAiTest` loads the saved scene and plays the area on Bullet: the grid is baked (the wall blocks, the pen is closed) and the guard spots the Walker. |
| `Co-op` (between Shadows and the Nature pool, at (-7, -19.5)) | SMP-19 (INP-34). Local co-op, one gamepad per player: player 1 is the first gamepad, player 2 the second; the keyboard belongs to no player. `[Co-op] Cube: player 1 (red)` and `[Co-op] Cube: player 2 (blue)` carry an **Input State** with **Player** 0 and 1 (the inspector shows each cube's `moveDirection` following its own pad in Play). `[Co-op] Station` runs `Assets/Scripts/ShowcaseCoop.kts`, which moves each cube from `ctx.input.player(n)` through the project actions `showcase.coop.x` and `showcase.coop.y` (left stick, gamepad only), at the script parameter `speed` (2.5 m/s), kept on the 6 x 4 m pad. A pad that is unplugged turns its cube grey and leaves it still; the other cube keeps moving; plugging a pad back in fills the empty slot, so the same cube moves again. The toolbar's `CoopLabel` (under **Reroll island**) shows **Co-op: N / 2 gamepads**. `[Co-op] Sign: needs two gamepads (one cube each)` stands at the pad's back edge. Headless, `Scenarios/areas/coop` drives both players with a two-player input timeline (`"player": 0` / `1`) and a single-player push that must move neither cube. |
| `Ratios` (between Particles and PostFX, at (22, -19.5)) | SMP-25 (GUI-38: GUI-38a, ECS-60, EDT-208). Screen aspect ratios. `[Ratios] Board`, a 3.2 x 1.8 m (16:9) white board on two legs with a coloured block in each corner (`[Ratios] Board mark: top left` red, `top right` blue, `bottom left` green, `bottom right` yellow), faces `[Ratios] Camera (FIT)`, a camera with **Fov axis** `FIT` (reference 16:9) 3 m in front of it; **C** cycles to it (fourth camera of `[Camera] Cycle`). FIT keeps the 16:9 view on both axes, so the four marks stay on screen on any ratio: wider screens see more around the board, a phone sees more above and below it. The toolbar's **Screen ratios** button (`RatiosToggle`, left of **Reroll island**) runs `[Ratios] Station`'s script `Assets/Scripts/ShowcaseRatios.kts`, which shows or hides two canvases (hidden at start): `[Ratios] HUD canvas` (**Use safe area** on, **Max aspect** 2.333 = 21:9, Blend) with four pink labels `RatiosCornerTL/TR/BL/BR` anchored to its corners, and `[Ratios] Panel canvas` (**Screen match** `Expand`) with `RatiosPanel`, a 1400 x 260 panel centred on screen whose lines say what to check. In the editor cycle the viewport's aspect presets (EDT-208: 16:9, 16:10, 21:9, 32:9, 4:3, 9:16, 9:19.5, **Simulate safe area**), in a game resize the window: the corner labels stay on screen, on 32:9 they move in to the corners of a centred 21:9 band, with the simulated notch they move clear of it, and the panel stays whole. `[Ratios] Sign: cycle the viewport aspect presets` stands at the pad's right edge. `FeatureShowcaseRatiosTest` saves and loads the scene and lays both canvases out at 9:19.5 (44 px notch on top), 19.5:9 (notch on the left), 32:9 and 16:9: each corner stays inside the root rect, the root inside the safe area and no wider than 21:9, the panel whole; the FIT camera keeps the board's corners on screen at 16:9, 9:19.5 and 32:9 (a fixed vertical FOV would crop it on the phone), and the button shows then hides both canvases. `Scenarios/areas/ratios` cycles to the FIT camera headless. |
| `Online` (between Materials and Terrain, at (7.5, -19.5)) | SMP-20 (NET-22j: `ctx.net`, `ctx.leaderboards`). A race down two lanes for two players. `[Online] Racer 1 (host)` (orange) and `[Online] Racer 2 (player 2 or pacer)` (cyan) wait on `[Online] Start line`; each has a **Network Identity** (server authority) and the script data component `Racer` (`lane`, `progress`, `finishMs`), which the Lua project script `Code/OnlineRacer.lua` registers with `progress` and `finishMs` **replicated** (`hooks.component(..., replicated)`). Clicking **Online** in the area list opens `[Online] Panel canvas` (top centre, **Screen match** `Expand`, hidden at start; another area or **Close** hides it): status, an address or code field, **Host**, **Join**, **Leave**, **Start race**, the race phase and **Best times** (five rows). `[Online] Station` runs `Assets/Scripts/ShowcaseOnline.kts`: **Host** calls `ctx.net.host` (2 players, `visibility` `code`: a code with Steam or the online service, else players join by address), **Join** `ctx.net.joinAddress` (an empty field joins 127.0.0.1) or `ctx.net.join(code)`. **Start race** (or **O**, project action `showcase.online.start`) on the host starts a 3 s countdown shared through `ctx.net.shared` (`phase`, `startAt` on `ctx.net.time`, `winner`); a client's Start is the message `online.start` to the host (`ctx.net.send` / `ctx.net.on`). Holding **U** (`showcase.online.run`, the project's only **net action**) runs: the host reads each player's input with `ctx.net.input(id)` and moves lane 1 (host) and lane 2 (first player who joined); alone, lane 2 is a pacer (`pacerSpeed` 2.5 m/s; `runSpeed` 4 m/s; 8 m lanes). At the finish the host sets `finishMs`; each game submits **its own** player's time to the board `showcase.online.race` (declared in the project's Online settings: ascending, time in ms, 1 s to 10 min) and refreshes the panel. The showcase has no service URL, so the board is the local one and the panel says **Best times (Local)**; with a service it says **(Online)**. `FeatureShowcaseOnlineTest` races offline against the pacer (local board) and online with a host and a client over the in-process network and a fake online service (the client's Start, the shared countdown, the client's net input, the replicated fields and Transform, each game submitting its own time), lays the panel out on a phone, 4:3, 16:9 and 32:9, and checks the legend button and Close. `Scenarios/areas/online` races offline headless. Two games (loopback, LAN, join code), the online board and Steam: `docs/testing/NET-22.md`. |
| `Achievements` (west of Co-op, at (-22, -19.5)) | SMP-33 (GPL-86, SCR-56). Achievements. The project declares two in `Assets/Data/game.achievements`: **Collect 3 stars** (a counter, goal 3) and **Open the trophy case** (a one-shot); the game loads the file at start up (`ProjectRuntime`) and the exported game packs it. `[Achievements] Star 1` to `3` and `[Achievements] Trophy case` stand on the pad, with `[Achievements] Sign: press G for a star, H for the trophy case`. `[Achievements] Station` runs `Assets/Scripts/ShowcaseAchievements.kts`: G (`showcase.achievements.star`) calls `ctx.achievements.report` and sinks the next star, H (`showcase.achievements.trophy`) calls `ctx.achievements.unlock` and turns the case gold. The legend's **Achievements** button opens `[Achievements] Panel canvas`: one row per achievement (title, progress / goal, or *unlocked*, from `progress` and `isUnlocked`) and the last one unlocked (`onUnlocked`). Progress is kept in the save slot, so collected stars stay gone on the next Play. The unlock toast and list widget (GPL-86c) are not in the showcase yet. Headless, `Scenarios/areas/achievements` takes two stars and opens the case. |
| `Stats` (between Online and Ratios, at (14.5, -19.5)) | SMP-34 (GPL-87e, SCR-57). Stats. `[Stats] Station` holds a `StatsComponent` (`speed=4:0:12`, `strength=1:0:10`, derived `damage=strength*2`) and `ShowcaseStats.kts`. Three pads: **Z** (green) a timed +50% speed for 5 s, **X** (red) a stacking +1 strength up to 3, **V** (grey) removes both. The pads sink while their buff is active; the legend's Stats button opens a readout of each stat's final value and base (gold when buffed). Scenario `areas/stats`. |
| `Quests` (between Achievements and Co-op, at (-14.5, -19.5)) | SMP-35 (GPL-88, GUI-52, SCR-58). Quests. The project declares two in `Assets/Data/game.quests` (loaded at start up by `ProjectRuntime`, packed with the game): **Orb hunt** (ordered: collect 3 orbs, then deliver them) and **Finale** (requires the orb hunt, starts by itself). `[Quests] Station` runs `ShowcaseQuests.kts`: **B** starts the orb hunt (`ctx.quests.start`), **Y** collects the next orb (`report`, the orb sinks), **T** delivers the orbs (`complete`), then celebrates the finale; the delivery and finale pads turn gold when their quest completes (`state`, `onCompleted`). The legend's Quests button opens the engine's journal widget (`QuestJournal`, active quests with their objectives and progress) and the HUD tracker (`QuestTracker`), and the quest toasts play as quests start and finish. Progress is kept in the save slot. Scenario `areas/quests`. |
| `Weapons` (back-middle strip, 28 m lane at (0, -5)) | SMP-38 (GPL-90g). Shooting range. Press **T** to take control of `[Weapons] Player` (first person, pistol, 36 rounds). Left click fires, **R** reloads, **[** and **]** switch weapon. Rifle, shotgun and grenade launcher pickups with ammo boxes lie beside the start (they respawn); wooden target crates (60 health, shatter) and four sturdy dummies (500 health) stand at 3 to 25 m, with a backstop at the end. The weapon files are `Assets/Data/game.weapons`, `Assets/Items/ammo.*.item.json` and `Assets/Prefabs/Grenade.prefab`. Scenario `areas/weapons`. |
| `Currency` (between Co-op and Online, at (0, -19.5)) | SMP-36 (GPL-89, SCR-59, GUI-53). Currency and shop. The project declares the currency **Coins** in `Assets/Data/game.currencies` and a shop selling a **hat** for 5 coins (2 in stock) in `Assets/Data/game.shops` (loaded at start up by `ProjectRuntime`, packed with the game). `[Currency] Station` holds an inventory and runs `ShowcaseCurrency.kts`: **7** picks up the next of three coins (`ctx.currency.add`, +2 each, the coin sinks), **8** buys a hat from `[Currency] Merchant` (`ctx.shop.buy`, spends 5 coins, adds the hat to the station's inventory; a hint shows when it fails). The legend's Currency button opens the engine's shop widget (`ShopWidget`: one row per entry with its price and stock; a click or confirm buys for the controlled character) and the HUD balance (`CurrencyWidget`). Balances and shop stock are kept in the save slot. Scenario `areas/currency`. |
| `[Camera] FirstPerson` (on the Animation area) | ECS-21: a secondary 70 degree camera with a `FirstPersonCameraComponent` on `[Animation] Character` (not the default camera). Select it and edit `eyeHeight`, `forwardOffset` or `pitch`: the camera moves on the next frame, in the editor and in Play. |
| `[Camera] Cycle` (on the Animation area) | EDT-119 (GPL-22, INP-12): a `CameraCycleComponent` that cycles `Camera`, `[Camera] FirstPerson`, `[Surfaces] Camera` (TLG-35) and `[Ratios] Camera (FIT)` (SMP-25) with the `camera.cycle` action (C, gamepad Back). Select it: its `actionId` shows the input action picker (actions grouped by context, a tooltip per row naming its context and category; pick one, Ctrl+Z restores it). In Play press C: the Game Viewport switches to the first-person camera on `[Animation] Character`; press C again to come back. |
| `[Cutscene] Fly-by` (on the Animation area) | ANI-62: a `CutsceneComponent` (docs/design/ANI-62.md) with a 6 s timeline: camera keys flying by `[Animation] Character` (the `[Cutscene] Camera` object), an animation key and an event key (`showcase.cutscene.end`, a `CutsceneEvents.Fired`). Select it to edit the keys in the inspector. In Play press V to play it; Enter (gamepad Start) skips it (`cutscene.skip`); the previous camera returns when it ends. |
| `UI` (screen overlay) | In-game (non-ImGui) canvas: title and hint, top right **Cycle fog**, **Cycle wind** and under them the random seed and five dice rolls from the `showcase.dice` stream (filled in Play by `[UI] SeedController`, script `Assets/Scripts/ShowcaseSeed.kts`; same seed, same rolls on every Play: ECS-14), and under them `InputLabel`, which counts presses of the project action `showcase.ping` (P or gamepad Y; see *Project input actions* below), the area legend (Overview plus one focus button per area), and bottom-right a tinted panel, formatted text ("Formatted text: 42"), a button with solid hover/press backgrounds (GUI-07), a 60% progress bar, a draggable slider and, above the list, a text input (GUI-42: click it or focus it and type; gamepad A, or a second click, opens the on-screen keyboard). No `!!key!!` text; the layout keeps its corners when the window is resized. In the Hierarchy the canvas `[UI] Canvas` is grouped by screen region (TLG-16): `Header` (title, hint), `LegendPanel` (its title and focus buttons are children of the panel), `Toolbar` (Cycle fog, Cycle wind, seed, input label, Reroll island, co-op label, Screen ratios), `WidgetPanel` (its widgets are children of the panel) and `MapCorner` (minimap, Map button); the full map's canvas `[UI] Map` has `Dim`, `Header`, `FullMap` and `MapClose`. SMP-4: `Hud` (bottom centre, hidden until their events arrive) holds `PromptLabel` and `BreathLabel`, driven by `[UI] HudController` (script `Assets/Scripts/ShowcaseHud.kts`) from the gameplay events `interaction.focus` and `swim.breath` that every script receives (SCR-30), and SMP-9's `TrickLabel` (the name of the trick the Surfaces skater just landed, from `trick.completed`, for 2.5 s) and `CoinLabel` (**Coins: N / 3**, set by the Lua project script `Code/Coins.lua`): no HUD code, the game strings `showcase.prompt.*` (with `{action:interact}`) and `showcase.breath*`. |

Overlay strings are `showcase.*` keys in the bundled `assets/Data/strings/game/showcase` table (EN and FR), which the editor merges too; projects' own `Assets/strings.properties` are not loaded by the engine yet.

### Game code (TLG-93, SMP-9)

The showcase project has a `Code/` folder (written by `FeatureShowcase.writeCode` from `src/main/resources/templates/showcase/code/`; user guide: [docs/user/game-code.md](user/game-code.md)):

- `Code/Spinner.kt`: the `@Serializable` component `showcase.Spinner` (`degreesPerSecond`) and `SpinnerSystem`, which turns every Spinner around Y.
- `Code/ShowcaseGame.kt`: the module `showcase.ShowcaseGame`. `register` adds the Spinner component; `install` adds the system and the pause menu option `showcase.spin` (**Spin: slow / normal / fast**, x0.25 / x1 / x4; strings `showcase.spin.*`, EN and FR).
- `Code/Coins.lua`: a project script. It registers the data component `Coin` (`value`, `radius`) and the system `showcase.coins`, which collects a coin when `[Surfaces] Skater` or `[Surfaces] Skateboard` comes within its radius: `ctx.scene.destroy` removes it (SCR-38) and the HUD's `CoinLabel` (`showcase.coins`, EN and FR) counts it through `getComponent("UiText")`. The count starts again with each Play.

The scene saves each coin's Spinner as a missing type until the code compiles; then the module host restores it. `FeatureShowcaseGameCodeTest` compiles the real `Code/` over the saved scene and plays the systems; `FeatureShowcaseHudTest` covers the trick label.

### Project input actions (INP-11, AST-48)

The showcase project declares its own action in `Assets/Data/input.actions.json` (written by `FeatureShowcase.writeInputActions`; the project's `gameplaySettings.inputMappings.actionsPath` points at it): `showcase.ping`, "Ping", category *Showcase*, context `gameplay`, default P and gamepad Y. No code defines it. `[UI] InputController` (script `Assets/Scripts/ShowcaseInput.kts`) counts its presses in the overlay's `InputLabel`. It declares two script parameters (SCR-08), edited on `[UI] InputController` in the inspector: `step` (added per press, default 1) and `start` (the count shown when Play starts, default 0).

- **Play**: press P (or Y on a gamepad); the label counts up.
- **Key Bindings**: the action is listed under *Showcase*. Rebind it, rename it or change its default; Play again and the new key counts. Removing it leaves the label at 0.
- **Export** (AST-48): the exported game packs `Assets/Data/input.actions.json`, so P counts presses there too.
- **Co-op** (SMP-19): the file also declares `showcase.coop.x` and `showcase.coop.y` (left stick, no key), which the `Co-op` station reads per player through `ctx.input.player(n)`.
- **Online** (SMP-20): `showcase.online.start` (O) and `showcase.online.run` (U). The project's network settings list `showcase.online.run` as its only net action (`netActions`), so each client sends it to the host every step.
- **Achievements** (SMP-33): `showcase.achievements.star` (G) and `showcase.achievements.trophy` (H).
- **Stats** (SMP-34): `showcase.stats.speed` (Z), `showcase.stats.strength` (X) and `showcase.stats.clear` (V).
- **Quests** (SMP-35): `showcase.quests.start` (B), `showcase.quests.report` (Y) and `showcase.quests.finish` (T).
- **Currency** (SMP-36): `showcase.currency.coin` (7) and `showcase.currency.buy` (8).

## How-to-play panel in every template (TLG-64)

Every game template (Skate, Feature Showcase, Marble Run, Tetris, Big Island, Parkour, Racing, FPS arena) declares a `TemplateInstructions` (`templates/TemplateInstructions.kt`): a one-line goal and its control lines. `ProjectCreator` adds it to the template's first scene as the canvas `Instructions` (panel `InstructionsPanel`: `InstructionsTitle`, `InstructionsGoal`, one `Instruction_<id>` per line) with `InstructionsController` (script `Assets/Scripts/instructions.kts`). It writes the text to `Assets/strings.properties` and `Assets/strings_fr.properties` (keys `instructions.*`), and adds the project action `instructions.toggle` (H, gamepad right stick click) to `Assets/Data/input.actions.json`.

- Each control line is `{action:<id>}` placeholders (GUI-35) followed by what the control does. It names the bindings of the active scheme (keyboard and mouse, or gamepad), switches when the player changes device, and follows a rebind in Key Bindings and the game language. Every panel ends with `ui.pause` (pause menu) and `instructions.toggle`.
- The panel shows when Play starts and hides after 12 s. `instructions.toggle` shows or hides it at any time; once the player has used it, the panel stays as they left it.
- The free-fly camera of Big Island and the Feature Showcase reads W A S D, E / Q, Shift and the right mouse button directly (no actions), so those two lines are fixed text.
- The panel sits at the bottom right. In the Feature Showcase it sits at the top centre, right of the area list.
- The old one-line "controls" texts of the HUDs are gone. Hints that name a template's own control (restart, pause, break, throw, save, load) use placeholders too.

Checked by `TemplateInstructionsTest`. It creates each template's project, reads back the written scene, string tables and actions file, and expands every line for the keyboard and the gamepad, in English and French. Each line must name the bindings of its actions. `MarbleRunPlayTest` runs the real script: the panel hides after a few seconds, H shows it, and a right stick click hides it again.

## Feature checklist (rule 9)

GameEngine.md rule 9 points here. Every done task with a user-visible feature has a line: **where** it is demoed (Showcase area, `MainScene` per rule 12, another sample), **editor** (an editor feature with no scene demo: how to check it), or **missing** (no demo yet: the follow-up task). Fixes and internal work (refactors, flaky tests, natives packaging, design notes) are not listed. A task that adds a feature adds its line in the same task or names a `TLG` follow-up (rule 9).

Automated coverage: `FeatureShowcaseTest` (structure), `FeatureShowcaseSmokeTest` (5 s of Play with the real systems, one `Showcase_<Area>_<Effect>` test per area), `FeatureShowcaseInputTest` (project actions and the input script).

### SMP-33 (GPL-86: achievements)

| Task | Feature | Coverage |
|------|---------|----------|
| GPL-86a, SCR-56 | Definitions asset, `AchievementService`, save section, `ctx.achievements` | **Showcase** `Achievements` (area above; `FeatureShowcaseSmokeTest`, `Scenarios/areas/achievements`) |
| GPL-86c-e | Toast, list widget, editor window, CLI/MCP ops | **missing** in the showcase until they land |

### SMP-34 (GPL-87: stats)

| Task | Feature | Coverage |
|------|---------|----------|
| GPL-87a-b, SCR-57 | `StatSet`, modifiers (timed, stacking), derived stats, `StatsComponent`, `ctx.stats` | **Showcase** `Stats` (area above; `FeatureShowcaseSmokeTest`, `Scenarios/areas/stats`) |
| GPL-87d | Inspector, commands, CLI/MCP ops | **missing** in the showcase until it lands |

### SMP-35 (GPL-88: quests)

| Task | Feature | Coverage |
|------|---------|----------|
| GPL-88a, SCR-58 | `QuestSet`, `QuestService` (ordered objectives, requirements, auto start), save section, `ctx.quests` | **Showcase** `Quests` (area above; `FeatureShowcaseSmokeTest`, `Scenarios/areas/quests`) |
| GUI-52 | Journal and tracker widgets, quest toasts | **Showcase** `Quests` |
| GPL-88d-e | Quests window, CLI/MCP ops | **missing** in the showcase until they land |

### SMP-36 (GPL-89: currency and shop)

| Task | Feature | Coverage |
|------|---------|----------|
| GPL-89a-b, SCR-59 | `CurrencySet`, `CurrencyService`, `ShopService`, save sections, `ctx.currency`, `ctx.shop` | **Showcase** `Currency` (area above; `FeatureShowcaseSmokeTest`, `Scenarios/areas/currency`) |
| GUI-53 | Currency HUD and shop widgets | **Showcase** `Currency` |
| GPL-89e, EDT-256 | Currencies and Shops windows, CLI/MCP ops | **missing** in the showcase (editor only) |

### SMP-20 (NET-22: online play and leaderboards)

| Task | Feature | Coverage |
|------|---------|----------|
| NET-25, SCR-47 | `ctx.net` session: host, join by address, status and events, players, shared state, messages, `loadScene` | **Showcase** `Online` (area above; `FeatureShowcaseOnlineTest`, `docs/testing/NET-22.md`) |
| NET-28 | Per-player input on the host (`netActions`, `ctx.net.input(id)`) | **Showcase** `Online` (lane 2 runs from the client's input) |
| NET-27 | Server and owner authority, scene object adoption, `ctx.net.spawn` / `setOwner` | **Showcase** `Online` (server authority: the racers' Transform); owner authority and spawning: **missing** in the showcase (one machine shows no difference; CrashBang uses them) |
| SCR-47 | Replicated script fields (`hooks.component(..., replicated)`) | **Showcase** `Online` (`Code/OnlineRacer.lua`: `progress`, `finishMs`) |
| NET-20 | Dedicated server export (`ExportOptions.server`, `server/` start scripts, `docs/online-join-codes.md`) | **Showcase** exports a server like any project (**Also write a dedicated server**); a two-machine run is manual |
| NET-26, NET-33 | Join codes over the online service, port forwarding | **Showcase** `Online` (**Host** hosts by code; `docs/testing/NET-22.md` part 4, `docs/online-join-codes.md`) |
| NET-29 | Steam lobby codes, `findGames`, invites | `docs/testing/NET-22.md` part 6, `docs/testing/NET-29.md` (needs two Steam accounts) |
| NET-24, SCR-46 | `ctx.leaderboards` with the local fallback, Online settings | **Showcase** `Online` (board `showcase.online.race`, **Best times (Local)** / **(Online)**) |
| CLI-33 | `skate online sync-boards` (`online.syncBoards`) | `docs/testing/NET-22.md` part 4 |
| CLI-34 | `scene.run --clients N` | AI kit `skate-online` worked example (`AiKitWorkedExamplesTest`); the showcase scene connects with one client |
| SMP-20 | AI kit skill `skate-online` | New projects' `.claude/skills/skate-online/` (`AiKitSyncTest`, golden copy `docs/ai-kit/`) |

### SMP-25 (GUI-38: screen aspect ratios)

| Task | Feature | Coverage |
|------|---------|----------|
| GUI-38a | Canvas **Screen match** (`Blend`, `Expand`, `Shrink`), **Use safe area**, **Min aspect** / **Max aspect** root rect | **Showcase** `Ratios` (area above: `[Ratios] HUD canvas`, `[Ratios] Panel canvas`; `FeatureShowcaseRatiosTest`, `docs/testing/GUI-38.md`) |
| ECS-60 | Camera **Fov axis** (`VERTICAL`, `HORIZONTAL`, `FIT`), reference aspect, ortho size | **Showcase** `Ratios` (`[Ratios] Camera (FIT)`; `FeatureShowcaseRatiosTest`) |
| EDT-208 | Editor viewport aspect presets and simulated safe area | **Showcase** `Ratios` (the panel and the sign tell the tester to cycle the presets; `docs/testing/GUI-38.md`) |
| TLG-141, AND-35 | Project `FIXED` letterbox; Android safe area | **editor**: Project Settings (`docs/testing/TLG-141.md`); the Android safe area reaches the same `[Ratios] HUD canvas` on a phone (the editor's **Simulate safe area** stands in for it on desktop) |

### SMP-19 (INP-34: local co-op input)

| Task | Feature | Coverage |
|------|---------|----------|
| INP-34 | Per-player gamepad input (`InputStateComponent.player`, `ctx.input.player(n)`, `playerCount`, `isConnected`, `player` in input timelines) | **Showcase** `Co-op` (area above; `FeatureShowcaseCoopTest`, `Scenarios/areas/coop`, `docs/testing/SMP-19.md`) |

### Round 60b (TLG-60: enemy AI)

| Task | Feature | Coverage |
|------|---------|----------|
| GPL-74 (GPL-75, GPL-76, GPL-77), ANI-57, EDT-167 | Navigation grid and bake, Nav Agent, Enemy AI (patrol, sight, hearing, chase, attack, flee), `.nav` | **Showcase** `AI` (area above; `FeatureShowcaseAiTest`, `docs/testing/TLG-60.md`). Since GPL-85 and SMP-2 the enemies drive ANI-57's aim, fire, melee, hit and death layers (`docs/testing/SMP-2.md`) |

### Round 60b (TLG-64: template instructions)

| Task | Feature | Coverage |
|------|---------|----------|
| GUI-35, TLG-75, TLG-64 | `{action:<id>}` in game UI text, templates read project actions, how-to-play panel in every template | **Every game template** (new project from it): the `Instructions` panel, bottom right; top centre in the Feature Showcase (section above; `docs/testing/TLG-64.md`; `TemplateInstructionsTest`, `MarbleRunPlayTest`) |

### Round 52 (TLG-35: surfaces)

| Task | Feature | Coverage |
|------|---------|----------|
| REN-60 | Surface types, terrain layer and material surfaces, Show Surfaces debug view | **Showcase** `Surfaces`: sand, ice and snow terrains, six skate surface lanes, a coping ledge |
| PHY-46 | Per-contact friction and rolling resistance on terrain | **Showcase** `Surfaces`: the sand, ice and snow terrains |
| GPL-49 | Skater response to surfaces (grip, no push, step off on sand, soft landings, sinking, trails) | **Showcase** `Surfaces`: `[Surfaces] Skater` and its board (`Showcase_Surfaces_TheSkatersProbeReadsEachGround_OnFootAndOnTheBoard`) |
| AUD-19, GPL-52 | Surface sound sets: the board's roll, slide and landing | **Showcase** `Surfaces`: ride across each ground (footsteps need footstep markers on the walk clips: not yet) |
| REN-61 | Trails in sand and snow | **missing** until GPL-50 (stamp writers) presses them; then **Showcase** `Surfaces`, the sand pit and the snow slope |
| PHY-23 (19e), GPL-60, TLG-44 | `CharacterBody3D`, and on-foot gameplay on it | **Showcase** `Animation` `[Gameplay] Walker (engine components only)`: its body is a Character Body (no Rigid Body 3D, no Box Collider 3D). It stands, walks and jumps on every backend (`FeatureShowcaseWalkerTest`, `Showcase_Gameplay_WalkerStandsOnItsCharacterBody`). The "Take control" toggle of PHY-19 §5.5 waits for an engine feature: until then set its source to Local by hand |
| PHY-51, PHY-52, PHY-54, AUD-21, REN-72, REN-73, ECS-41 | Shatter into debris, Destructible inspector and Break now, runtime fracture, break and crack sounds, dust bursts, debris registered in the engine | **Showcase** `Destruction` (TLG-46): crates of three strengths, a glass pane, fence panels and a statue cut at runtime; the explosive barrel explodes (PHY-56, TLG-47) |

### Round 48 (GPL-40h: characters as ECS components)

| Task | Feature | Coverage |
|------|---------|----------|
| GPL-40h | A player from engine components only (no game code) | **Showcase** `Animation` `[Gameplay] Walker (engine components only)`: Input State source None; set it to Local in Play to walk it. Its body is a Character Body since TLG-44 (`FeatureShowcaseWalkerTest`) |
| GPL-40h | Skater as plain components, scene format 3 | **MainScene** Skater (`MainScenePlayTest`: loads from disk and walks, mounts and pushes on Play) |
| GPL-47 | Control schemes per device, hints per device, keyboard walk | **MainScene** Skater: every action of every scheme on both devices (`MainSceneControlSchemesTest`); mapping in `docs/controls.md` |

### Round 48 (TLG-28: component coverage)

`ShowcaseCoverageTest` builds the Feature Showcase and Skate Game scenes and fails when an addable component type appears in neither and is not listed there with a reason, so the list below has no gaps and a new component must get a demo or a reason.

| Component | Coverage |
|-----------|----------|
| `AudioListener` | **Showcase** `Camera`: the audio follows it explicitly |
| `ReverbZone` | **Showcase** `Audio` `[Audio] Reverb zone`: fly into the 4 m sphere around the music, which gets a cave reverb |
| `InputContextComponent` | **Showcase** `[Input] Context` (plain context `showcase`, INP-15) |
| `CustomCollider3D` | **Showcase** `Physics` `[Physics] Custom hull`: a convex hull from its points |
| `NonPickable` | **Showcase** `Physics` `[Physics] Click-through glass`: a click in the viewport selects the crate behind it |
| `BoneAttachment` | **Showcase** `Animation`: the red ball on `[Animation] Character` follows the HEAD socket |
| `IkSetup`, `IkTarget` | **Showcase** `Animation` `[Animation] IK character`: the head looks at, and the right hand reaches for, the two target spheres; move them with the gizmo |
| IK inspector (ANI-31) | **Showcase** `Animation` `[Animation] IK presets (select me: pick a preset)`: an empty IkSetup; pick Humanoid walker or Skater, click **Create target here** on a chain, tick **IK preview** and drag the target: the limb follows without Play. IK targets draw as spheres with a tripod; the viewport toolbar person icon shows the IK debug lines |
| `UIListComponent` | **Showcase** UI: the `List` at the top of the widget panel |
| Pickups, interactables, spawn point, props | **Skate Game** template (TLG-27) |
| `MotionIntent`, `NativeScriptComponent` | no demo, by design: runtime-only state and code-set lambdas |
| `SpriteRenderer` | **missing**: the 2D sprite pipeline has no sample; the showcase is a 3D scene |

### Round 44 (TLG-24: gaps from the TLG-21 audit)

| Task | Feature | Coverage |
|------|---------|----------|
| REN-24, REN-45 | Post-processing stack, per-scene overrides | **Showcase** `PostFX` (`Showcase_PostFx_SceneOverridesTurnSsaoOnAndRaiseBloom`) |
| ANI-23, ANI-26 | Blend trees, Animator parameters | **Showcase** `Animation`: `[Animation] Blend tree` (`Showcase_Animation_BlendTreeControllerIsInTheProject`) |
| ANI-31 | IK presets, Create target here, target gizmos, IK debug toggle, edit-mode IK preview | **Showcase** `Animation`: `[Animation] IK presets (select me: pick a preset)` and `[Animation] IK Setup (select me: IkSetup chains)` |
| ANI-32 | IK weight curves in `.skanim` clips, Animation editor IK Weights tab | **Showcase** `Animation`: `[Animation] IK weight curve (Play: left foot reaches mid-step)`, clip `Assets/Animations/ShowcaseIkWeights.skanim` (`Showcase_Animation_IkWeightCurveClipIsInTheProject`) |
| ANI-45 | Runtime root motion (Animator Root motion section, `consumeRootMotion`) | **Showcase** `Animation`: `[Animation] Root motion (walks on the spot)`, `[Animation] Root motion moves the object (Play: walks forward)` (`Showcase_Animation_RootMotionCharactersLoadTheirSettings`, `RootMotionRealAssetsTest`) |
| ANI-47 | Motion warping (`.skanim` warp windows, `Animator.setWarpTarget`, Warp Target component, Animation editor Warp row and root path preview) | **Showcase** `Animation`: `[Animation] Motion warp (Play: first step lands on the marker)`, `[Animation] Warp target (the step lands here)`, `Assets/Animations/ShowcaseWarp.skanim` (`Showcase_Animation_WarpCharacterAndMarker`, `AnimationEditorWindowRenderTest`) |
| ANI-46 | IkSetup HIPS and CHAIN chain kinds, Parkour IK preset | **Showcase** `Animation`: `[Animation] Hips and spine IK (Play: hips back, spine leans forward)`, `[Animation] Hips target`, `[Animation] Spine lean target` (`Showcase_Animation_HipsAndChainCharacterLoadsItsChains`, `IkSetupTest`) |
| ANI-48 | CC0 parkour clips (Quaternius UAL, free editions) retargeted onto James, with warp windows and IK weight curves | **Showcase** `Animation`: `[Animation] Parkour clip: ClimbUp_1m`, `... Jump_Start`, `... Jump_Loop`, `... Jump_Land`, `... Roll`, `... Idle_Loop`; `engine:Animations/Parkour/*.skanim` (`Showcase_Animation_ParkourClipCharactersPlayTheShippedClips`, `ParkourClipsTest`, `ShowcaseClipsGoldenTest`) |
| ANI-50 | Foot IK stays on while walking (fades 3-4 m/s), swing only faster than the body, soft-ground sink depth | **Showcase** `Animation`: `[Animation] Stairs: walking up in place (foot IK lookahead)`; the Skater walking up `STAIRS_5` (`FootIkSystemTest`, `StairsFootIkTest`, `SkateAnimationFromDiskTest`) |
| ANI-51 | Mixamo parkour clips per traversal state (vault, ledge grab, hang, shimmy, climb up) and the skater's push and ollie clips, built by `tools/scripts/mixamo_parkour.sh` | **Showcase** `Animation`: `[Animation] Parkour state: VAULT`, `... GRAB`, `... HANG`, `... SHIMMY`, `... CLIMB_UP`; the Walker's vault and ledge moves; the skater's push and ollie (`MixamoParkourClipsTest`, `Showcase_Animation_EachTraversalStatePlaysItsOwnClip`) |
| ANI-52 | Mixamo swim clips (`swim_tread`, `swim_surface`, `swim_under`, `swim_under_idle`, `swim_dive_in`) for the GPL-29 swim states, built by `tools/scripts/mixamo_swim.sh` | **Showcase** `Animation`: `[Animation] Swim clip: swim_tread` ... `swim_dive_in`, a row right of the parkour state row (`MixamoSwimClipsTest`, `Showcase_Animation_EachSwimClipPlaysOnItsOwnCharacter`) |
| ANI-53 | Swim states in the skater and humanoid controllers: tread/stroke blends by `swimSpeed`, the `swimPitch` hips tilt, `swim_stroke` events, foot chains off | **Main scene** skater on foot with **Water Response: Swim** and a **Swim** component, in a deep **Water** (`docs/testing/ANI-53.md`; `SwimControllerTest`, `BoneTiltTest`, `FootIkSystemTest.Suspended_Swimming_FeetFollowTheClip`) |
| ANI-54 | One-arm board carry: the carry-socket arm holds a recalled board at the side while walking and swimming, the other arm keeps the clip | **MainScene** skater: get off, walk away, press **R** (`docs/testing/ANI-54.md`; `CarryArmTest`, `CarryArmSystemTest`) |
| ANI-55 | `swim_dive_in` cut to the dive from the apex of the jump, so the pose and the gameplay dive start together | **MainScene** pool from `docs/testing/GPL-69.md`: run off the deck into deep water (`docs/testing/ANI-55.md`; `MixamoSwimClipsTest.DiveIn_StartsAtTheApex_WhereGameplayFollowsIt`, `SwimControllerTest.DiveIn_FirstPose_IsTheApexFrame`) |
| ANI-56 | `climb_up` state in the skater and humanoid controllers (the swim climb-out plays `parkour_climb_up`); `pinRoot` state option holds the hips on the body in the climb and the dive-in | **MainScene** swim basin: climb out at the north coping (`docs/testing/ANI-56.md`; `ClimbOutControllerTest`, `PinRootSystemTest`) |
| ANI-37 | Animation LOD distances and rates | **Showcase** `Animation`: `[Animation] LOD (back away: choppier)` (`Showcase_Animation_LodCharacterLoadsItsSettings`) |
| GPL-27 | Items, inventory, health, worn accessories | **Showcase** `Items` (`Showcase_Items_MannequinWearsHatAndGlasses`); pickups and the equip screen on the Items player since TLG-15 (`FeatureShowcaseItemsTest`) |
| PHY-09, SCR-12 | Driving the vehicle | **Showcase** `Vehicle`: `ShowcaseVehicle.kts` drives `[Vehicle] Car` through `ScriptVehicle` (`FeatureShowcaseVehicleTest`) |
| PHY-22, SCR-12 | Scene overlap queries | **Showcase** `Vehicle`: `ctx.physics.overlapBox` ahead of the car; barriers turn red (`FeatureShowcaseVehicleTest`) |
| PHY-43 | Ragdoll from a scene `RagdollComponent` | **Showcase** `Physics` `[Physics] Ragdoll` (round 45): the bones are built from the skeleton when Play starts and the character goes limp after 2 s (`ragdollAfterSeconds`); `Showcase_Physics_RagdollGoesLimpFromTheSavedScene` |
| AST-34, AST-53 | OSM city generator, bundled MACBA tile with its ODbL attribution | **Showcase** `City` (TLG-42; solid in Play since PHY-49, TLG-43) |

### Round 41e

| Task | Feature | Coverage |
|------|---------|----------|
| ECS-29 | Inspector `@Range`, read-only rows, runtime state not saved | **Showcase** `Physics`: select `[Physics] Triangle mesh bank`; its `MeshCollider3D` shows the fixed `meshRef` as a greyed read-only row. `Terrain`: select `[Terrain] Ball` and drag `StreamingFocus.radiusScale` (0.1 to 10 in 0.05 steps). Steps: `docs/testing/ECS-29.md`. |
| INP-11 | Project input actions | **Showcase** overlay `InputLabel` and `Assets/Data/input.actions.json` (section above). |
| AST-48 | Input actions packed in exports | **Showcase**: export it and press P in the game (section above). |
| EDT-115 | Default projects folder, Project Settings rows (FPS, splash, physics backend), backend applied on open | **Editor**: Editor Settings > General > *Default projects folder* is where the New Project wizard starts; Project Settings edits target FPS, splash and physics backend. To check the backend on the showcase: set Physics backend to Simple or Jolt, save, reopen, Play; the `Physics` and `Joints` areas run on that backend. Steps: `docs/testing/EDT-115.md`. |
| PHY-41 | Slider joint limits | **Showcase** `Joints`: `SliderBlock` drops 2 m and stops (`Showcase_Joints_SliderBlockDropsToItsLowerLimit`). |

### Earlier rounds

| Task | Feature | Coverage |
|------|---------|----------|
| REN-07, REN-20 | Point/spot shadows, shadows of mesh-less parents' children | **Showcase** `Shadows` |
| REN-09 | Fog modes and height fog | **Showcase** `Fog` |
| REN-24, REN-30 | Post-processing, quality/MSAA settings | **Showcase** `PostFX` (round 44); quality in Project Settings. |
| REN-25 | Editor grid | **Editor**: scene `GridLines` |
| REN-26 | Ambient light setting, default `Sun` | **Showcase** `Shadows` (`Sun`), scene `EnvironmentComponent` |
| REN-27 | Environment reflections | **Showcase** `Materials` (`Mirror`, gold spheres) |
| REN-29 (part 1), REN-35, PHY-16, ECS-16, AUD-12, AUD-13, AUD-15, EDT-90 | Water, wind-driven waves (default wind: a 3 m/s breeze), buoyancy, water ambience and splashes with per-water sounds | **Showcase** `Nature` (pool, floating props, Cycle wind; the pool's own water sounds, TLG-25, `FeatureShowcasePoolAudioTest`) |
| REN-29 (part 2), REN-38 (38a), ECS-43 | Grass, trees, bushes (Foliage patches) | **Showcase** `Nature` `[Nature] Grass (Foliage)` (TLG-48): built-in grass on a flat patch. Trees and bushes need a `.skfoliage` file (docs/testing/REN-38.md step 5); terrain and mesh placement come with REN-38 slices 38b and 38c |
| REN-39, ECS-45 | Infinite ocean (Ocean, Auto shore mask) | **Showcase** `Terrain` `[Terrain] Sea` (TLG-53, `FeatureShowcaseOceanTest`); **Big Island** `Ocean` (TLG-52) |
| GPL-29 (GPL-67 to GPL-71, ANI-52 to ANI-54, AUD-22) | Swimming, diving, breath, climb-out and wade-out, board recall | **Showcase** `Swim` (TLG-54, `FeatureShowcaseSwimTest`) |
| SMP-4 (SCR-30) | Gameplay events to scripts: breath meter and interaction prompt as script-driven game UI | **Showcase** `UI` `Hud` group, seen in `Swim` and `Items` (`FeatureShowcaseHudTest`) |
| SCR-45 (PHY collision end) | Collision and trigger callbacks and `physics.*` events for scripts | **Showcase** `Physics` `[Physics] Ball` (`ShowcaseContacts.lua`; `docs/testing/SCR-45.md`, `ScriptPhysicsPlayTest`) |
| TLG-93 (SCR-28 to SCR-37, AST-86, AST-87, CLI-14, EDT-197), SMP-9 | Project game code (`Code/`): a Kotlin module with a component, a system and a pause menu option, a Lua project script with a data component and a system, a HUD label from `trick.completed`, a HUD label and entity removal from Lua (SCR-38) | **Showcase** `Surfaces` coins and `UI` `TrickLabel` and `CoinLabel`; the pause menu's **Spin** button (`FeatureShowcaseGameCodeTest`, `FeatureShowcaseHudTest`) |
| REN-34, REN-36, REN-37, REN-42, REN-43, ECS-17, PHY-15, PHY-26 | Terrain, biomes, scatter (grey rocks), streaming, heightfield collider | **Showcase** `Terrain` (`Showcase_Terrain_StreamsRocksAndABallLandsOnTheMound`) |
| ECS-19, PHY-27, AST-36, AST-38 | Prefab scatter entities, scatter colliders, `.skterrain` assets | **missing**: the showcase terrain is procedural with model scatter only; a later TLG slice |
| REN-31 | Project shader overrides and hot reload | **Editor** |
| REN-47 | Change a RenderComponent's model | **Editor**: select any showcase mesh, pick another model |
| VK-01..VK-10 | Vulkan renderer parity | **Showcase**: export with the Vulkan backend; every area should match OpenGL (VK-08 water check in `Nature`) |
| PHY-09 | Raycast vehicle | **Showcase** `Vehicle` (driven by script since SCR-12) |
| PHY-22 | Scene overlap queries | **Showcase** `Vehicle` (SCR-12) |
| PHY-24, PHY-25 | Mesh collider by reference, static oriented boxes | **Showcase** `Physics` (triangle mesh bank) |
| — | Joints (hinge, cone twist, slider) | **Showcase** `Joints` |
| — | Particles | **Showcase** `Particles` |
| AUD-10 | 3D streamed audio | **Showcase** `Audio` |
| NET-03, GPL-17 | Client prediction and interpolation | **Showcase** `Netcode` |
| NET-08 | Network settings and components in the editor | **Project Settings › Network**; **Showcase** `Netcode` `[Netcode] Replicated Object` |
| ANI (clip playback) | Animation | **Showcase** `Animation` |
| ANI-23, ANI-26 | Animator blend trees, published parameters | **Showcase** `Animation` `[Animation] Blend tree` (round 44) |
| ANI-13..ANI-22, ANI-24, ANI-25 | `.skanim`, Animation editor, curve editor, video to animation, Animator window | **Editor** |
| ANI-19, GPL-28 | Clothing remap by bone name | **MainScene**: the `Skater` also wears the bundled skinned jacket (`TORSO`, set by `SkateGameTemplate`); in Play `AppearanceSystem` remaps its joints onto the skater's skeleton by bone name, skins it with the skater's palette and hides the body's torso and arms under it (TLG-25 item 6, `SkateGameTemplateJacketTest`). Also **Showcase** `Items` (`[Items] Mannequin`, the equip screen) |
| ANI-28, GPL-38, ANI-34 (GPL-40g) | Foot IK (FootIkComponent, inspector and debug view) | **MainScene** skater |
| GPL-04, GPL-20 | Prefab library | **Showcase** `Prefabs`, **MainScene** |
| ECS-28 | Prefab instance overrides: listed in the inspector, revert per property (undoable) | **Showcase** `Prefabs` (`[Prefabs] Instance`) |
| GPL-05, GPL-21, GPL-22, GPL-25, GPL-30, GPL-31, GPL-32 | Follow camera, control schemes, camera cycle, water bail | **MainScene** (rule 12) |
| GPL-26 | Skater configs in project assets | **Editor** |
| GPL-27 | Items, inventory, health, accessories | **MainScene**: the `Skater` prefab wears the bundled hat and glasses, and the template adds the skinned jacket (`EquipmentComponent`, shown in Play by `AppearanceSystem`; a project's `Assets/Items/` overrides them by id; `SkaterAccessoriesTest`). Generic demo: **Showcase** `Items` (round 44) |
| ECS-14 | Seeded RNG | **Showcase** UI (seed and dice) |
| ECS-21 | First-person camera edits reach the Game Viewport | **Showcase** `[Camera] FirstPerson`; **MainScene** `FirstPersonCamera` |
| INP-12, EDT-119 | Input action picker on action reference fields | **Showcase** `[Camera] Cycle` (`actionId`; C cycles the cameras in Play) |
| INP-10 | Input contexts, scripts read actions | **Showcase** `InputLabel` script (`wasActionPressed`) |
| GUI-07, GUI-12, GUI-14, GUI-15, GUI-17, GUI-20 | Widgets, pause menu, window/runtime settings, frame-rate option | **Showcase** UI widget panel; Esc menu in Play and in the exported game |
| GUI-44 | The pause menu, inventory and container screens are scene content (UI > Pause Menu / Inventory Screen / Container Screen); a scene without them has none | **Showcase** top-level `[UI] PauseMenu`, `[UI] InventoryScreen`, `[UI] ContainerScreen` (Esc, B on the items player, F at the chest); every template scene has a `PauseMenu`, Skate's `MainScene` an `InventoryScreen` (`TemplateScreensTest`, `GameScreensTest`) |
| GUI-13 | Map view | **Showcase** minimap and full map |
| AST-34, AST-53 | OSM city generator, bundled MACBA tile with its ODbL attribution | **Showcase** `City` (TLG-42; solid in Play since PHY-49, TLG-43) |
| AST-13..AST-29, AST-35, AST-37, AST-39, AST-49, AST-50 | Asset browser, typed folders, export settings, packing fixes | **Editor** / export |
| EDT-* | Editor features | **Editor**: not scene features; each has its manual steps in `docs/testing/` |

### Known gaps

- Closed gaps, now demoed: driving the vehicle and overlap queries (SCR-12, `Vehicle` area), the scene ragdoll (PHY-43, `Physics` area) and the OSM city colliders (PHY-49, `City` area, TLG-43).
- **Area labels in 3D**: there is no world-space text, so areas are labelled by name and by the overlay legend buttons.
- **CLI sample animation**: the headless CLI cannot load the character's skeleton, so in `skate sample` output the character stays in bind pose; the editor's template project animates.
- **Post-processing in Play**: the `PostFX` overrides are toggled in the editor; there is no Play cycle button like fog and wind.
- **Terrain prefab scatter** (grass is demoed since TLG-48): see the **missing** line above.

## Marble Run (`MarbleRun`)

A marble platformer (TLG-04, rebuilt by TLG-29) generated by `MarbleRunTemplate` (`skate sample marble-run --dir <folder>`).
Open `MarbleRun.skateproject`, scene `MarbleRun`, and press Play. The rules are the Kotlin script `Assets/Scripts/marble.kts` on `GameController`.

Controls (project actions in `Assets/Data/input.actions.json`, rebindable in Key Bindings): `marble.move_x` / `marble.move_y` roll the marble (W A S D or the arrows, the left stick or the D-pad; forward is away from the camera; a half-tilted stick rolls slower), `marble.jump` jumps (Space, gamepad A; only on the ground), `marble.restart` starts again from level 1 (R, gamepad Y).

| Part | Contents |
|------|----------|
| Levels | Three levels side by side, 100 m apart along X, each running from `Start_N` along -Z to the glowing yellow pad `Goal_N`. 1 *Basics*: two gaps to jump and a ramp up to the goal. 2 *Hazards*: a narrow bridge with red `Spikes_2_*` on alternate sides, a red `Crusher_2_1` bar going up and down across it, a gap. 3 *Heights*: three stepping stones climbing over the void, a red `Pusher_3_1` block sliding across the landing, a ramp up to the goal. |
| `Marble` | Dynamic sphere (radius 0.35 m, CCD on). The script sets its ground velocity (6 m/s top speed) and spin, jumps at 4.5 m/s when a box under it touches ground (`ctx.physics.overlapBox`), and moves it back with `ScriptRigidBody.teleport` (SCR-16). |
| `Gem_N_k` | Three spinning cyan cubes per level, collected by rolling through them. |
| `Camera` | Follows the marble from 9 m behind and 4 m above (moved by the script). |
| `Hud` | Level, lives, gems and time (`LevelText`, `LivesText`, `GemsText`, `TimeText`); `BannerText`, `DetailText` and `HintText` for level complete, game over and the win screen; string keys `marble.*` in `Assets/strings.properties`. |
| Sounds | Generated tones: `SfxJump`, `SfxGem`, `SfxLose`, `SfxGoal`, `SfxWin`, `SfxOver`. |

Rules: 3 lives. Falling below 8 m under the courses, or touching spikes, the crusher or the pusher, costs a life and puts the marble back at the level's start; with none left it is game over (R plays again). A goal shows *Level N complete!* for 2 seconds, then the next level starts. The level 3 goal shows *YOU WIN!* with the total time and gems.

The hazards are not solid: touching them costs a life, and the script moves them (crusher up and down every 3 s, pusher ±2.2 m every 4 s). The joints of the old sample are gone: a freely swinging hinge pendulum loses its swing and then blocks the path.

Checked by `MarbleRunPlayTest` (root `:test`): with real Bullet physics and the real `ScriptingSystem`, a keyboard-only bot plays the three levels (about 12 s each), collects all 9 gems without losing a life and reaches the win screen; a second run loses lives by falling and on the spikes, reaches game over and restarts with R; a third rolls, jumps and restarts with the gamepad's stick, A and Y. Both read the template's actions through the engine's action reader.

## Parkour (`Parkour`)

An on-foot parkour sample (TLG-41, ANI-33 §7 i9; TLG-13's parkour demo) built by `ParkourTemplate`: **Parkour** in the New Project wizard, or `skate sample parkour --dir <folder>`. Open `Parkour.skateproject`, scene `Parkour`, and press Play.

The runner uses engine components only: `PlayerController`, `LocomotionComponent`, `TraversalComponent` (vault, auto vault and ledges on), `FootIkComponent`, a dynamic body with a box collider, and Input State source **Local**. `Camera` has a `FollowCameraComponent` on `Runner`. The script `Assets/Scripts/course.kts` on `CourseController` only times the run, shows the hints and puts the runner back at the start.

Controls: W A S D move (camera-relative), Shift run, Space jump / vault / grab / climb, Left Ctrl drop, A / D shimmy while hanging, W climb up, S drop (the engine's character actions, with their gamepad defaults); R or gamepad Y restart (`parkour.restart`, a project action in `Assets/Data/input.actions.json`).

| Station (along -Z) | What to do | Engine feature |
|---|---|---|
| `Vault_1`, `Vault_2` (z -8, -16) | 1 m high, 0.4 m deep boxes across the whole course: run into them (Shift + W) or jump close to them | GPL-55 vault, auto vault at 5 m/s |
| `Stairs_*` (from z -22) | 0.15 m risers up to a landing and down again | GPL-54 foot IK on treads |
| `Climb_Wall` (face at z -32) | 2 m wall, 3 m deep: walk into it, Space to grab, W or Space to climb, walk off the back | GPL-56 grab, hang, climb up |
| `Shimmy_Wall` + `Shimmy_Roof` (face at z -42) | 2 m wall under a low roof (1.2 m above its top) except its last 1.5 m on the +X side: grab, the climb is refused under the roof, shimmy right (D) to the open end, climb there | GPL-56 shimmy, climb refusal NO_ROOM |
| `Goal` (z -52) | glowing yellow pad: stops the clock | script |

HUD: `TimeText`, `BestText`, `HintText` (the hint for the station ahead, then *Finished in ...*); the controls are in the how-to-play panel (TLG-64). String keys `parkour.*` in `Assets/strings.properties`. Falling off the course (below -5 m) or R puts the runner back at the start; the best time stays until the game is closed.

There are no vault, hang or climb clips yet (ANI-33 slice i8): the body moves through each move and the pose stays the idle, walk or run pose. Hands and feet do not reach (the runner has no IK Setup).

Checked by `ParkourTemplateTest` (root `:test`: the scene's runner and camera, and the engine's traversal rules run over the course's exact boxes: both boxes vaulted at a run, the stairs are steps, the climb wall grabbed and climbed, the shimmy wall's climb refused under the roof and allowed after shimmying right) and `ParkourSampleTest` (`tools:cli`: the generated project validates and runs headless; the course script's clock, goal, best time, R, gamepad Y and fall reset).

## Racing (`Racing`)

A car-racing time trial (TLG-57, TLG-13b) built by `RacingTemplate`: **Racing** in the New Project wizard, or `skate sample racing --dir <folder>`. Open `Racing.skateproject`, scene `Racing`, and press Play.

| Part | Contents |
|---|---|
| Circuit | `Ground` (asphalt), a raised grass `Infield`, 1 m walls `Wall_East/West/North/South`, and red 45° blocks `Corner_0..3` that cut the outer corners. The centre line is a 40 x 100 m rectangle (280 m), the track 12 m wide. |
| `Gate_0` .. `Gate_3` | Checkpoints in driving order, anticlockwise from above: `Gate_0` is the start/finish line on the +X straight (white banner, wide white line), then the far end, the -X straight and the near end. Each gate is an empty object on the centre line whose local +Z is the driving direction; its posts, banner and line are children. Moving or turning a gate moves the checkpoint. |
| `Car` | A 1500 kg dynamic box (1.8 x 0.6 x 4 m) with the default `VehicleComponent` (rear-wheel drive, front steering, automatic gearbox); children `Body`, `Cabin`, `Wheel_0..3`. Each wheel has a `VehicleWheelComponent` (PHY-61, TLG-58) for its wheel index, with rest rotation (0, 0, 90) to lay the cylinder on its side. In Play it follows its wheel's suspension, steer angle and spin. The car's root is unscaled, so the spinning wheels are not skewed. |
| `Camera` | `FollowCameraComponent` on `Car`, 8 m behind, swinging back behind the car at once. |
| `RaceController` | `Assets/Scripts/race.kts`. |

Controls (project actions in `Assets/Data/input.actions.json`, rebindable in Key Bindings):
- `racing.drive`: W / S, Up / Down, right / left trigger. Back brakes while the car rolls forward, then reverses.
- `racing.steer`: A / D, Left / Right, left stick.
- `racing.handbrake`: Space, gamepad B. It locks the rear wheels for drifts and hairpins.
- `racing.reset`: R, gamepad Y.

Rules (the script):
- The clock starts at the first crossing of the start line.
- A gate counts only when it is the next one: crossing its line forward, within 6.5 m of its centre. The next gate's banner is yellow.
- Three laps finish the race. The car is then held on the brake. *Finished in ...! Best lap ...*.
- A car on its side or roof for 1.5 s, or below -5 m, is put back on the last gate passed (the start before it).
- Reset restarts the race. The best lap stays until the game is closed.

HUD: `LapText`, `TimeText`, `LastLapText`, `BestText`, `SpeedText` (km/h) and `HintText`; the controls are in the how-to-play panel (TLG-64). The string keys are `racing.*` in `Assets/strings.properties`.

Checked by:
- `RacingTemplateTest` (root `:test`): the gates lie on the centre line and point round the loop; the car, its wheel objects and the camera are set up; every circuit box is static and solid; the input actions. With an autopilot instead of the player, the car drives a whole lap through the gates in order on Bullet and on Jolt, without touching the walls or the infield. On the way its wheel objects spin, the front pair steers into the corners, the rear pair stays straight, and every wheel hangs on its suspension.
- `RacingSampleTest` (`tools:cli`): the generated project validates and runs headless with its script, strings and actions. It also covers the script's drive and hand-brake mapping, gate order, laps, times, best lap, finish, reset, and flip and fall recovery.
- `SampleExportTest` exports it.

## FPS arena (`FpsArena`)

A first-person arena with enemies (TLG-59, TLG-13a) built by `FpsArenaTemplate` on the GPL-74 AI and navigation: **FPS arena** in the New Project wizard (template id `fps`), or `skate sample fps --dir <folder>`. Open `FpsArena.skateproject`, scene `Arena`, and press Play.

| Part | Contents |
|---|---|
| Arena | `Floor`; 4.5 m walls `Wall_North/South/East/West` round a 30 x 30 m floor; cover boxes `Cover_1..5` (1.2 m) and `Crate_1/2` (2 m); a 2.5 m `Platform` against the north wall, reached by `Ramp_West` and `Ramp_East` (22.6°). |
| `Navigation` | A `NavigationComponent` over the 30 x 30 m floor, baked when Play starts (the editor's **Bake** saves it as a `.nav` asset instead). |
| `Player` | No model: a character capsule (1.8 m) with `InputStateComponent` (Local), `PlayerController`, `LocomotionComponent` and `HealthComponent` (100). It carries a `WeaponHolderComponent` (pistol and rifle, fire `fps.fire`, reload `fps.reload`, next `fps.next`, shots from eye height along the look) and an `InventoryComponent` with pistol and rifle rounds as reserve ammo. The engine's `AmmoWidget` and crosshair appear by themselves. |
| `Camera` | `FirstPersonCameraComponent` on `Player` at 1.6 m, with mouse and right-stick look (GPL-73): looking turns the body and aims the gun. |
| `Enemy_<wave>_<n>` | The default humanoid, tinted: red **Rushers** (melee 12 damage, 50 health, run, never flee) and blue **Shooters** (ranged 5 damage, 75 health, keep 12 m, strafe, flee under 25 % health). Each has `AiComponent` (tuning in the component, editable in the inspector), `NavAgentComponent` (Character mode, Input State source AI), a character body, `RagdollComponent` (it goes limp when it dies and is removed 5 s later) and its weapon child. |
| `Holding pen` | A floor 60 m below the arena: waves 2 and 3 wait there, out of sight and hearing. |
| `Hud` | `HealthText`, `ScoreText`, `WaveText`, `EnemiesText`, `TimeText` and `HintText`; keys `fps.*` in `Assets/strings.properties` and `Assets/strings_fr.properties`. |
| `ArenaController` | `Assets/Scripts/arena.kts`. |

Controls: the engine's character actions (move, look, run, jump) and the project actions `fps.fire` (left mouse button, right trigger or RB), `fps.reload` (E, gamepad X), `fps.next` (Q, gamepad LB; `[` goes back) and `fps.restart` (R, gamepad Y), rebindable in Key Bindings. The cursor is captured in Play; Esc gives it back.

Weapons (SMP-38, GPL-90g): `Assets/Data/game.weapons` declares the pistol (semi hitscan), rifle (auto hitscan), shotgun (8 pellets, per-round reload) and grenade launcher (projectile `Assets/Prefabs/Grenade.prefab`, splash); `Assets/Items/ammo.*.item.json` declare their ammo. The player starts with pistol and rifle. `Pickup_*` objects (`WeaponPickupComponent`, respawn 20 s) offer the shotgun (west wall), the launcher (on the platform) and ammo around the arena: walk over one. Everything is written into the project, so no setup is needed.

Rules (the script):
- Waves of 3, 5 and 8 enemies. Wave 1 stands in the arena and is sent at the player after 2 s. When a wave is down, the next is announced, and 4 s later its enemies are put on the spawn points and sent at the player.
- 100 points per enemy, 250 per wave cleared; the clock runs until the end.
- The health HUD follows the player's `HealthComponent` (script facade `ScriptHealth`, SCR-24).
- Clearing the three waves wins: *Arena cleared in ...! Score ...*. The player's death loses: *You fell on wave ...*. Either end stops the clock and the game for good.
- `fps.restart` (R) restarts the arena at any time through `ctx.scene.restart()`, exactly as the pause menu's **Restart**: the scene reloads, so the removed enemies, the player's health and the script's state come back.

Checked by:
- `FpsArenaTemplateTest` (root `:test`): the arena is static and solid and the navigation covers it; the player, gun and camera; every enemy's AI, agent, health, weapon and start (wave 1 on the spawns, the others in the pen); the script's waves and spawns match the template. On Bullet with the engine's systems: the baked navigation climbs a ramp to the platform and goes round cover; wave 1 chases and hurts the player, and the player's gun kills an enemy; with `arena.kts`, clearing a wave brings the next in from the pen onto its spawns, the HUD and score follow, and clearing every wave wins; the health HUD follows the player's health, its death shows the loss for good, and `fps.restart` asks the engine for one restart.
- `TemplateHudStringsTest`: every HUD key has text. `CreateTemplatesTest` and `ProjectManagerCreateTest` create, validate and run it headless; `SampleExportTest` exports it.

## Big Island (`BigIsland`)

A large-world sample (TLG-20, REN-28 task 22) built by `BigIslandTemplate`: **Big Island** in the New Project wizard, or `skate sample big-island --dir <folder>`. Open `BigIsland.skateproject`, scene `BigIsland`, and press Play.

| Part | Contents |
|------|----------|
| `Island` | `BigIslandTemplate.terrain()`: a 4 km procedural island at 2 m spacing, 180 m height scale, `streaming = ON`. Its recipe raises a radial dome with ridged mountains (up to about 180 m) in the middle, a lobed coastline about 1.2 to 1.5 km out, beaches and green lowland between them. Three biomes from a mild climate that cools with height: Meadow and Dry scrub on the lowland (sand below 2.5 m, rock only on slopes over about 32°), Highland above about 50 to 120 m (grass, then rock above 120 m, snow above 150 m). Stamps keep a 250 m coastal plain at 3 to 8 m around the plateau, then flatten the 160 x 120 m plateau 12 m up at (0, 1000) as a terrace above it, whatever the project seed (crates only find flat ground at plateau height on the plateau). `BigIslandTerrainShapeTest` checks the shape over eight seeds and writes maps to `build/bigisland-shape`. |
| `Park_*` | Six prefab library pieces on the plateau: kicker, funbox, grind box, rail, manual pad, quarter pipe. |
| Crates | Each biome has a `breakableCrates<N>` prefab scatter rule (REN-68): about 10 `BreakableCrate` entities (`Assets/Prefabs/BreakableCrate.prefab`, a 1 m wooden cube) on the plateau's level top, at most 16 per rule, spawned as the island streams. The density stays under the cap so that loading a chunk never swaps a crate for another. |
| `Ocean` | `OceanComponent` (REN-39, TLG-52): the sea at level 0 with the **Auto** shore mask, which follows the largest terrain in the scene (the island). Only low ground connected to the open sea is flooded: the coast all round the island is water, while the plateau, the park and any dry basins behind the beaches stay dry. Waves, shoreline foam and buoyancy use the same mask. |
| `Camera` | Default camera 110 m from the plateau on its seaward (+Z) side, 28 m above it, looking at the park with the mountains behind it, far plane 4 km (so the sea and the far coast show), with `FreeFlyCameraComponent` (15 m/s, Shift x4 = 60 m/s). In Play: W/S forward and back, A/D strafe, E/Q up and down, hold the right mouse button and drag to look. |
| `IslandController` | `Assets/Scripts/bigisland.kts`, through project actions in `Assets/Data/input.actions.json`: B or gamepad X (`bigisland.break`) breaks the crate under the crosshair (the nearest `BreakableCrate` within 1.5 m of the camera's view line and 60 m away, `ctx.scene.destroy`), T or gamepad Y (`bigisland.throw`) throws it in a scripted arc that lands on the ground (`ctx.physics.raycast`), F6 or D-pad left (`bigisland.save`) saves and F9 or D-pad right (`bigisland.load`) loads slot `bigisland` (`ctx.saves`). The free-fly camera itself reads the keyboard and mouse only. |
| `Hud` | Crosshair, aim line (`StatusText`) and confirmation line (`MessageText`); the controls are in the how-to-play panel (TLG-64). String keys `bigisland.*` in `Assets/strings.properties`. |
| Scene | Sky HDRI, `Sun`, `ScenePhysicsComponent`; `EnvironmentComponent.streamingStatsOverlay` on (REN-67), so the **Terrain streaming** panel shows in the editor, in Play and in the exported game. |

What to look for: the island streams around the camera. The sea surrounds it and stops at the beaches, with no water over the land. Close ground is detailed, distant ground is the coarser far field, and there are no holes or cracks while flying at full speed (Shift). Broken crates stay gone and thrown crates stay where they landed when you fly 2 km away and back, and across a save (F6) and a load (F9), also after quitting an exported game.

Measured headless (`BigIslandStreamingTest`, 2 km at 60 m/s, chunks built on the worker pool): worst main-thread streaming time 5 to 7 ms; peak 3 MB of the 256 MB CPU budget; at most 71 of the 114 chunks the detail ring allows; after the first second the ground under the camera was always detailed; the queue drains within about 30 frames of stopping. GPU upload and drawing time are not included: the human reads them on the overlay.

`BigIslandOceanTest` builds the island and the sea's shore mask as in Play: the walk from the plateau reaches a coast in each direction, the sea is past it and the land behind it is dry, and the sea covers only ground below level 0.

`BigIslandSampleTest` (`tools:cli`) plays the stateful props round trip on the generated project: break (B), throw (gamepad Y), take (engine call), 2 km away and back, save (F6), a second run from disk, load (F9).

Limits (see `docs/design/TLG-20.md`):

- Scattered crates are children of the terrain, and the physics world only simulates top-level objects, so the crates have no body: the throw is a scripted arc, not a physics throw.
- Scripts cannot take (pick up) a crate: there is no script facade for `ScatterItem.detach()`.
- A throw is recorded when the crate's chunk unloads; a save made before that puts the crate back where it started.
- Save and load in Play and in the exported game need EDT-148 (the editor opens the game's save folder).

## Tetris (`Tetris`)

A scripting, input, audio, UI and multi-scene sample generated by `TetrisProjectBuilder` (`skate sample tetris --dir <folder>`), overhauled by TLG-30.
Open `Tetris.skateproject`, scene `Game`, and press Play. The rules are the Kotlin script `Assets/Scripts/tetris.kts` on `TetrisController`; it moves a pool of glowing `Cell_*` cubes (200 board cells and 4 for the falling piece), `Ghost_*` (where a hard drop lands) and `Next_*` (the next piece). `GameOver` is a second scene with its own script, `gameover.kts`; keep it open too so the game can switch to it (if it is closed, the game stays on its own game-over panel and R still restarts).

Controls (project actions `tetris.*` in `Assets/Data/input.actions.json`, rebindable in Key Bindings; gamepad in brackets): Left/Right move [D-pad left/right] (hold to slide: repeats after 0.16 s), Up or X rotate [A], Z rotate back [B], Down soft drop [D-pad down] (1 point per row), Space hard drop [D-pad up] (2 points per row), P pause [Back; Start opens the pause menu], R restart [Y], also on the game-over scene.

Rules: pieces come from a shuffled bag of all seven; a blocked rotation tries one or two steps aside or one row up (wall and floor kicks); a piece on the ground locks after 0.5 s, and moving or rotating it restarts that wait (up to 15 times). Lines score 100, 300, 500 and 800 times the level; the level rises every 10 lines and the pieces fall faster.

Script API used (TLG-06): `ScriptAudioSource` (`SfxMove`, `SfxRotate`, `SfxLock`, `SfxClear`, `SfxTetris`, `SfxOver`), `ScriptMaterial` (piece colours and glow), `ScriptUiText` (`ScoreText`, `LinesText`, `LevelText`, `BestText`, and the `PausedText` / `GameOverText` / `FinalScoreText` / `RestartText` overlay shown and hidden with `visible`; string keys `tetris.*` in `Assets/strings.properties`), `ScriptInput.isActionDown` / `wasActionPressed`, and `ctx.scene.load("GameOver")`.

What to look for:

- A violet-to-blue backdrop, a cyan and magenta frame, and bright pieces, each type in its own colour (I cyan, O yellow, T purple, S green, Z red, J blue, L orange); locked cells keep it. A dim copy of the falling piece shows where it will land; the next piece is in the panel at the right.
- Score, lines, level and best score at the left; the controls are in the how-to-play panel at the bottom right (TLG-64). Each action has its sound: a tick on move, a chirp on rotate, a blip on lock, a rising tone on a line clear, a longer one for four lines.
- P dims the board and shows PAUSED; nothing falls until P again.
- When the stack reaches the top a low sound plays, the board dims and GAME OVER shows the final score and lines for 3 seconds; then the `GameOver` scene opens; R returns to `Game` and starts a new game.

Automated: `TetrisTemplateTest` (`tools:cli`) plays a whole game from the generated project with keyboard presses only: a simple player rotates and moves each piece and hard-drops it until 20 lines are cleared, then stacks up to game over, waits for the game-over scene and restarts. Other tests cover key repeat, wall kicks, the lock delay, pause, the ghost, and the gamepad's D-pad moving and hard-dropping. Every test reads the template's actions through the engine's action reader.

## Moving and exporting samples (TLG-14)

Samples written by `skate sample` (and the MCP server) store every asset reference relative to the project folder,
as the editor does (AST-09). A sample folder can be moved, and `skate export <project> --out <folder>` produces a
`game.bin` that loads from any folder. The engine assets copied into a sample are read from the repository, so run the
CLI from the repository root (`gradlew :tools:cli:run` does); elsewhere `skate sample` stops with an error instead of
writing a sample with missing files. `SampleExportTest` builds, exports and reopens every sample from its pack alone.
