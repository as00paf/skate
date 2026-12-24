# SMP-72: the Showcase's instruction line and showcase.ping line can be read

In the Feature Showcase the instruction line under the title is now two lines, so it no longer runs under **Cycle wind**.
The boxes of the `showcase.ping` line and of the co-op line are wider, so neither loses its first letters, in English or
in French.

## Steps

1. Create a new project from the **Feature Showcase** template (an older project keeps the old layout) and open the
   `FeatureShowcase` scene.
2. Set the viewport to 1920x1080 or 16:9 and press **Play**.
3. Under the title, both lines can be read in full: "Press Play, open a zone on the left and click an area to fly
   there." and "Esc for the pause menu. Objects are named [Area]." Neither touches **Cycle wind** or **How to play**.
4. At the top right, under the random seed, the line starts with "Project action showcase.ping". Press **P**: the number
   of presses goes up and the line stays whole.
5. Under **Reroll island**, the line starts with "Co-op:".
6. Do steps 2 to 5 again at 1280x720, and once with the game in French.
