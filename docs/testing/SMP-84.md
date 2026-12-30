# SMP-84: Feature Showcase, Game UI station and named Animation characters

Only new Feature Showcase projects get this, except step 6 (engine).

## Steps

1. **File > New Project**, template **Feature Showcase**. Open the `FeatureShowcase` scene and press **Play**.
   - Expected: no blue panel of UI widgets at the bottom right.
2. In the legend open **Rendering** and click **Game UI**.
   - Expected: the camera flies to a post with a screen, and the panel with the text field, list, button, bar and slider opens.
3. Click **Materials**.
   - Expected: the UI panel goes away. The glowing cube is orange, not pink.
4. Open **Characters** and click **Animation**. Press **Page Down** if "How to play" is open.
   - Expected: every character has its name at its feet, and each name can be read.
5. Watch the two characters on the left of the front row ("Root motion: moves it", "Motion warp: lands the step") for 15 s.
   - Expected: each walks about 4 m towards you, then starts again at its name.
6. Open **Systems**, click **Skills** and press **=** twice. Then press **M** twice.
   - Expected: = opens the skill tree and closes it; M opens Settings and closes it.
7. Open **World**, click **Replay** and wait until more than 20 s of play have passed.
   - Expected: "Recorded: 20 s, up to 20 s." The first number stays at 20.
8. Open **Characters**, click **Weapons**, wait until the camera stops and press **T**.
   - Expected: "Pistol" and "12 / 36" stand alone at the bottom right.

## The items to verify in the audit

- **Orange cube that looks pink:** fixed. Its base colour was white, so sunlight added white to the orange glow. The base is now
  nearly black.
- **`Duplicate item id skate.hat`:** fixed. The project's hat was a copy with the id of the engine's hat. It is now `showcase.hat`.
- **Missing keys `shop.price` and `showcase.currency.coins` in the exported game:** explained from the code, not fixed here. Both keys
  are in the tables. `GameMain.runGame` loads the scene, which builds the shop's rows, before it loads the game's strings.
- **`Rigid… does not exist` when a scene closes:** explained from the code, not fixed here. `BulletPhysics3D.remove` removes the same
  body twice; the second call only logs the warning.
- **The editor once did not close within 15 s:** did not happen again in this task's window runs. No cause found.

Seen on the way, not part of this change: the six Quaternius clips (front row, "Climb up 1 m" to "Idle") play folded or upside
down. They did in the audit's pictures too.

## Automated

`FeatureShowcaseTypingTest`: the panel opens with its area and closes with Close or another area; the skill tree closes with the key
that opened it. Scenarios `areas/animation` (900 frames: the walkers stay within 4 m) and `areas/gameui`.

## Pictures

In `SMP-84/`: `game-ui-en.jpg`, `game-ui-fr.jpg`, `animation.jpg`, `materials-cube.jpg`, `replay-20s.jpg`, `skill-tree-open.jpg`,
`skill-tree-closed.jpg`, `weapons-ammo.jpg`.

The baseline of `shots/overview` was re-taken; `baseline-overview.jpg` shows before, after and the difference (1062 pixels): the
Animation characters and their larger floor, the cube and the new station.
