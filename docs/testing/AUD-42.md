# AUD-42: weapon, impact and explosion sounds

Weapons are heard: the shot, the click of an empty magazine, the reload, the bullet's impact on wood, metal, stone,
glass, soft ground or a character, and explosions (launcher shells and exploding props). The sounds are generated
placeholders (`tools/scripts/weapon_sounds.py`), to be replaced by a recorded pack. A weapon can name its own files.

## A. Automated check

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.WeaponAudioTest" --tests "com.pafoid.skate.engine.ecs.systems.AudioWeaponSoundsTest" --tests "com.pafoid.skate.templates.showcase.FeatureShowcaseWeaponSoundsTest"`

Expected: exit 0. Each event starts its set at its point, and 10 shots per second for 3 seconds never use more than 3
shot and 6 impact voices, while every shot is heard.

## B. Feature Showcase (speakers or headphones on)

Create a **new** project from the **Feature Showcase** template and open the **FeatureShowcase** scene. Press **Play**.
In the legend at the top left, open **Characters** and click **Weapons**, then press **T** to take control of
`[Weapons] Player`. Left click fires, **R** reloads, **]** switches weapon.

1. Fire the pistol at the nearest wooden crate.
   - Expected: a sharp shot and a short wooden knock from the crate. On the second shot the crate breaks with a
     wood-breaking sound.
2. Fire at the grey wall at the end of the lane, then at the red barrel in front of it.
   - Expected: a dry stone crack from the wall, a metallic ring from the barrel. When the barrel goes off you hear a
     deep explosion from its side.
3. Press **R**. Expected: a click when the reload starts and a louder clack when it ends.
4. Fire until the pistol has no ammo left at all, then click once more.
   - Expected: a small click per press.
5. Walk over the pickups on the right of the start and press **]** to try each weapon.
   - Rifle: hold the left button (10 shots per second). Every shot is heard; nothing stutters or drops out.
   - Shotgun: a deeper shot. Reload it after a few shots: one click per shell, then a clack.
   - Launcher: a hollow thump, then an explosion where the shell lands, quieter when it is far.
6. Press **Stop** during a burst: every sound stops at once.

## C. A weapon with its own sounds

1. In the same project, open **View > Windows > Project > Weapons** and open `pistol`. Under **Sounds**, type
   `engine:Sounds/Weapons/explosion_01.wav` in **Shot sound** and `none` in **Impact sound**, pressing Tab after each.
2. Press **Play** and fire the pistol. Expected: the shot is an explosion and the impact is silent.
3. Stop, empty both fields and play again. Expected: the built-in sounds are back.

The sounds are heard from the eyes of the player you control: a listener on the showcase's overview camera now counts
only while that camera is the active one.
