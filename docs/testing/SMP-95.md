# SMP-95: the block game template is called Falling Blocks

The template, its id (`falling-blocks`), project actions (`blocks.*`), save slot, title and texts have a new name. The old name is not
kept as an alias: the old id is refused, and a project made before keeps its own files and still opens.

1. **File > New Project**. Expected: the template **Falling Blocks** is there, with the suggested name `FallingBlocks`. In French it is
   **Blocs en chute**; the folder name stays `FallingBlocks`.
2. Create it and press **Play** with the scene `Menu` active. Expected: the title FALLING BLOCKS on two lines, whole letters, above "A
   Skate engine sample".
3. Press **Enter** and play. Expected: the game is as before. Four rows cleared at once show QUAD! (QUADRUPLE ! in French).
4. Lose a game, then stop and play again. Expected: the best score is still on the menu.
5. `skate create Demo --dir <folder> --template falling-blocks` and `skate sample falling-blocks --dir <folder>` create it;
   `skate create Demo --dir <folder> --template` with the old id fails and lists the templates.
