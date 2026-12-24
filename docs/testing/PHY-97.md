# PHY-97: the Racing camera at speed, and its Camera page

1. Create a new project from the **Racing** template (an older project keeps its old camera) and open the scene
   `Racing`. Select `Camera`: under **Follow Camera**, **Max Trail** is 0.5, **Speed FOV** 13 and **Look Ahead** 0.6.
2. Press **Play** and hold W down the straight. The car keeps its size on screen and the view widens a little. The full
   13 degrees come at about 200 km/h, which the straights are too short for.
3. Brake, then hold D in the corner. The view turns into the corner and the car moves a little to the outside.
4. Press Esc. The pause menu has a **Camera** row. Open it: **Camera distance**, **Camera height** and **Field of
   view**. There is no **Invert camera**, because Racing's camera takes no look input.
5. Set **Field of view** to 75: the view behind the menu widens at once. Press Esc twice and drive on: it stays.
6. Open the Camera page again and choose **Reset to defaults**: the first view is back.

To watch steps 2 to 5 without driving: `tools/herdr/build.sh run editor --project <project> --play
--input docs/testing/PHY-97.jsonl --seconds 50 --video` (the car sets off after about 23 s and ends against the wall).

Checked by the agent in a window, up to 65 km/h: steps 2 to 5. `RacingCameraTest` covers 200 km/h and a 1 g corner.
