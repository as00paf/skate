# GPL-50: trail stamp writers (wheels, footprints, bail craters)

Wheels, feet and bails now press trails into deformable ground (REN-44 §4; REN-60 draws them):

- **Wheels:** the board's four wheels draw two lines (front and back wheels share a track) wherever they touch sand or
  snow. A jump breaks the lines; a board on its deck draws none.
- **Footprints:** walking on sand or snow leaves alternating left and right prints, one about every 0.7 m. A clip
  with `footstep` markers plants a print on each marker instead (`footstep_l` / `footstep_r` pick the foot). There are
  no prints while riding.
- **Bail craters:** a bail on sand or snow presses a body-sized dent along the fall. A faster bail digs deeper.
- Snow takes deeper marks (up to 12 cm) than sand (4 cm). Sand trails fill in after about 10 minutes of play; snow
  keeps them. Concrete, the ramps and the rails never take marks, and neither does sand under a ramp.

The stamps are queued and pressed once per fixed physics step. A new **Trail Writer (sand and snow)** component holds
the settings, with EN/FR tooltips: wheel track and base, line width, foot size and stride, crater size, strengths and
contact distance. The Skateboard and the Skater have one in every new Skate Game project.

**MainScene** now has two flat patches off the park floor's west edge, level with it: a **Sand patch** (south half)
and a **Snow patch** (north half), each 12 m square. You ride onto them from the flat-ground zone, past the 3-stair and
the bank.

## Steps

1. Create a new project with the **Skate Game** template. MainScene opens.
   - Expected: past the west edge of the park floor (to the right of the start view, beyond the bank and the 3-stair) there
     are two flat squares: sand-coloured to the south, white to the north. The hierarchy has **Sand patch** and
     **Snow patch**.
2. Select **Skateboard**.
   - Expected: it has a **Trail Writer (sand and snow)** component with **Wheels** ticked, Wheel Half Track 0.08,
     Wheel Half Base 0.23 and Wheel Height -0.05. Hover the fields: each has a tooltip. Select **Skater**: its Trail
     Writer has **Footprints** ticked.
3. Press **Play**. Get on the board (E), push west toward the patches at a good speed, and roll off the floor onto
   the **snow**. Ride a curve across it.
   - Expected: two thin grooves follow the board on the snow, curving with it, starting right at the floor's edge.
   Ride onto the **sand** (it slows you down hard and you step off, GPL-49).
   - Expected: shallower lines on the sand, ending where you stepped off.
4. **Jump.** On the snow, ollie (Space) while rolling.
   - Expected: the lines stop at the take-off and start again at the landing, with a clean gap.
5. **Footprints.** Off the board (E), walk across the snow, then the sand.
   - Expected: alternating left and right prints along the walk, about a stride apart, with nothing between the feet.
     Standing still leaves no new prints. Riding again stops them.
6. **Bail crater.** Ride fast on the concrete toward the snow and ollie off the floor's edge onto it. Start a flip
   trick just before touching down, so it can't finish (a hard drop alone does not bail on snow: GPL-49's soft
   landings).
   - Expected: the skater bails. Where it falls there is a long dent the size of a body, along the direction of the
     fall, deeper than the wheel lines.
7. **Concrete.** Ride and walk on the park floor.
   - Expected: no marks anywhere on the floor, the ramps or the rails.
8. **Sand fills in, snow stays.** Stop. Select the scene root (**MainScene** at the top of the hierarchy) and, on its
   **Environment** component, set **Trail Decay** to **FAST**. Play, leave marks on both patches, and wait 10 seconds.
   - Expected: the sand marks fade away; the snow marks fade too (FAST fades every surface). Set Trail Decay back to
     **SURFACE**: then, after about 10 minutes of play, only the sand marks fade and the snow marks stay.
9. **Off switch.** Stop. On the Skateboard's Trail Writer, untick **Wheels**. Play and ride on the snow.
   - Expected: no wheel lines. Tick it again.
10. Stop.
    - Expected: the trails made in Play are gone; the scene is as it was.

## Not covered here

- Projects created before this task keep their MainScene (no patches, no Trail Writer on the board or skater). Add
  the component, and a terrain with a Sand or Snow layer, to try it there.
- The Skater's clips may have no `footstep` markers; the automatic strides print the feet then.
