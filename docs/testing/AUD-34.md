# AUD-34: surface zones (puddles, glass, replace)

Branch: `agents/audio`. A new **Surface Zone** component changes the sound of the ground inside a volume, without
touching the mesh or terrain under it. It covers footsteps, landings, and the board's roll, slide and grind loops.

- **Layer** (the default) plays the zone's surface **on top of** the ground's: an asphalt step plus a splash.
- **Replace** plays the zone's surface **instead of** the ground's: gravel steps on an asphalt road.
- The volume is a **Box** (half-size = the object's scale, like the engine cube) or a **Sphere** (radius = the
  largest scale). **Falloff** (metres) fades the zone in from its sides, so a rolling board cross-fades at the rim.
  **Priority** decides between overlapping zones of the same mode.
- Two new zone-only surfaces with placeholder sounds: `puddle` (splashes) and `glass_shards` (crunches), in
  `assets/Sounds/Surfaces/puddle` and `glass_shards` (made by `tools/scripts/surface_overlay_sounds.py`). A zone can
  also name any built-in or project surface.
- It is sound only: grip and friction still come from the ground.

The sounds are placeholders. They tell the surfaces apart but are not final.

## A. Automated check

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.showcase.FeatureShowcaseSurfaceZoneAudioTest"`
   Expected: exit 0. The test takes the Feature Showcase's asphalt strip, its three zones and `[Surfaces] Skater` onto
   real Bullet physics, with the ground probe and the audio system on a fake audio device and the shipped WAVs. The
   skater walks through the puddle: every asphalt step also plays a puddle splash. Then it walks through the gravel
   zone: gravel steps, and no asphalt step.

## B. Feature Showcase, editor Play (speakers on)

The demo is in the **Feature Showcase** scene, **Surfaces** area. A dark `[Surfaces] Asphalt strip` crosses the
skater's path between the start line and the six surface lanes. On it, from left to right as seen from the start
line:

- `[Surfaces] Glass shards zone (Layer)` (pale, translucent patch),
- `[Surfaces] Puddle zone (Layer)` (blue patch, straight ahead of the skater),
- `[Surfaces] Gravel zone (Replace)` (beige patch).

Each patch you see is the zone's `... decal` object. The zone itself is the object without "decal" in its name.

2. Open the Feature Showcase scene, turn your speakers on and press **Play**. Click **Surfaces** in the overlay legend
   to fly there. Press **T** to take control of `[Surfaces] Skater`, then **C** twice to reach `[Surfaces] Camera`,
   which follows it.
3. Walk forward with **W**, around the skateboard, onto the dark strip outside the patches.
   - Expected: plain asphalt footsteps.
4. Walk across the blue puddle patch.
   - Expected: every step is the asphalt step **plus** a splash. Leaving the patch, the splashes stop and the plain
     asphalt steps continue.
5. Walk across the pale glass patch.
   - Expected: every step is the asphalt step plus a bright crunch.
6. Walk across the beige gravel patch.
   - Expected: gravel steps (duller, grittier) **instead of** the asphalt steps. Off the patch, the asphalt steps come
     back.
7. Go back to the start line, get on the board (**E**) and push straight across the puddle.
   - Expected: the asphalt rolling sound keeps going, with a wet swish on top while the wheels are in the puddle. The
     swish fades in and out at the patch's edge instead of cutting.
8. Select `[Surfaces] Puddle zone (Layer)` in the Hierarchy and look at its **Surface Zone** inspector.
   - Expected: fields **Surface** (`puddle`), **Mode** (Layer), **Shape** (Box), **Falloff** (0.2), **Priority** (0),
     each with a tooltip. With the editor in French: **Surface**, **Mode** (Superposer), **Forme** (Boîte),
     **Atténuation**, **Priorité**.
9. Still in Play, set its **Mode** to Replace and walk across the puddle again.
   - Expected: splashes only, no asphalt step.
10. Press **Stop**.
    - Expected: every surface sound stops.

Not run by the agent: listening to the sound and walking the skater by hand (part B needs speakers and a human at the
controls). The agent ran part A, which plays the showcase objects through the real physics and audio systems on a fake
audio device.
