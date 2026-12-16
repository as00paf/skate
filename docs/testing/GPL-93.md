# GPL-93: skate as a documented engine feature

Skating is documented as a built-in engine feature: a user page (`docs/skating.md`) and a **Skating** help article
(EN/FR) in the Help window. The pause menu's skate options (**Controls: …**, **Input: …**) now appear only over a
scene that has a skater; the saved choice still applies in every scene.

## Steps

1. Start the editor and open **Help** (Help menu, or the **?** of any window). Expected: **Skating** is in the topic
   list, sorted by title (not pinned at the top like Getting started). Switch the editor language to French:
   the topic is **Skate** and reads in French.
2. Open **Getting started** and scroll to **Where to go next**. Expected: a **Skating** link opens the article.
3. Follow the article's first section in a project made from the **Empty** template: Asset Browser > **Prefabs** >
   **Player** > click **Skater**, then **Skateboard**. Press **F5**, walk to the board and press **E**.
   Expected: the skater gets on the board and rides (W pushes, Space ollies).
4. While playing that scene, press **Esc**. Expected: the pause menu shows **Controls: …** and **Input: …** rows.
5. Stop, delete the Skater (and the board), press **F5**, then **Esc**. Expected: no **Controls** or **Input** row;
   **Frame rate** and the other rows are still there.
6. Open **MainScene** of a Skate template project, play, **Esc**. Expected: both skate rows are there, with the scheme
   chosen in step 4.
7. Select a character and open **Properties > Add Component**. Expected: **Skate State**, **Skate Combo** and
   **Skate Trick Input** are in the **Gameplay** group (unchanged, checked by the article).

## Covered headlessly

- `HelpArticleCoverageTest`: `skating.md` exists in EN and FR, parses in the Help window's Markdown subset, its
  links resolve (`FeatureGuides_ExistInEveryLocale`, `EveryArticle_ParsesAndLinksResolve`).
- `HelpWindowModelTest.TopicList_FeatureGuides_SortByTitleAmongTheOthers`: step 1's ordering.
- `SkatingDocTest`: `docs/skating.md` names every skate component, every system `SkateFeature` installs and both
  option ids, and its links resolve.
- `PauseMenuParityTest.WithoutASkater_NeitherHostShowsTheSkateOptions_ButTheSavedSchemeStillApplies` (editor Play
  and exported game, steps 4-5); the other parity tests run with a skater in the scene.
- `HiddenGameOptionsTest`: an option not shown in the scene has no row, is still applied, and appears when the menu
  opens after the scene gained the object it needs.
- `ControlSchemesTest.skateOptions_AreShownOnlyOverASceneWithASkater`: a skater nested anywhere in the tree counts.
- `AddComponentMenuTest` (step 7, unchanged).

Steps 1-7 need the running editor: not run by the agent.
