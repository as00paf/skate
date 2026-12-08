# GPL-62: Take control

A new **Take Control** component (Gameplay category) lets you take control of a character in Play, and give it back:

- **Taking control** sets the character's Input State **Source** to **Local** (WASD drives it), makes its follow
  camera the active camera (snapped behind it), and holds every Free Fly camera still, so WASD no longer flies the
  view.
- **Giving control back** restores the source the character had (None in the showcase), the camera that was active
  before, and the Free Fly cameras.
- Three ways to toggle it: the component's **Action** (default **T**), a UI **Button** named on the component, or a
  script (`take()`, `release()`, `toggle()` on the component).
- When several characters share the action, T gives back the one you control, or else takes the one **nearest the
  active camera**. Only one character is controlled at a time: taking one gives the other back.
- **Follow Camera** names the camera to use. When it is empty, the first camera whose Follow Camera targets the
  character is used. With no camera, you still get control and the view stays where it is.
- Stop gives control back.

Fields: **Follow Camera**, **Action**, **Button**, each with EN/FR tooltips.

**FeatureShowcase**:
- **[Gameplay] Walker (engine components only)** has a Take Control component.
- A new **[Gameplay] Walker camera** follows the Walker.
- **[Surfaces] Skater** has one too, using **[Surfaces] Camera**.

## Steps (Feature Showcase)

1. Open **FeatureShowcase** and select **[Gameplay] Walker (engine components only)**.
   - Expected: it has a **Take Control** component. **Follow Camera** is `[Gameplay] Walker camera` and **Action** is
     `character.take_control`. Every field has a tooltip.
2. Press **Play**. Go to the **Animation** area (Focus button) so that the Walker is the character closest to the view.
   Press **T**.
   - Expected: the view jumps behind the Walker. **W/A/S/D** walk it, **Shift** runs and **Space** jumps. The camera
     follows it and no longer flies. Select the Walker: its Input State **Source** reads **Local**.
3. Press **T** again.
   - Expected: the view is back where the free camera was. WASD flies the camera again. The Walker stops, and its
     Source reads **None**.
4. Go to the **Surfaces** area (Focus button), near the skater at the start line, and press **T**.
   - Expected: the view switches to the **[Surfaces] Camera** behind the skater, and WASD drives the skater (E mounts
     the board, as before). T again gives the free camera back.
5. Take control of the Walker again (step 2), then press **Stop**.
   - Expected: everything is as it was before Play: the main camera is active, and the Walker's Source is **None**.

## Not covered here

- MainScene: its skater is always under Local control and has no Take Control component.
- The camera cycle (C) still works. Cycling cameras while you control a character only changes the view. T gives back
  the camera that was active before you took control.
- Projects created before this task keep their Walker without the component (rule 8). Add **Take Control** to a
  character by hand to get the toggle.
