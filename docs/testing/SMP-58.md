# SMP-58: Replay station in the Feature Showcase

The Feature Showcase has a **Replay** area: throw a ball at boxes, watch it again, or save it as a video from a script
button. New Skate projects have **Include video export** on. Older projects do not change: create new ones.

## 1. Watch a replay

1. **File > New Project > Feature Showcase**, and wait for the scene to open.
2. Press **Play**. In **Demo areas** at the left, click **World**, then **Replay (throw, watch again, save a video)**.
   The camera flies to a blue pad with six stacked boxes and a red ball, and a panel opens at the bottom. Its line counts
   the seconds recorded, up to 20.
3. Click **Throw the ball** (or press the comma key). The ball flies into the boxes and they fall. Click again: the boxes
   are stacked again and the ball is thrown again.
4. Click **Watch the replay**. The Replay screen plays the last 20 seconds. Choose **Back**: the game goes on where it was.
5. Press **Esc**: the pause menu has a **Replay** row too. Press **Esc** again.

## 2. Save a video

1. Click **Throw the ball**, wait two seconds, and click **Save the last 5 s** (or press the period key).
2. The throw plays again slowly while it is filmed. The line shows the stage and the percentage, such as `Filming: 41 %`,
   and a **Cancel** button appears.
3. After some seconds the line says `Saved in your Videos folder:` and the file name. The boxes are as before the export.
4. Open `Videos\<project name>` and play the file: five seconds at normal speed, without the panel and the texts.

## 3. Cancel

1. Click **Save the last 5 s**, then **Cancel** before it ends. The line says `Cancelled: no video was saved.`
   `Videos\<project name>` has no new file, and the game goes on.
2. Click **Close**: the panel goes away. Click **Replay** in the list, then another area: it goes away too.
3. Press **Esc**, change **Language** to French and go back: the area, the panel and its buttons are in French.

## 4. Skate template

1. Create a project from the **Skate** template. In **Project Settings > Replay**, **Include video export** is checked.

## Run by the agent

- `ShowcaseReplayTest`: the station's script saves five seconds with progress, cancels without leaving a file, and reports a
  full disk. `FeatureShowcaseTypingTest`: the buttons in the real scene. `ProjectCreatorTest`: the Skate option.
- `Scenarios/areas/replay.scenario.json`: the ball knocks the top box down; a run without a window refuses the video
  without an error.
- In a real editor window: the area list, the throw, a saved video (150 frames, 1080p), a cancelled one and the Replay
  screen, with the buttons pressed by the keyboard's confirm action.

Not run by the agent: an exported game, French in a window, and listening to the video's sound.

`Scenarios/shots/overview` was taken again, because the new area is in view.
