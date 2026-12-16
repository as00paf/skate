# GUI-40: How to play panel: toggle placeholder and overlaps (human test)

What changed:

- The `{action:instructions.toggle}` seen in the TLG-96 run-lane screenshot came from the pack's test fixture
  (`createWithShowcase` in `DefaultScenesFixture`): it wrote the Feature Showcase's actions file over the skate
  project's, dropping the toggle. The fixture now merges the showcase's actions into the project's file. New projects
  made in the wizard were never affected (`ProjectCreator` adds the toggle after the template's files).
- The control-hint line at the bottom came from the skate HUD, which GPL-92 deleted; nothing is under the panel now.
- A new guard (`TemplateInstructionsLayoutTest`) checks every template's first scene at 1920x1080, 1920x1200, 1440x1080
  and 2560x1080: no visible widget lies under the panel. It found two more overlaps, now fixed:
  - Feature Showcase: the panel covered the seed and input labels on the right. It is now centred in the gap between
    the area list and the toolbar, at 0.62 scale (that gap is only 542 canvas units wide at 4:3).
  - Big Island at 21:9: the panel reached up to the aim status under the crosshair. It is now drawn at 0.85 scale.

## Steps

1. Create a new project with the **Skate** template, open **MainScene**, press Play. The "How to play" panel (bottom
   right) ends with "H   show or hide these instructions" (gamepad: "RS ..."). No text runs under the panel. Press H:
   the panel hides; H again shows it.
2. Resize the game window to wide (21:9-like) and to 4:3-like: the panel stays on screen and nothing overlaps it.
3. Create a **Feature Showcase** project and press Play: the panel is smaller, at the top centre, between the area list
   and the fog/wind/seed toolbar, and covers neither.
4. Create a **Big Island** project, press Play with a wide window: the panel (bottom right) sits below the crate status
   line under the crosshair.

Run by the agent: the unit tests above, and a GPU capture (temporary probe, deleted) of the skate MainScene of a
skate+showcase project at 1920x1080, 1440x1080 and 2560x1080: the toggle line reads "H   show or hide these
instructions" and nothing is under the panel. `build.sh run game` could not take a screenshot from this branch:
the in-app capture (REN-103) is on `agents/tooling`, not master yet (job 20261215-142800-gameui-d91d wrote no shot).
Steps 1 to 4 in the running editor were not run by the agent.
