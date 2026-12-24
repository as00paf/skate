# GUI-68: put an unlocked skill into a slot

The skill tree has an **Assign** button. It is enabled when the selected skill is active and unlocked. It shows the
character's slots in place of the buttons, each with its key and the skill it holds. The choice is saved with the skill
progress and replaces the **Slots** lines of the Skills component. A skill is in one slot at a time. When its last rank
is taken back, the slot the player put it in is empty.

A Skill Tree object saved before this change has no Assign button: delete it and create it again.

## Steps

1. Follow steps 1 to 4 of `docs/testing/GUI-64.md` with a new project, so that the scene has the tree and the bar.
   Before you open the project, remove `"SaveLoad"` from `hiddenEntries` in its `game.settings.json` (step 7 needs it).
2. **With a gamepad only:** left stick button, **A**, d-pad **down**, **A**.
   - Expected: Quick feet and Dash are unlocked and Dash is selected. **Assign** is enabled.
3. D-pad **down**, move to **Assign**, **A**.
   - Expected: four slot buttons replace the row: Dash, Focus, empty, empty. The first has the focus. The line above
     reads "Choose a slot for Dash."
4. **B**.
   - Expected: the tree stays open, with the focus on **Assign**.
5. **A**, d-pad **right** twice, **A**, then **B**.
   - Expected: the tree closes. In the bar, the first cell is empty and the third reads Dash.
6. Press **RB** (or **3**).
   - Expected: Dash is used and its cooldown runs in the third cell. D-pad left does nothing.
7. Pause, **Save**, stop, **Play**, pause, **Load**.
   - Expected: Dash is still in the third cell.
8. Open the tree, select Dash, **Take back**, close the tree.
   - Expected: the third cell is empty.
9. Repeat with the mouse, and with the game in French (**Assigner**).

## Run by the agent

- `SkillTreeGamepadTest`: a fake gamepad's real buttons unlock Dash, go back with B, assign it to slot 2, then save and
  load into a new service.
- `SkillTreeSystemTest`: the mouse, the default slot the skill leaves, a slot of the game's own, what ends the choice.
- `SkillServiceTest`: refund and respec empty the slot, also after save and load.

- In the editor window, on a project like this one: `GUI-68-pad.jsonl` as `--input` (steps 2, 3, 5 and 6). The timeline
  sends actions, not gamepad buttons.

## Not run by the agent

- A real gamepad; steps 7 to 9 in the window.
