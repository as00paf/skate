# SMP-46 — Showcase Systems zone

The nine small "system" areas (Achievements, Quests, Co-op, Currency, Stats, Ratios, Online, Netcode, Audio) left the
grey floor for their own district east of it, the **Systems** zone, on its own floor joined to the grey floor by a
10 m street. Every pad is at least 6 m (plus its 1 m margin) from every other pad. The Audio area keeps an empty
8 x 8 m slot east of its pad for the puddle surface demo (AUD-34). The start (Overview) view now frames every pad,
the new zone included. The other areas did not move.

## Setup

1. Create a fresh sample: **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp46`).
2. Open the `FeatureShowcase` scene and press **Play** (editor), or pack and run the game.

## Steps

1. The start view: the grey floor on the left with the island behind it, and on the right a second grey floor
   holding the Systems zone, a grid of small coloured pads: three far rows of three (Achievements, Quests, Co-op;
   Currency, Stats, Ratios), then a long blue Online pad and the Netcode pad, then the larger teal Audio pad nearest
   the camera with empty floor to its right. The two floors meet with no gap.
2. In the legend (top left), click **Co-op**, **Quests**, **Achievements**, **Currency**, **Stats**, **Ratios** and
   **Online** in turn: each flies to its pad on the Systems floor, the pad centred and whole, with bare floor around it
   (the pads are at least 8 m apart now; before they were 1.5 m apart in one strip).
3. Click **Netcode**: the three boxes (green see-through server ghost, blue predicted, orange interpolated) move, since the camera is within the demo's
   25 m radius. Click **Lights**, wait, then **Netcode** again: the demo stops while away and runs again on return.
4. Click **Audio**: the cyan sphere plays the song; the view shows the Audio pad on the left and the empty slot
   (bare floor) on the right, reserved for the puddle demo.
5. Open the map (**Map** button under the minimap): the Systems floor and its pads show east of the grey floor.
6. The demos behave as before (Co-op with two gamepads, the Online race, the Achievements, Stats, Quests and
   Currency stations): only their place changed.

## What the tests cover

- `ShowcaseLayoutTest`: the Systems zone holds exactly its nine areas, each pad clear of every other pad; the Audio
  puddle slot lies inside Audio's footprint, off its pad, empty, and 6 m from every other pad; the Systems floor covers
  its footprints, starts at the grey floor's right edge and stays off the city causeways; the Ratios camera (in the
  camera cycle) is within the Netcode demo's active radius; the known-clash list lost every pair with a Systems area.
- `FeatureShowcaseTest`: every pad corner stands on a floor and on the map; the overview frames every pad.
- Scenarios `areas/{achievements,quests,coop,currency,stats,ratios,online,netcode,audio}` pass headless with the new
  positions; `areas/netcode` cycles to the Ratios camera (three `camera.cycle` taps) so the demo runs.
- `shots/overview` and `shots/surfaces` were re-baselined (the overview reframes; the service strip no longer shows
  behind the Surfaces lanes).
