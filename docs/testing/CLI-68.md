# CLI-68: no `.lwjgl/` in the project or game folder

1. In a terminal: `skate create Fresh --dir <an empty folder> --vcs`, then `cd <that folder>/Fresh`.
2. `git add -A` and `git commit -m start` (nothing to commit is fine).
3. `skate run .`: it prints the run's JSON line. `git status` shows a clean tree and the folder has no `.lwjgl/`.
4. `skate export .`, then start the exported game from its folder. No `.lwjgl/` appears beside it.
5. The libraries are in `%APPDATA%\Skate\natives\lwjgl\0` (`1`, `2`... while several Skate programs run at once).

A `.lwjgl/` left by an older version is not deleted: remove it by hand.
