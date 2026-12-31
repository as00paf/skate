# ANI-95 test steps (parkour poses that left the body)

Five moves of the Parkour runner are repaired: the roll, the top of the wall run, the slide, the side wall run and the
arm in the vault. No clip had to be made from scratch.

![Before and after: roll, wall run, slide, side wall run, vault](ANI-95/strips.jpg)

## Try it

1. Create a **new** project from the **Parkour** template, open its `Parkour` scene and press **Play**.
   The sign at each obstacle names its keys.
2. **Roll:** climb the ladder, then run off the far edge of its platform.
   - Check: he goes over his shoulder, comes up running and stays in the middle of the picture. He never shoots ahead of
     the camera and back.
3. **Wall run:** run at the red wall and press Space 1.2 to 3 m before it.
   - Check: at the top he crouches with his shoes on the wall, not in the air above it.
4. **Slide:** run at the purple bar and press Ctrl about 1.5 m before it.
   - Check: he sits down into the slide over his feet. His leg does not go deep into the floor, and his head goes under
     the bar.
5. **Side wall run:** run at the side wall and jump beside it, over the pit, and stay on the wall to the end. Turn round
   and run back the same way, so the wall is on his other side.
   - Check: he opens his arms to jump off and they stay open. He does not start the run on the wall a second time.
6. **Vault:** run into the orange box.
   - Check: as he turns over the box his left arm stays folded at his chest. It does not swing out.

Still there, and not part of this task: the vault is in a hurry (GPL-156) and his head whips round after a vault or a
climb (task 10 of `docs/design/ANI-90.md`).

## Measured

On James, at 60 frames a second, in the runs of `ParkourFlowTest`.

| Fault | Before | Target | After |
|---|---|---|---|
| Roll: hips off the body | 2.5 m, back in one frame | 5 cm | 1 cm |
| Wall run: lowest toe over the top | 43 to 48 cm | 5 cm | 1 to 4 cm |
| Side wall run: largest pop | 107 cm | 15 cm | 10 cm, both sides |
| Slide: deepest toe in the floor | 25 cm | 3 cm | **7 cm** |
| Vault: left arm, in one frame | 104 degrees | 40 | **43** |

Two stay over their target:

- **Slide:** the clip is clean; the fade from the run is not. When one foot goes forward as the other goes back, both
  legs are straight for a moment. It depends on his step as he starts: of ten starts, two put a toe 12 and 14 cm in.
  Foot IK that lifts a foot out of the ground is ANI-93. A later start of the clip made it worse, up to 23 cm.
- **Vault:** 43 degrees is the hand going to the box, the same as before, and comes from the pace (GPL-156). The largest
  pop is 48 cm, 72 before.

Two numbers of the wall run went up:

- **Its start pops 17 cm against the body, 13 before.** The body stops for a frame as he leaves the ground and the hips no
  longer stop with it. Seen in the world, the pop is 12 cm (15 before), and the hips' own 2 cm (13 before).
- **The head turns 140 degrees in the frame after it, 121 before.** Same fault as after a vault, task 10.

Not tested on Jimbo: he is not on `landing` yet. The clips and heights use no size of James; the height of the crouch is
read from the character's own skeleton.

## Causes

- **Roll:** the clip carried its own 2.5 m on top of the body's, floated 20 cm up, and was cut before he rolled.
- **Wall run:** he ends in a crouch, but his hips were held at standing height.
- **Slide:** the clip began with the hips already falling, while the legs still ran.
- **Side wall run:** the clip is 0.93 s and the run up to 1.1 s, so it started over. It now plays a little slower.
- **Vault:** IK let go of the hand late, and the clip's arm had whipped away by then.
