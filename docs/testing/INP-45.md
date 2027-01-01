# INP-45: A pushes with the left foot, X with the right

As in the new skate. (INP-44 had them the other way round). For a regular rider **X** is the normal push and **A** the
mongo one; for a goofy rider it is the reverse.

Both buttons still play the same push until its clips exist (ANI-99), so for now the feet show only in the texts.

You need a gamepad (Xbox names). Create a new project from the **Skate** template: the panel's text is written when the
project is created, so an older project keeps the old line.

1. Press **Play** and read the panel at the bottom right (**H** shows it again).
   - Expected: `A / X   push with the left / right foot (hold)`.
2. Press **Y** to get on. Hold **A**, let go, then hold **X**.
   - Expected: he pushes with both.
3. Stop. Open **Key Bindings**, category **Skate**.
   - Expected: *Push with the Left Foot* is on **A**, *Push with the Right Foot* on **X**.
4. Set the game to French (**Esc**, **Langue**) and read the panel.
   - Expected: `A / X   pousser du pied gauche / droit (maintenir)`.
