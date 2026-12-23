# SMP-42: Big Island is the large-world test

The template stays, as the test of terrain streaming, scatter and the ocean (human decision, 2026-12-23). Its how-to-play
panel now says so, and `docs/samples.md` (section Big Island) has the test list. The scene itself did not change.

## Steps

1. **File > New Project**, choose **Big Island**, create it and press **Play** in the `BigIsland` scene.
   - Expected: the *How to play* panel, bottom right, starts with *Test a large world: terrain streaming, scatter and
     ocean*. It hides after 12 seconds; **H** shows it again.
2. Press **Esc**, switch the language to French in the pause menu, and resume.
   - Expected: the line reads *Testez un grand monde : terrain chargé par blocs, dispersion, océan*.
3. Follow tests 1 to 8 of the *Test list* in `docs/samples.md`, section Big Island.
   - Expected: the result in each row's last column.

A project created before this change keeps the old goal line.

## Automated

- `BigIslandTestListTest`: the goal names the three subjects in both languages; over eight seeds, crates lie on the
  plateau and rocks on the way to the mountains, none within 600 m of the park.
- `TemplateInstructionsTest`: the panel's text exists and fits in both languages.

Not run by the agent: the steps in a window. The expected results come from the scene, the code and the headless tests.
