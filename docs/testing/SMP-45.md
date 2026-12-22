# SMP-45 — Showcase focus frames show each area's whole footprint

Each Feature Showcase area now has a footprint in `ShowcaseLayout`: its pad plus 1 m, or a declared box when the
area's objects reach past the pad (Animation's clips and the Walker, Fog's posts, Surfaces' camera, the Swim basin).
A legend button frames that whole footprint, so nothing of the area is cropped. No area moved.

## Setup

1. Create a fresh sample: **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp45`).
2. Open the `FeatureShowcase` scene and press **Play** (editor), or pack and run the game.

## Steps

1. Click **Animation** in the legend (top left). The camera glides back further than before: the whole block of
   T-posed clip characters is on screen, from the left column to the row that runs right onto the light-blue Fog pad,
   with the Walker (dark character, green trim) and the warp target in front of it. Before, the right end of that row
   and the Walker were cut off.
2. Click **Fog**. The camera is high and far back: all eight orange posts along the floor's right edge are on screen,
   from the one beside the light-blue Fog pad (bottom) to the last one far back near the island. Before, only the
   first two or three posts showed, cut at the right edge. Press **Cycle fog** (top right) to see them fade with
   distance. The view also shows the rows behind Fog, because the posts run 33 m back through them; the zone slices
   of the layout rework fix that, not this task.
3. Click **Swim**: the whole basin (walls, wade-out slope, water) is on screen, not only the small pad beside it.
4. Click **Surfaces**: the whole long pad, with the `[Surfaces] Camera` marker at its front right.
5. Click a few of the others (**Lights**, **Physics**, **Coop**, **Weapons**, **Prefabs**): each pad is centred and
   fully on screen, with a little room around it. They are about as before (at most a step further back).
6. Click **City**: unchanged, the view of the whole city tile behind the island. **Overview**: unchanged start view.

## What the tests cover

- `ShowcaseLayoutTest`: every object of an area stands inside its footprint (the only exceptions, listed by name, are
  world objects grouped under an area: the island, sea and island ramp under Terrain, the causeways and outskirts under
  City, and the Sparring crate, a `[Combat]` object grouped under Items that stands at the Walker); every footprint
  covers its pad.
- `FeatureShowcaseTest`: each focus view keeps all eight corners of its footprint (ground and 2.5 m up) on screen,
  centred on the footprint.
- `ShowcaseFramingTest`: the fitted distance puts the farthest corner at 90% of the screen.
