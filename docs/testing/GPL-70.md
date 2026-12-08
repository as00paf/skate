# GPL-70: underwater follow camera (GPL-29 slice g4)

The **Follow Camera** now handles water, for any game:

- **Surface band:** the camera never sits within **Surface Band** (default 0.2 m) of the water's surface. It stays
  above the band while the followed character's head is out of the water (walking, wading, treading, swimming on the
  surface) and below it while the head is under (diving, swimming under water, a dive-in). So the view is never
  half under water. Switching sides happens in one frame, never through the band; otherwise the push eases.
- **Pitch underwater:** while the character swims under water the orbit's pitch range widens to **Underwater Min
  Pitch** / **Underwater Max Pitch** (default -70..70°), to look up to the surface and down to dive. Back at the
  surface the range eases back to Min / Max Pitch, carrying the camera's pitch with it (no jump).
- **Swim pivot:** while the character swims the camera looks at a point **Swim Pivot Height** (default 0.6 m) above
  it instead of Pivot Height, blended at Preset Blend Speed.

These four settings are in a new **Water** section of the Follow Camera inspector, with English and French tooltips.
Surface Band 0 turns the band off. The underwater view itself (fog, the surface seen from below) is unchanged
(REN-39).

## Set-up

1. Create a project from the Skate game template (or open one) and open **MainScene**.
2. Add water: **GameObject › Water**, Size X and Z 20, Depth 4, **Position Y 2.5**, on flat ground away from the
   ramps.
3. Select the Skater: set **Player Controller › Water Response** to **Swim** and add a **Swim** component (Add
   Component › Gameplay).
4. Select the **Camera** object (the third-person camera, with the Follow Camera component): its inspector has a **Water** section with Surface
   Band 0.2, Swim Pivot Height 0.6, Underwater Min Pitch -70, Underwater Max Pitch 70.

## Steps

1. Press **Play**, get off the board if riding (E) and walk into the water until the skater treads water.
   - Expected: the camera drops smoothly to frame the swimmer lower (its head, not above it).
2. Orbit the camera down toward the water with the mouse or right stick, as low as it goes.
   - Expected: the camera stops just above the surface: the screen never shows the waterline cutting across the
     view (half above, half below).
3. Dive (**Ctrl**) and swim under water.
   - Expected: the camera goes under with the skater at once, and stays clearly below the surface. Orbiting up, it
     stops just under the surface, never half out.
4. Under water, look all the way up and all the way down.
   - Expected: the camera turns much further than on land: you can look up at the surface and steeply down.
5. Hold **Space** to rise until the skater treads again.
   - Expected: the camera comes back above the surface at once, and over about a second eases back to the normal
     vertical range (no jump).
6. Swim out of the water and walk away.
   - Expected: the camera eases back to its normal height above the skater.
7. Stop Play, set **Surface Band** to 0 and repeat step 2.
   - Expected: the camera can now dip to the waterline (the half-underwater view can show).
8. Switch the editor language to French: the section reads **Eau**, with Bande de surface, Hauteur du pivot en nage,
   Inclinaison min sous l'eau, Inclinaison max sous l'eau.

## Headless checks

- `FollowCameraWaterTest` (fake water surface): for many pivot heights and pitches the camera never ends in the band,
  above it with the head out and below with the head under; diving and surfacing switch sides without a frame in the
  band; no water, the band at 0 or a camera off the water leaves it as before; the pitch range widens under water and
  eases back, the pitch with it; the pivot eases to the swim height and back.
- `FollowTargetSwimTest`: the camera's target reads swimming, under water and head out from the Swim state (a dive-in
  counts as under), and ignores a disabled Swim component.
- `FollowCameraInspectorTest`: the Water section, every setting ranged.
