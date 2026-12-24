# SMP-60: Showcase floor labels and the World text demo

Every area of the Feature Showcase has its name on the floor, just past its pad's near edge (the side of the start camera).
A new **World text** area in the Rendering zone shows what text in the 3D scene can do. That makes 30 areas.

## Setup

1. **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp60`). An older showcase
   project keeps its old scene.
2. Open the `FeatureShowcase` scene and press **Play**.

## Floor labels

1. In the legend, open each zone and click its areas one after the other. In every view except **City** (it flies to the
   city, far from its pad) the area's name lies on the floor between the pad and the camera, white with a dark edge. No
   prop stands on it.
2. `Animation` has its label in front of the climbing wall, and `Nature` has it left of the caped figure.
3. Fly low over a label (W/S, right-mouse drag to look): it does not flicker.
4. Click **Overview (start view)**: the far labels are gone and the nearest ones are faint, because a text fades out when it
   is too small to read.

The *How to play* panel can cover a sign: **H** hides it.

## World text area

1. In the legend, open **Rendering** and click **World text (floor, sign, glass, outline)**.
2. Left, on the pad: `On the floor`, turned a little. Behind it, on a dark board: `Fixed sign`
   (since SMP-70 a changing sign stands above it).
3. Centre, above the post: `Faces you`. Fly around it: it keeps turning to you. Fly above it: it stays upright.
4. Right: `Behind glass`, tinted by the blue pane in front of it. Behind it, over four colour stripes: `Outlined`, readable
   on every colour because of its black edge.
5. Fly behind the board and the pane: `Behind glass` disappears, because only the front of a text is drawn.

## French

1. **Esc**, switch the language to French, resume. The signs read `Au sol`, `Panneau fixe`, `Face à vous`,
   `Derrière la vitre` and `Contour`; the floor labels follow (`Texte 3D`, `Lumières`, `Ombres`, ...).

## Editor

1. Stop Play. In the Hierarchy, open `[Lights] Area` and select `[Lights] Floor label`: the inspector shows its **World
   Text** with the key `showcase.sign.lights`.

## Automated

- `ShowcaseSignsTest`: one label per area, EN and FR names, each label measured with the real default font inside its area's
  footprint and on its zone's floor, no prop on a label, and the demo's signs inside their board, wall and pane.
- `Scenarios/areas/worldtext.scenario.json`.

Seen in an exported game (one screenshot): the World text area in English, and the labels of Shadows and Materials.

## Images that change (re-taken in SMP-51)

- `Scenarios/shots/overview`: the new pad and its signs. The labels themselves are too small to be drawn at 480 x 270.
- `Scenarios/shots/surfaces`: at most a few pixels of the `Vehicle` label in the distance; it may stay within its limit.
- `ShowcaseParityViews` (OpenGL against Vulkan, no stored picture): every `showcase-<area>` view except `city` now holds
  world text, and `showcase-worldtext` is new. World text on Vulkan is VK-24.

## Not run by the agent

The switch to French in a window, flying around the signs, the editor steps, the GPU tests and a phone.
