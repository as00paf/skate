# GUI-66: damage flash, low-health vignette, white-out, map markers that follow objects

| What | When it shows | When it is gone |
|---|---|---|
| Damage flash: a red glow on the screen edges facing the attacker (every edge when the origin is unknown) | The character you control loses health | 0.7 s after the hit |
| Vignette: dark red corners, stronger the lower the health | Its health is under 35 % | 0.5 s after it is healed |
| White-out, over the HUD and under menus | `ScreenOverlaySystem.whiteOut(strength, seconds)` | After `seconds`; it holds for the first 40 %, then fades |
| Map marker with **Follows** set to an object | The object is in the scene, enabled and inside the shown area | The object is disabled or removed |

No scene set-up is needed for the overlays: they work for any controlled character with a Health component, and are
never saved. A canvas of your own tagged `DamageOverlay` or `WhiteOutOverlay` replaces the default one.

## Steps

Create a **new** project from the **Feature Showcase** template (an older one lacks the map markers).

1. Select the `Walker` of the Animation area in the hierarchy. In its **Health** component set **Current** to `80` (of
   200). Press **Play**, go to the Walker and press **T** to take control of it.
   - Expected: no red on the screen.
2. Walk east into the AI pad until the blue guard shoots at you.
   - Expected: each shot that hits makes a short red glow on the side the guard is on, gone in under a second. Turn the
     camera so the guard is on your left, right, then behind you (bottom edge): the glow is on that side.
3. Let the guard hit you until the Walker is under 70 health (six hits of 2 damage).
   - Expected: the corners turn dark red and stay so between hits.
4. Press the **Map** button, bottom left.
   - Expected: a blue, a red and a green dot in the AI area for the guard, the Rusher and the follower. Close the map,
     let them move and open it again: the dots have moved. The minimap shows the same dots when the area is in view.
5. Close the map and hit the guard until it dies (**G** for melee, **H** for ranged).
   - Expected: its body is removed after 5 s, and then its blue dot is gone from the map.
6. **Stop**.
   - Expected: no red is left on the screen, and the hierarchy has no `DamageOverlay`.
7. Select any map marker, for example `Marker [AI] Rusher (in its pen)` under `[UI] Minimap`.
   - Expected: the inspector has a **Follows** field with the object picker and a tooltip.

The white-out has no trigger in a game yet: the flash bang of GPL-105 (slice 105i) will call it.

## Run by the agent

- `ScreenOverlaysTest`, `UiMapTest`, `HealthSystemTest`: each overlay shows on its event and is gone after its time; the
  side of the glow, also after a camera turn; a marker follows a moving object and hides when it is disabled or removed.
- Run lane, an FPS arena in Play with two test turrets, an added minimap and a temporary call of `whiteOut` (none of it
  committed): the glow on the attacker's side, the vignette at 24 and 12 health, the white-out at full strength, fading
  and gone, and the markers moving with the enemies, hidden while these are disabled.

## Not run by the agent

The steps above in the window, and an exported game.
