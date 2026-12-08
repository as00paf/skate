# GPL-43: camera shake and spring arm settings

The **Follow Camera** inspector groups its settings into four sections: **Follow**, **Orbit**, **Spring Arm** and
**Shake**. Each section and field has an EN/FR tooltip, and every number is kept in a sensible range (no negative
radius or decay). The settings of a switched-off option are greyed out:
- **Use Player Presets** off: the preset blend speed;
- **Auto Align Behind** off: the auto-align delay, speed and minimum speed;
- **Spring Arm Collision** off: the probe radius, minimum distance and arm return speed.

The Shake section has a **Test Shake** button and a live **Trauma** readout while playing.

**Min Pitch** set above **Max Pitch** no longer crashes Play: the camera holds at Min Pitch.

The spot camera's settings are on the Skater: **Skate State › Spot Camera** (camera name, spot tag, distances, follow
speed, aim height), with ranges.

## Steps

1. Create a new Skate Game project (MainScene) and select **Camera** in the hierarchy.
   - Expected: **Follow Camera** shows the section titles Follow, Orbit, Spring Arm and Shake, each with a tooltip.
     Every setting appears once.
2. In **Spring Arm**, untick **Spring Arm Collision**.
   - Expected: Probe Radius, Min Distance and Arm Return Speed are greyed out. Tick it again: they are editable.
     Untick **Auto Align Behind** in Orbit, then **Use Player Presets** in Follow: their settings grey out the same
     way.
3. Drag **Probe Radius** below 0 and **Impact Shake Amount** above 1.
   - Expected: they stop at 0 and at 1.
4. In **Shake**, look at **Test Shake** while not playing.
   - Expected: greyed out (shake only runs in Play), with a tooltip saying so.
5. Press **Play** and select **Camera** again. Click **Test Shake**.
   - Expected: the view shakes briefly. **Trauma** jumps to 0.5 (the Impact Shake Amount) and falls back to 0 in
     about half a second. Raise **Shake Max Offset** to 0.5 and click again: a much stronger shake. Set **Shake
     Decay** to 0.2: it lasts several seconds.
6. Still in Play, ride the skater backward into the quarter pipe behind the spawn.
   - Expected: the camera pulls in front of the ramp instead of going through it (spring arm). Untick **Spring Arm
     Collision**: the camera goes through.
7. Stop. Set **Min Pitch** to 40 and **Max Pitch** to 10, then press Play and look up and down with the right stick
   or mouse.
   - Expected: no error. The camera stays at 40°. Stop and put the values back (-20 and 70).
8. Select **Skater**, open **Skate State › Spot Camera**, and set **Min Distance** below 0.
   - Expected: it stops at 0. Camera Name, Spot Tag, Max Distance, Follow Sharpness and Aim Height have EN/FR
     tooltips.

## Not covered here

- **Camera Name** in Spot Camera is still a text field, without the object picker. Nested settings don't get the
  picker yet; that needs an editor change (requested from EDT).
