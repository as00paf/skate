# SMP-68: FPS arena, first working version

Enemies animate and fight, the player holds a visible gun, vaults and climbs, crates shatter, barrels explode, and a
minimap shows the arena.

## Setup

1. **File > New Project > FPS arena** (or `skate sample fps --dir C:\temp`). An older project keeps its old scene.
2. Open the scene `Arena` and press **Play**. Click in the viewport: the mouse looks, Esc gives the cursor back.

## Steps

1. A pistol is in view at the bottom right. Look up, down and round: it stays pointed where you look. Press **Q**: the
   rifle replaces it. Fire: it kicks. Press **E**: it dips while it reloads.
2. Press **R** to restart, then touch nothing. The enemies run at you, punch and shoot; you lose in 10 to 25 seconds and
   the text says how to try again. The gun disappears.
3. Press **R** and fight. Wave 1 can be won by a beginner who only stands and shoots.
4. The enemies run, aim, punch and flinch when hit; a dead one falls limp. The enemy on the platform comes down a ramp.
5. Hold **Shift + W** from the start: you vault the low block in front of you without stopping.
6. Go to the edge of the green platform (2.5 m), walk into it and press **Space**: you grab the edge and climb up.
7. Shoot a wooden crate: it shatters after two or three hits, and its larger pieces break again. Shoot a red and yellow
   barrel: it explodes, hurts who stands near (you too) and sets off barrels and crates close to it.
8. Minimap at the bottom left: the light blue arrow is you, the yellow squares are the pickups. The map moves and
   turns with you, so what is ahead of you is up (GUI-67).
9. Walk over the shotgun by the west wall and the launcher on the platform: each shows its own gun model.
10. Switch the language to French: the instructions say `sauter, franchir, s'agripper`.

With a gamepad (not run by the agent): right trigger fires, LB changes weapon, X reloads, Y restarts.

## Known limits

- The arms and the enemies' gun came later, with ANI-82.
- The rifle model is a bolt-action one, but the weapon is still automatic.
- The enemies are not on the minimap.
- What the player sees and feels on death is GPL-127.

![arena](SMP-68/arena.jpg)
