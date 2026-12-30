# GPL-97: the skills system in the Feature Showcase

The Feature Showcase has a **Skills** station (Systems zone, in the corner beside Audio). A blue runner goes up and
down a lane. It learns *Quick feet* (faster, 3 ranks), then *Dash* or *Focus*, never both. Everything is in place:
nothing to create.

## Play

1. Create a new project from the **Feature Showcase** template (an older project has no Skills station), open the scene
   `FeatureShowcase` and press **Play**.
2. In the list on the left open **Systems** and click **Skills**.
   - Expected: the camera shows the lane, five grey boxes behind it and a blue tank. A panel opens at the top: level 1,
     0 skill points, move speed x1, mana 10 / 10, and two dim cells, **5** (Dash) and **6** (Focus).
3. Press **0**.
   - Expected: "Nothing to unlock: gain XP, or everything is unlocked."
4. Press **9** six times.
   - Expected: level 4 and 3 skill points.
5. Press **0**.
   - Expected: "Quick feet unlocked, rank 1.", the first box rises and turns gold, the speed is x1.25 and the runner is
     faster.
6. Press **0** again, then **5**.
   - Expected: Dash is unlocked and its cell turns bright. **5** makes the runner shoot forward in orange, the tank
     drops by 4 mana and fills up again slowly, and the cell counts 3 seconds down. **6** does nothing.
7. Press **=**.
   - Expected: the skill tree opens and the runner stops. Focus is grey; click it: "Cannot be combined with a skill you
     already have."
8. Click **Reset this tree**. Click **Quick feet** twice (the first click selects, the second unlocks), then
   **Focus** twice.
   - Expected: 3 points back, then Quick feet is green (1/3), Focus is gold and Dash is grey. 1 point is left.
9. Close the tree with **Esc** and press **6**.
   - Expected: the runner is orange and twice as fast for 5 seconds (x2.5 in the panel), then x1.25 again.
10. Press **-**.
    - Expected: every box is grey and down again, speed x1, 3 skill points.
11. Click **Quests** in the list, then press **F6**, **F7** three times and **F8**. Click **Skills** again.
    - Expected: one more skill point. Finishing the orb hunt pays it.
12. With a gamepad: the **left stick button** opens the tree, **A** unlocks, **B** closes it, and d-pad **left** and
    **right** use Dash and Focus.
13. Pause menu, **Language**, **French**: the panel and the tree are in French.

Skill progress is kept in the save slot, like quests.

## Editor

14. Stop. Open **View > Windows > Project > Skills**.
    - Expected: the tree **Agility** with Quick feet above Dash and Focus, and an arrow to each.
15. In **Hierarchy** select `[Skills] Area` > `[Skills] Runner`.
    - Expected: in **Properties**, the **Skills** component has Dash in slot 1 and Focus in slot 2.

## Without a window

16. `skate test <project>`: `areas/skills` passes. It gives 200 XP, unlocks Quick feet and Dash, and uses Dash from its
    slot.
