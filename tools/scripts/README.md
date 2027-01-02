# tools/scripts

Offline generators of committed engine assets, plus the game-jar check. Nothing here runs in the engine, the editor
or the Gradle build: a human or an agent runs a generator by hand when its output must change, and commits the
output. GameEngine.md rule 16 says where Python may live and what a generator's header must say. Each script's
header has the details: purpose, usage line and dependencies.

Run them from the repository root. `python3 -I` keeps the current folder off the import path.

## Asset generators

| Script | Output | Inputs | Needs | Command |
|---|---|---|---|---|
| `foliage_models.py` (AST-65) | `assets/Models/Foliage/*.glb`: two trees with two LODs each and a bush, wind weights in `COLOR_0`, CC0 | none (deterministic) | python3 | `python3 -I tools/scripts/foliage_models.py assets/Models/Foliage` |
| `metal_texture.py` (AST-10) | `assets/Textures/metal.png`: brushed steel, 1024 x 1024, tileable | none (fixed seed) | python3, Pillow | `python3 -I tools/scripts/metal_texture.py assets/Textures/metal.png` |
| `bullet_holes.py` (REN-147) | `engine-runtime/src/main/resources/textures/bullet_holes.png`: bullet hole atlas, 512 x 512 RGBA, four cells | none (fixed seeds) | python3 | `python3 -I tools/scripts/bullet_holes.py engine-runtime/src/main/resources/textures/bullet_holes.png` |
| `neutral_splash.py` (TLG-138) | `assets/Textures/splash_neutral.png`: the default game splash, 1280 x 720, "Made with SKATE" | `assets/Fonts/VictorMono-Regular.ttf` | python3, Pillow | `python3 -I tools/scripts/neutral_splash.py assets/Fonts/VictorMono-Regular.ttf assets/Textures/splash_neutral.png` |
| `screen_overlays.py` (GUI-66) | `assets/Textures/overlay_vignette.png` and `overlay_glow.png`: the damage overlays' images, white with a shaped alpha, 256 x 256 RGBA | none (deterministic) | python3, Pillow | `python3 -I tools/scripts/screen_overlays.py assets/Textures` |
| `tattoo_star.py` (GPL-28) | `assets/Textures/tattoo_star.png`: placeholder tattoo, 256 x 256 RGBA | none | python3, Pillow | `python3 -I tools/scripts/tattoo_star.py assets/Textures/tattoo_star.png` |
| `skate_jacket.py` (GPL-28) | `assets/Models/skate_jacket.glb`: placeholder skinned jacket on James's rig | `assets/Models/james.glb` | python3, `james_headwear.py` next to it | `python3 tools/scripts/skate_jacket.py assets/Models/james.glb assets/Models/skate_jacket.glb` |
| `showcase_cloth.py` (SMP-55) | `src/main/resources/templates/showcase/models/Showcase{Cape,Flag,FlagPole}.glb`: the Feature Showcase's cloth demo, the cape on James's rig | `assets/Models/james.glb` | python3, `skate_jacket.py` next to it | `python3 -I tools/scripts/showcase_cloth.py assets/Models/james.glb src/main/resources/templates/showcase/models` |
| `skate_accessories.py` (GPL-117) | `assets/Models/skate_cap.glb` and `assets/Models/skate_glasses.glb`: the skater's cap and sunglasses, original shapes with no third-party geometry | none | python3 | `python3 -I tools/scripts/skate_accessories.py assets/Models` |
| `james_headwear.py` (GPL-117) | `assets/Models/james.glb`: the model's own cap and headphones moved from `head` into the part `headwear` | the model before the split (`git show 4e4a88296:assets/Models/james.glb`) | python3 | `python3 -I tools/scripts/james_headwear.py james_head.glb assets/Models/james.glb` |
| `james_materials.py` (AST-128, AST-129) | `assets/Models/james.glb`: the second texture atlas back on the cap and shoes, and the cut-out material back on the eyelashes | the model with one material (`git show 84926067d:assets/Models/james.glb`) and `assets/Models/Ch06/textures/Ch06_1002_Diffuse.png` | python3, `james_headwear.py` next to it | `python3 tools/scripts/james_materials.py james_one_atlas.glb assets/Models/Ch06/textures/Ch06_1002_Diffuse.png assets/Models/james.glb` |
| `james_layers.py` (AST-131) | `assets/Models/james.glb`: the trousers stay under the shirt when he moves, and the whole hoodie is the part `torso` | the model before this (`git show df39fa620:assets/Models/james.glb`) | python3, numpy, `james_headwear.py` next to it | `uv run --no-project --with numpy python tools/scripts/james_layers.py james_layers_mixed.glb assets/Models/james.glb`, then `skate_jacket.py` |
| `jimbo.py` (AST-130) | `assets/Models/jimbo.glb`: Jimbo, the default character, a jointed mannequin of our own, and with `jacket` the Showcase's jacket for him; `jimbo_pictures.py` writes the skate batch file that pictures it beside James | `jimbo_rig.json` (bones and rest pose) | Blender 5, `jimbo_kit.py` next to it | `blender --background --factory-startup --python-exit-code 1 --python tools/scripts/jimbo.py -- assets/Models/jimbo.glb` |
| `skate_clips.py` and `skate_clips_*.py` (ANI-91, ANI-99 to ANI-105) | `assets/Animations/Skate/skate_*.skanim` except the old `skate_ollie`: ride, carve, push, mongo, brake, crouch, ollie (`skate_ollie_pop`), kickflip, heelflip, shove-its, the same tricks asked for in the air (`skate_late_*`), landing, air, the grabs (`skate_grab_*`), and the throw-down and step-off for standing, walking and running; original keys, the board as the track `Mount` | `assets/Models/james.glb` | Blender 5.2; without pictures python3 and numpy are enough | `blender --background --factory-startup --python-exit-code 1 --python tools/scripts/skate_clips.py -- [kickflip] [--pictures <folder>]` |
| `skate_clips_overlap.py` (ANI-91) | nothing: says where a shoe or shin (with `--hands` a hand too) goes through the board (deck, trucks, wheels) in finished clips, every 1/120 s, and exits with 1 over 0.5 cm | the `.skanim` files, `assets/Models/james.glb`, `skateboard.obj` | python3, numpy | `uv run --no-project --with numpy python tools/scripts/skate_clips_overlap.py <clip>...` |
| `parkour_clips.py` and `parkour_clips_*.py` (ANI-110 to ANI-113, GPL-171) | `assets/Animations/Parkour/parkour_{jump_back,hop_up,hop_beside_right,hop_beside_left,get_down,get_down_ladder,wall_side_right,wall_side_left,braced_hang,braced_shimmy_right,braced_shimmy_left}.skanim`: original keys, the hands on a given edge (`--edge`, `--spread`); says how far the wrists are off it and how deep the skin goes into the wall | `assets/Models/james.glb`, `jimbo.glb`, the `skate_clips_*.py` files next to it | Blender 5.2; without strips python3 and numpy are enough | `uv run --no-project --with numpy python tools/scripts/parkour_clips.py`, for pictures `blender --background --factory-startup --python-exit-code 1 --python tools/scripts/parkour_clips.py -- --strips <file>.jpg` |
| `quaternius_parkour.py` (ANI-48) | `assets/Animations/Parkour/QuaterniusParkour.glb`: clip subset, Mixamo bone names, root motion in the hips | Quaternius UAL1 and UAL2 "Standard" root-motion GLBs (CC0, not in the repo; THIRD_PARTY_NOTICES.md) | python3 | `python3 -I tools/scripts/quaternius_parkour.py UAL1_Standard_RM.glb UAL2_Standard_RM.glb assets/Animations/Parkour/QuaterniusParkour.glb` |
| `quaternius_combat.py` (ANI-57) | `assets/Animations/Combat/QuaterniusCombat.glb`, built like the parkour file | Quaternius UAL1 "Standard" root-motion GLB (not in the repo) | python3, `quaternius_parkour.py` next to it | `python3 -I tools/scripts/quaternius_combat.py UAL1_Standard_RM.glb assets/Animations/Combat/QuaterniusCombat.glb` |
| `mixamo_parkour.sh` (ANI-51) | `assets/Animations/Parkour/Mixamo/*.skanim` | Mixamo FBX downloads (never committed; file names in `MixamoParkourClips.SPECS`) | bash, the build queue (`tools/herdr/build.sh`) | `tools/scripts/mixamo_parkour.sh [folder, default ~/mixamo/parkour]` |
| `mixamo_swim.sh` (ANI-52) | `assets/Animations/Swim/Mixamo/*.skanim` | Mixamo FBX downloads (never committed; file names in `MixamoSwimClips.SPECS`) | bash, the build queue | `tools/scripts/mixamo_swim.sh [folder, default ~/mixamo/swim]` |
| `surface_overlay_sounds.py` (AUD-34) | `assets/Sounds/Surfaces/puddle/*.wav`, `assets/Sounds/Surfaces/glass_shards/*.wav`: placeholder splash and crunch sets of the zone-only surfaces, mono 22 kHz | none (fixed seeds) | python3 | `python3 -I tools/scripts/surface_overlay_sounds.py assets/Sounds/Surfaces` |
| `tyre_surface_sounds.py` (AUD-35) | `assets/Sounds/Surfaces/<surface>/tyre_01.wav` and `skid_01.wav` for asphalt, concrete, dirt, gravel, grass, sand, snow and water: placeholder vehicle tyre and skid loops, mono 22 kHz | none (fixed seeds) | python3 | `python3 -I tools/scripts/tyre_surface_sounds.py assets/Sounds/Surfaces` |
| `vehicle_engine_sounds.py` (AUD-41) | `assets/Sounds/Vehicles/engine_*.wav`: placeholder engine loops (throttle open at low and high rpm, coast, limiter) and gear change, mono 22 kHz | none (fixed seeds) | python3 | `python3 -I tools/scripts/vehicle_engine_sounds.py assets/Sounds/Vehicles` |
| `music_loop.py` (AST-132) | `assets/Sounds/Music/neon_arcade_nights.ogg`: the bundled song, a song cut into a loop on the beat at a given loudness; prints how the seam measures | the whole song `crashbang4.mp3` (not committed, SHA-256 in `THIRD_PARTY_NOTICES.md`) | Blender 5 | `blender --background --factory-startup --python-exit-code 1 --python tools/scripts/music_loop.py -- crashbang4.mp3 assets/Sounds/Music/neon_arcade_nights.ogg 0.125 2392468 -22 160` |
| `weapon_sounds.py` (AUD-42) | `assets/Sounds/Weapons/*.wav`: placeholder shots (general, shotgun, launcher), dry fire, reload, bullet impacts per material, explosions, and the swing, punch and slam of attacks without a weapon, mono 22 kHz | none (fixed seeds) | python3 | `python3 -I tools/scripts/weapon_sounds.py assets/Sounds/Weapons` |

The scripts without inputs are deterministic. `metal_texture.py` gives the committed bytes with Pillow 12.1.1, and
another Pillow version may encode the PNG differently. To check a generator, run it into a temporary file and `cmp`
the result with the committed asset.

## Audit reports

| Script | Output | Command |
|---|---|---|
| `polyhaven_guns.py` (SMP-68) | `Pistol.glb` and `Rifle.glb` of the FPS arena, from two Poly Haven downloads (CC0): one merged mesh each, barrel along +Z, 512 px textures. Needs Pillow | `python3 -I tools/scripts/polyhaven_guns.py DOWNLOADS src/main/resources/templates/fps/models` |
| `quaternius_guns.py` (SMP-69) | `AssaultRifle.glb`, `Smg.glb` and `Shotgun.glb` of the FPS arena, from the Quaternius *Ultimate Guns Pack* (CC0): barrel along +Z, in metres | `python3 -I tools/scripts/quaternius_guns.py GUNS src/main/resources/templates/fps/models` |
| `cleanup_report.sh` and `cleanup_report_*.py` (QA-50) | `docs/audit/cleanup-candidates.tsv` and the numbers and per-owner tables of `docs/audit/cleanup-report.md`: dead code (detekt, a name cross-reference scan, ProGuard reachability) and duplicate code (PMD CPD). Downloads detekt-cli, PMD and ProGuard into the work folder and runs them with java, never Gradle. Compile first (`tools/herdr/build.sh compile`, and `--module tools:cli` / `--module tools:mcp`) | `tools/scripts/cleanup_report.sh /tmp/qa50` |

## Game-jar check

| Script | What | Command |
|---|---|---|
| `verify-game-jar.sh` (TLG-10) | Builds the game jar the way the editor launch does and checks its contents (natives, shaders, no editor classes) and that an export ships a code change. Runs Gradle directly, so it is for a human's machine, not for herd agents (they use `tools/herdr/build.sh`) | `tools/scripts/verify-game-jar.sh` |
| `verify-game-jar.sh --diff` (TLG-97) | Compares two jars without building: removed and added entries, counts per folder, entries and sizes before and after | `tools/scripts/verify-game-jar.sh --diff BEFORE.jar AFTER.jar` |

Test: `tools/scripts/verify-game-jar.test.sh` (offline, covers `--diff`).

## Generators elsewhere

Fixture generators live next to their fixtures: `android/tools/make_vorbis_fixture.py` (Android Ogg Vorbis decoder
fixture, docs/android.md) and `src/test/resources/audio/make_mp3_fixtures.py` (MP3 test tones, that folder's
README). `.github/workflows/shards/update_durations.py` refreshes the CI shard durations (docs/design/QA-38.md).
