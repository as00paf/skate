# PHY-94: a ragdoll no longer blocks or pushes its own character

An enemy's ragdoll bones used to stop its own blows and shots, and shove its own body around. Nothing new to set up:
the FPS arena shows it.

1. Create a project from the **FPS arena** template (Physics backend: Bullet). Open the scene `Arena` and press Play.
2. Do not touch the controls. The two red Rushers run at you and punch: the health at the top left drops by 12 per
   blow, and the arena is lost within about 20 s. Before, their blows never landed.
3. Press R, and kill an enemy with the left mouse button. It goes limp, falls on the floor and disappears after 5 s.
4. Stop. In the Hierarchy select `Enemy_1_0` and remove its **Enemy AI** component. Press Play and look at that enemy
   (far right corner): it stays where it stands. Before, it slid about 1 m per second. Stop and undo with Ctrl+Z.
5. Optional: set the Physics backend to Jolt in the Project Settings and repeat steps 1 to 4. Before, Rushers on Jolt
   got stuck after a metre or two.
6. In a **Feature Showcase** project, press Play and look at `[Physics] Ragdoll`: after 2 s it falls into a natural
   heap on the floor, as before.

Known and not part of this task: a dead enemy's body still blocks the way until it disappears (GPL-105, slice 105c).
