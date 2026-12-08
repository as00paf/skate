# TLG-54: swimming in the Feature Showcase (GPL-29 t1)

What changed:

- New **Feature Showcase** projects have a **Swim** area: a pad on the near row, left of Surfaces.
- **The basin:** `[Swim] Basin water` lies just past the floor's west edge (left of the Swim pad), 10 × 11 m.
  - It is **3.5 m deep**; the Nature pool has 1.5 m. Its surface is 0.3 m under the floor's top.
  - **North (deep) part:** the floor's edge goes straight down. A swimmer climbs out there.
  - **South part:** `[Swim] Wade-out slope` rises from the bottom to the floor's top, so you can walk out.
- **The swimmer:** `[Surfaces] Skater` swims instead of bailing. Its Player Controller's Water Response is `Swim`, and
  it has a Swim component.
- **The breath meter:** the overlay has one under the title. It shows while the controlled swimmer's breath is below
  full.
- **The legend:** a new **Swim** button. All legend rows are a little shorter, with a slightly smaller font, so the
  legend still clears the minimap.
- Only new showcase projects get these changes.

## Steps

1. Run `.\gradlew.bat run` and use **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
   - Expected: the Outliner has `[Swim] Area`, `[Swim] Basin water`, `[Swim] Wade-out slope`, `[Swim] Climb-out edge`,
     `[Swim] Basin floor` and the three `[Swim]` walls.
   - Expected: the `[Surfaces] Skater`'s Player Controller reads Water Response `Swim`, and it has a **Swim**
     component.
2. Press **Play** and look at the legend (top left).
   - Expected: the last button reads **Swim: left of Surfaces (swim, dive, breath, R / Y recalls the board)**, and the
     whole legend sits above the minimap.
   - Expected: no button text is cut off.
3. Click **Swim**.
   - Expected: the camera flies to the Swim pad. The basin is on its left, past the floor's edge, with the sea around
     it but none inside it.
4. Click **Surfaces** and press **T** to control the skater. Walk west (left) with **WASD**, about 45 m past the Swim
   pad, and step off the floor's edge into the basin's north part.
   - Expected: the skater falls in, splashes and treads water with his head out. He does not bail or respawn.
5. Swim around with **WASD**, and hold **Shift**.
   - Expected: he swims at the surface, faster with Shift.
6. Press **Ctrl**.
   - Expected: he dives. Underwater the view turns pool blue, the sound is muffled, and **WASD** swims where the camera
     looks. **Space** rises and **Ctrl** sinks.
   - Expected: the **Breath** meter appears under the title and drains.
7. Stay under until the meter turns to its warning colour, then rise with **Space**.
   - Expected: back at the surface the meter refills, then hides.
8. Dive again and stay under until the meter is empty.
   - Expected: the skater bails and respawns, with full breath.
9. Swim to the floor's edge along the north part and press **Space**.
   - Expected: he climbs out onto the floor.
10. Get back in, swim to the south part, and walk up the slope.
    - Expected: he stops swimming and walks out onto the floor, without flickering between swimming and walking at the
      waterline.
11. Press **R**, away from the board.
    - Expected: the board appears in the skater's right hand, with a puff of dust at both ends.
12. Walk into the basin with the board in hand.
    - Expected: he swims holding it. Press **R** while swimming: nothing changes, he already holds it.
13. Climb out and press **E**.
    - Expected: he drops the board under his feet and gets on it.
14. Ride into the basin's north part.
    - Expected: he falls off and swims. The board floats where it fell until you press **R**.
15. With a gamepad, repeat step 11 with **Y**.
    - Expected: the same as R.
16. Press **Stop**.
    - Expected: the skater and the board are back at the Surfaces start line.

## Automated

`tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseSwimTest` checks:
  - **The basin:**
    - it is 3.5 m deep and sits at the floor's west edge;
    - its surface is 0.3 m under the floor's top, and it cuts the showcase sea;
    - its floor is at the water's depth;
    - its walls are flush with the floor's top (the side walls stop at the floor's edge);
    - the Swim pad is on the floor beside it, clear of Surfaces.
  - **The climb-out edge:** it is within the skater's climb-out range while treading, and its face goes straight down
    along the whole deep part.
  - **The slope:** it runs from the basin's floor to the floor's top, under the walkable angle.
  - **The swimmer:** the skater swims, with one Swim component.
  - **The breath meter:** it is in the overlay, hidden at the start.
  - **The legend:** the Swim button's EN and FR text names swimming, diving, breath and R / Y, and the map has a Swim
    label.
- `FeatureShowcaseTest` checks:
  - the overlay groups now include the breath label and meter;
  - the legend's 22 rows stay above the minimap at 1080p.
- `FeatureShowcaseSmokeTest.Showcase_Coverage_NewDemosLoadFromTheSavedScene` checks that, after a save and a load, the
  basin keeps its depth, the skater still swims, and the breath meter is there.
