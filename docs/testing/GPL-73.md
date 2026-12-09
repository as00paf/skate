# GPL-73: first-person mouse/stick look and aimed shots

The **First-Person Camera** now has mouse and right-stick look, in any game:

- **Pitch:** moving the mouse (or right stick) up and down tilts the view up and down, between **Look Up Limit**
  (default -80°) and **Look Down Limit** (default 80°). It starts at **Pitch**.
- **Turning:** moving it left and right turns the character's body while it walks, at once, and walking strafes:
  **A/D** step sideways while the body keeps facing where you look. While riding, swimming or climbing, the look only
  tilts the view, and the view follows the body's heading as before.
- **Aimed shots:** a ranged attack (Attack, Kind **Ranged**) of the character fires along the look: up, down or level.
  Melee and area attacks are unchanged.
- New fields on the component, with English and French tooltips: **Mouse Look** (on by default; off gives the old
  fixed camera), **Look Sensitivity**, **Invert Look Y**, **Look Up Limit (deg)**, **Look Down Limit (deg)**.

The look only works while the first-person camera is the active camera of a running Play. Mouse look needs the cursor
captured in the Game Viewport, as for the follow camera's orbit.

## Steps (MainScene)

1. Create a project from the Skate game template (or open one) and open **MainScene**. Select **FirstPersonCamera**.
   - Expected: its First-Person Camera has **Mouse Look** ticked, **Look Sensitivity** 1, **Invert Look Y** unticked,
     **Look Up Limit** -80 and **Look Down Limit** 80. Every field has a tooltip.
2. Press **Play**. Get off the board if riding (**E**). Press **C** until the view is first person.
3. Move the mouse up and down (or the right stick).
   - Expected: the view tilts up and down and stops at the limits (almost straight up, almost straight down).
4. Move the mouse left and right.
   - Expected: the view turns at once, and the skater's body turns with it.
5. Hold **W**, then **A** or **D**.
   - Expected: W walks where you look; A and D step sideways without turning the body (strafe).
6. Get on the board (**E**) and ride.
   - Expected: the mouse still tilts the view up and down. Turning follows the board, not the mouse.
7. Stop Play. Untick **Mouse Look** and Play again in first person.
   - Expected: the mouse no longer moves the view. The camera keeps **Pitch** and follows the body, as before GPL-73.
8. Tick **Invert Look Y**, set **Look Down Limit** to 30 and Play again in first person.
   - Expected: moving the mouse up looks down, and looking down stops at about 30°.
9. Switch the editor language to French. The fields read **Visée à la souris**, **Sensibilité de la visée**,
   **Inverser la visée verticale**, **Limite vers le haut (deg)** and **Limite vers le bas (deg)**.

## Steps (aimed shot, Feature Showcase)

The Feature Showcase's Walker already has a ranged shot on **H** and a sparring crate 0.9 m beside it. Only the
first-person camera's target needs to change. The FPS firing range itself is TLG-13a.

1. Open **FeatureShowcase**. Select **[Camera] FirstPerson** and set its **Target** to
   **[Gameplay] Walker (engine components only)**.
2. Press **Play**. Go to the **Animation** area (Focus button) and press **T** to take control of the Walker. Press
   **C** until the view is first person (one or two presses).
3. Turn to face **[Combat] Sparring crate (G, H, V as the Walker)** and look level. Press **H**.
   - Expected: the crate is hit (it loses health and breaks after a few shots).
4. Look up steeply (about 45° or more) at the crate and press **H** a few times.
   - Expected: the shots pass over the crate and it is not hit.
5. Stop Play and set the camera's **Target** back to **[Animation] Character** (or close the scene without saving).

## Headless checks

- `FirstPersonCameraLookTest` (the rig): look Y pitches the camera (down for positive, up for negative), starting at
  Pitch; the pitch never leaves the limits however far the look goes; sensitivity scales it and Invert flips it; look
  X while walking turns the heading right and the view takes it at once; not walking, the heading stays the body's
  while the look still pitches; with Mouse Look off the camera keeps Pitch and follows the body.
- `FirstPersonAimTest` (CameraCycleSystem): the active camera's look pitches it within its limits and sets the
  player's aim pitch; look X while walking sets the aim heading; riding, only the pitch; an inactive camera or Mouse
  Look off leaves no aim.
- `LocomotionStepTest.Locomotion_AnAim_FacesTheBodyAtOnce_MovingOrNot`: an aim heading faces the body at once,
  standing or strafing.
- `CombatSystemTest.AShot_FollowsTheAimPitch_AMeleeSwingStaysLevel`: with no aim a shot is level and passes over a
  low target; aimed 45° down it hits it; a negative pitch aims up; a melee swing stays level.
