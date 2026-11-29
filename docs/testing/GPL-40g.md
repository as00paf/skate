# GPL-40g (ANI-34): foot IK in the inspector (human test)

Foot IK is now its own **FootIkComponent** on the Skater. It plants the feet on uneven ground while the skater stands
or moves slowly, and fades out while walking, so the walk plays as authored. **Use a new project** (or delete and
respawn the Skater): a Skater saved before this change has no FootIkComponent.

## MainScene (skate)

1. Select the **Skater**: a **FootIkComponent**, enabled, with Weight, Ramp Time, Active Below Speed, Speed Fade,
   Only Grounded, Not While Mounted, Legs, Probe Up/Down, Max Reach, Pelvis Bone, Hip Drop, Smoothing and Debug View.
2. Press Play and walk around, slowly and fast: the walk looks like the clip (no feet pinned under the hips, no
   shuffling). Compare with the component's enabled toggle off: walking looks the same.
3. Stand still with one foot on the **ledge** edge or another raised object: that foot rests on it, the other on the
   floor, the hips go down a little. Toggle the component off: the foot floats or sinks as in the clip.
4. Turn on **Debug View** while playing: grey probe lines under the feet, green crosses on the ground (red when none),
   yellow targets, white legs and a blue line for the pelvis drop.
5. Under **Runtime**: Applied Weight 1 standing, 0 walking; Targets "Holding still" while walking; each Leg lists
   `LeftUpLeg > LeftLeg > LeftFoot` (and right) with its ground offset in cm.
6. Live tuning while playing: Weight 0.5 (feet half way), Hip Drop 0 (hips stay up), Active Below Speed 3 (IK stays
   on while walking slowly), remove a leg in **Legs** (that foot follows the clip again).
7. Get on the board: foot IK is off (Applied Weight 0); the board places the feet. Get off: it comes back.
8. Save and reload the scene: tuned values come back.
