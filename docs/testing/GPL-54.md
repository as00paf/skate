# GPL-54: stairs polish for foot IK (ANI-33 i7)

Foot IK has two new settings for stairs, on every `FootIkComponent`:

- **Swing Lookahead / Max Lookahead / Swing Speed:** a foot moving between steps looks for where it will land. Going
  up stairs, it rises to the next step before it reaches it, so it does not catch the step's edge.
- **Max Hip Drop** (0.1 m): the pelvis never drops more than this, so walking down stairs does not bob the body by a
  whole step.

ANI-50: foot IK stays on while walking. It fades out between *Active Below Speed* (3 m/s) and 4 m/s, so the skater's
walk (2.5 m/s) keeps it and the run (7.5 m/s) plays the clip as authored.

## Steps

1. Open the **Feature Showcase** project. In the **Animation** area, find the grey flight of five steps
   (`[Animation] Stairs step 1..5`) behind the animated characters. Press **Play**.
2. Look at `[Animation] Stairs: standing across two steps (foot IK)`. It stands sideways on the stairs, left foot on
   the second step, right foot over the first.
   - Expected: each foot rests on its own step, not floating and not sunk in. The body drops only a little (debug
     view: the short blue line at the hips, at most 10 cm). The right leg is stretched a bit to reach the lower step.
3. Select it and set **Max Hip Drop** to 0.
   - Expected: the hips stay level and the right foot reaches down as far as the leg allows. Set it back to 0.1.
4. Look at `[Animation] Stairs: walking up in place (foot IK lookahead)`, which faces up the stairs on the first step.
   - Expected: a cyan line runs from the swinging foot to where it will land, and that foot lifts onto the next
     step's height before it gets there, instead of hitting the step's front edge.
5. Select it and set **Swing Lookahead** to 0.
   - Expected: the cyan line is gone; the swinging foot follows the step under it and may catch the front of the next one.
6. Switch the editor to French and check the four new settings' labels and tooltips.
