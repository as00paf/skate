# GUI-64: skill tree screen and skill bar

What is new: two objects a scene can hold, both from **Create > UI** (or `entity.createUi --kind SKILL_TREE` /
`SKILL_BAR`). A scene without them has neither.

| Object | In Play |
|---|---|
| **Skill Tree** | **K** or the left stick button opens the trees of `Assets/Data/game.skills` for the character under control. The game is frozen meanwhile. |
| **Skill Bar** | The slots of the character's **Skills** component, with their keys and cooldowns. A slot is dim when its skill is locked or costs too much. |

In the tree: grey is locked, blue can be unlocked, green is unlocked, gold has its highest rank. The line under the
description says what the next rank costs, or what is missing. Confirming the selected skill unlocks one rank; with
the mouse, the first click selects a skill and the second unlocks it.

There is no Feature Showcase station yet (SMP, GPL-97 slice 97l), so these steps write the skills file by hand.

## Steps

1. **File > New Project > Parkour**, then close the project. In its folder, create `Assets/Data/game.skills`:

```json
{
  "trees": [{ "id": "body", "nameKey": "tree.body" }, { "id": "mind", "nameKey": "tree.mind" }],
  "skills": [
    { "id": "feet", "tree": "body", "nameKey": "skill.feet", "descriptionKey": "skill.feet.text", "column": 1, "maxRank": 3 },
    {
      "id": "dash", "tree": "body", "nameKey": "skill.dash", "descriptionKey": "skill.dash.text", "row": 1,
      "requires": [{ "skill": "feet" }], "excludes": ["focus"],
      "active": { "cooldown": 8, "costStat": "mana", "costAmount": 40 }
    },
    {
      "id": "focus", "tree": "body", "nameKey": "skill.focus", "descriptionKey": "skill.focus.text", "column": 2,
      "row": 1, "requires": [{ "skill": "feet", "rank": 2 }], "active": { "cooldown": 5 }
    },
    { "id": "deep", "tree": "mind", "nameKey": "skill.deep", "descriptionKey": "skill.deep.text", "requiresLevel": 2 }
  ],
  "levels": { "maxLevel": 5, "startingPoints": 4 }
}
```

2. Add to `Assets/strings.properties`:

```
tree.body=Body
tree.mind=Mind
skill.feet=Quick feet
skill.feet.text=Walk and run faster.
skill.dash=Dash
skill.dash.text=Shoot forward.
skill.focus=Focus
skill.focus.text=Everything you do is more precise.
skill.deep=Deep thought
skill.deep.text=Think harder.
```

3. Open the project. In **Hierarchy** select `Runner`. In **Properties**, **+ > Gameplay > Stats** with the line
   `mana=100:0:100`, then **+ > Gameplay > Skills** with the **Slots** `skill.slot1=dash` and `skill.slot2=focus`.
4. Right-click the viewport, **UI > Skill Tree**, then again **UI > Skill Bar**. Press **Ctrl+S**, then **Play**.
   - Expected: four cells at the bottom centre. The first two read Dash and Focus, dim; each cell has its key at the top.
5. **With a gamepad only:** press the **left stick button**.
   - Expected: the tree opens, the game stops, Quick feet has the focus outline. 4 skill points.
6. Press **A**, d-pad **down**, **A**.
   - Expected: Quick feet turns green (1/3), its links light up and Dash turns gold. 2 points left.
7. D-pad **right**.
   - Expected: Focus is grey and the line reads "Cannot be combined with a skill you already have."
8. D-pad **down** to the buttons, then **Reset this tree** and **A**.
   - Expected: 4 points again, everything at rank 0, and the focus is back on a skill.
9. D-pad **up** to the tabs, **Mind**, **A**.
   - Expected: Deep thought, "Needs level 2."
10. Go back to **Body**, unlock Quick feet and Dash again, and press **B**.
    - Expected: the tree closes, the game goes on, and Dash is bright in the bar.
11. Press d-pad **left** (or **1**).
    - Expected: Dash's cell darkens and its name gives way to a countdown from 8. After it, a second use works; a third stays dim (20 mana
      left).
12. Repeat steps 5 to 10 with the mouse, and with the game in French (pause menu, **Language**).
13. Resize the viewport to about 4:3.
    - Expected: the whole tree and the bar stay on screen.

## Run by the agent

- `SkillTreeGamepadTest`: a fake gamepad's real buttons through the default bindings: open, unlock two skills, take a
  rank back, change tree, close.
- `SkillTreeSystemTest`, `SkillBarWidgetTest`: layout at 1920x1080, 1440x1080, 1280x720 and 1024x768; the mouse; each
  line that explains a refusal; the colours.
- `SkillUiFeatureTest`: a headless engine freezes and resumes the game, and the bar shows slots, cooldown and cost.
- In the editor window, on a Parkour project like this one: `GUI-64.jsonl` (step 4) with the actions of
  `GUI-64-pad.jsonl` (steps 5, 6, 10 and 11). The timeline sends actions, not gamepad buttons.

## Not run by the agent

- A real gamepad; steps 7 to 9, 12 (mouse, French) and 13 in the window.
- The keys in the bar's cells in the window: they moved from under the cells to inside them after the run that showed
  the bar being added.
