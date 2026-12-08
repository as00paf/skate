# GPL-68: breath and the HUD breath meter (GPL-29 slice g2)

A swimmer (Player Controller › Water Response = Swim, with a Swim component) now holds its breath:

- Breath drains while the **head** is under water (a wave over the head counts) and refills with the head out.
- When it runs out the swimmer bails and respawns, once, whatever its Water Response. Breath is full again after the
  respawn.
- New **Swim** fields: **Breath** (seconds, default 20; 0 = unlimited), **Breath Refill Rate** (seconds regained per
  second, default 5), **Breath Warning** (share, default 0.3). Under **Live State**, **Breath Left** shows the
  percentage. Tooltips in English and French.
- The skate HUD shows a **Breath** bar, top centre under the combo line, for the character you control: it appears
  as soon as breath is below full, turns red below the warning share, and hides once full again. Other characters'
  breath is never shown.
- Games get a `BreathChanged` event (body, share left, warning) to draw their own meter or play sounds.

The meter is part of the HUD the Skate template puts in **MainScene**, so use a project created after this change
(an older project's MainScene has no meter; its breath rules still work).

## Steps

1. Create a **new** project from the Skate game template and open **MainScene**.
2. Add deep water: **GameObject › Water**, Size X and Z 20, Depth 4, **Position Y 2.5**, on flat ground away from
   the ramps.
3. Select the Skater: set **Player Controller › Water Response** to **Swim** and add a **Swim** component
   (Add Component › Gameplay › Swim). Set its **Breath** to 6 to keep the test short.
4. Press **Play**, walk into the water. The skater enters with its head under water.
   - Expected: at once a blue **Breath** bar appears top centre, under the combo line, with the label "Breath", and
     it empties.
5. Before it runs out, hold **Space** to rise until the head is out.
   - Expected: the bar fills back (about 5 s of breath per second) and disappears once full.
6. Dive again (**Ctrl**, or stay under) and let the bar run down.
   - Expected: below 30 % it turns red. At empty the skater bails, then respawns at the spawn point (or where Play
     started) with the bar hidden (breath full).
7. Select the Skater during Play: **Swim › Live State › Breath Left** follows the bar.
8. Set **Breath** to 0 and dive.
   - Expected: no bar, no bail however long it stays under.
9. In the **Feature Showcase**, take control of another character (T) while the skater is under water.
   - Expected: the meter shows only the controlled character's breath (none for a character that is not swimming).
10. Switch the editor and game language to French.
    - Expected: the label reads "Souffle" and the Swim fields are in French.

## Headless checks

- `SwimBreathTest`: drains with the head under, not at the surface; refills at the rate; 0 is unlimited; events at 1 %
  steps, across the warning, at empty and full; a forced bail bails whatever the policy, once.
- `SwimSystemTest`: a swimmer under water runs out, bails and respawns once, with one event per frame, the warning
  event under 30 % and the empty one; breath is full after the respawn and the full event is published.
- `BreathMeterHudTest`: the bar shows, warns and hides for the controlled character only (from the real HUD
  prefab), and hides when control moves away; the label in English and French.
