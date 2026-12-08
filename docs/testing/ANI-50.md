# ANI-50: foot IK while walking, soft-ground sink (review of GPL-54 and GPL-49)

What changed:

- Foot IK stays on at walking speed. It fades out between 3 and 4 m/s, so walking up and down stairs uses the GPL-54
  lookahead and hip-drop limit. Running (7.5 m/s) still plays the clip as authored.
- A foot counts as swinging only when it moves faster than the body. Before, a planted foot of a walking body could
  look ahead.
- `FootIkComponent.sinkDepth` lowers both feet and the pelvis together, eased in. Nothing sets it in the game yet.
  It works once gameplay sets it from the surface (sand 4 cm, snow 12 cm, mud 8 cm). Mounted riders do not use it.
- The ANI-48 parkour clip characters now stand right of the stairs, in two rows of three, instead of on them.

## Steps

1. Open the **Feature Showcase** and go to the Animation area.
2. Look at the stairs (`[Animation] Stairs step 1..5`).
   - Check: no parkour clip character stands on them.
   - Check: the six `[Animation] Parkour clip: ...` characters stand right of the stairs, in two rows of three.
3. Press Play. Look at `[Animation] Stairs: walking up in place (foot IK lookahead)`.
   - Check: its feet land on the steps, as before.
4. Select the skater, walk it (no run key) up the skatepark stairs (`STAIRS_5` prefab).
   - Check: the feet land on each step instead of going through or floating.
   - Check: the body does not bob down more than about 10 cm.
5. Hold the run key on the same stairs.
   - Check: the feet play the run clip as authored, with no IK pull.

Soft-ground sink is covered by unit tests only, until gameplay sets the depth (GPL follow-up).
