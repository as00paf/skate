# SMP-98: Music and Effects in the Feature Showcase settings

## Steps

Create a new project from the **Feature Showcase** template, open the `FeatureShowcase` scene and press **Play**. Click in the
game view.

1. In the legend click **Audio**: the song plays. Press **M**. Expected: **Music** and **Effects** sliders under **Volume**, at 100%.
2. Press **Down**, then **Left** several times. Expected: only the Music value goes down, and the song gets quieter.
3. Press **Down**, hold **Left** until Effects is 0%, and press **Escape**. Press **T** to take control of `[Audio] Walker` and hold
   **W**. Expected: no footsteps, and the song still plays.
4. Press **Stop**, then **Play**, then **M**. Expected: both values are as you left them. Set them back to 100%.
5. Gamepad: open the screen with **M**, then use the D-pad: up and down choose a slider, left and right change it, **B** closes.
6. Exported game: export, start it, change both, close it and start it again. Expected: both values are kept.
7. French (add it in **Project Settings > Languages**, then **Esc > Language**). Expected: **Musique** and **Effets**.

## Run by the agent (2027-01-02)

- `FeatureShowcaseTypingTest`: keys change each row alone, and the next Play keeps both.
- Exported game in a window: a simulated D-pad set Music to 85% and Effects to 90%; the next start showed the same values, in
  English and in French.
- Not run: a real gamepad, and what is heard.
