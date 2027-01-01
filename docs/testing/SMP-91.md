# SMP-91: FPS arena, textured arena and dressed enemies

Walls, floor, cover, platform, ramps and brick blocks have a texture by surface, in both scenes. The enemies keep
Jimbo's own texture, tinted red or blue. Positions, sizes and colliders are the same as before.

## Steps

Create a new project from the **FPS arena** template and press **Play**.

1. Look around before you move. Expected: concrete walls with a darker base and an ochre line, grey floor tiles, plain concrete
   cover, a green corrugated platform with steel ramps, two brick blocks. No stretched texture.
2. Look at the enemies at the far end: one on each side of the platform (Rushers, red) and one on it (Shooter, blue).
   Expected: you can tell them apart from where you start, and their joints are dark.
3. Play to wave 3. Expected: the same looks on every enemy, and no slowdown with all eight in the arena.
4. Press **T** for the target range. Expected: the same floor and walls, and a brick panel that shows bricks.

## Textures

| Where | Texture |
|---|---|
| Walls, cover, range blocks | the engine's `concrete_simple.png` |
| Ramps | the engine's `metal.png` |
| Floor | Marble Run's stone tiles, darker |
| Platform | the sheet metal of the Skate warehouse |
| Brick blocks, brick panel | new, drawn by `FpsArenaLook` (no outside source) |

## Pictures

A Shooter and a Rusher, both 15 m from the camera:

![15 m](SMP-91/at-15-m.jpg)

Wave 3 in a window (test copy: it starts at wave 3 and the player cannot die):

![Wave 3](SMP-91/wave-3.jpg)

The target range:

![Range](SMP-91/range.jpg)

## Run by the agent (2027-01-01)

- All 24 scenarios of a new project pass; the minimap baseline and its tolerance are unchanged.
- Frame time of the exported game with wave 3 in the arena (the same test copy), window of 1902x1080, vsync off, graphics quality
  High, **4 MSAA samples** (with REN-162), Intel Arc Pro B390, other builds running: median 7 to 10 ms and 95th percentile 9 to
  14 ms in every 2 s from second 2 to 25. 60 fps needs 16.7 ms. Single frames were slower: one of 221 ms about 5 s in, a few of 20 to 30 ms.
- Not run: the French texts, a gamepad, the steps in the editor.
