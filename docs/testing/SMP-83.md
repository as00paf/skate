# SMP-83, SMP-85: Feature Showcase texts

Only new Feature Showcase projects get this. Do the steps once in English, then once in French (**Project Settings**,
game language).

## Steps

1. **File > New Project**, template **Feature Showcase**. Open the `FeatureShowcase` scene and press **Play**.
2. In the legend open **Systems** and click **Achievements**.
   - Expected: the "How to play" panel goes away at once. The sign at the front of the pad reads "; : take a star" and
     "' : open the trophy case". The panel says "Collect 3 stars: 0 / 3".
3. Press **Page Down**.
   - Expected: "How to play" comes back and the Achievements panel closes. Page Down again hides it.
4. Click **Quests**.
   - Expected: "No active quest" stands under the "Co-op" line, clear of every button. Press **F6**: the tracker lists
     the orb hunt there.
5. Click **Currency**, **Stats**, **Co-op**, **Ratios** and **Online** in turn.
   - Expected: each sign has its words, whole and inside the board.
6. Click **Skills**, then press **=**.
   - Expected: the text of Quick feet ends with "+25%." (one percent sign).
7. Close the tree. Click **Map** (bottom left).
   - Expected: 34 whole names, each under its square, none over another, and nothing of the area list or the title behind them. **Close**.
8. Open **Characters**, click **Weapons**, wait until the camera stops and press **T**.
   - Expected: "Pistol" and "12 / 36" stand alone at the bottom right (SMP-84 moved the blue UI sample to its own station).
9. Stop. Open **Window > Achievements**, change the goal of the stars from 3 to 5, save and press **Play**. Click
   **Achievements**.
   - Expected: the panel says "/ 5".

## Automated

`FeatureShowcaseTypingTest`: the panel's goals come from `game.achievements`, the instructions and a station's panel show
one at a time, the signs name the bound keys. `FeatureShowcaseSmokeTest`: no map name covers a pad or another name, in
English and French.

## Pictures

In `SMP-83/`: `stations-en.jpg`, `stations-fr.jpg`, `weapons-skills.jpg`, `coop-ratios-online.jpg`, `map-en.jpg`, `map-fr.jpg`.

Two shot baselines were re-taken; `baseline-overview.jpg` and `baseline-surfaces.jpg` show before, after and the
difference. Compared with a build of landing without this change:

- `shots/overview` (391 pixels): 199 are the signs. The rest was in landing already, under the limit: mostly the
  effects on the Particles pad.
- `shots/surfaces` (515 pixels): 358 are the distant signs. The other 157 were in landing already: a yellow shape
  behind the skater's head is gone.
