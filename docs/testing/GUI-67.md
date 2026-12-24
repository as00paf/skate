# GUI-67: the minimap turns with the player

The FPS arena's minimap follows the player and turns, so what is ahead is always up; the player is an arrow. Other maps
keep north (-Z) up, as before.

## Setup

1. **File > New Project > FPS arena** (or `skate sample fps --dir C:\temp`). An older project keeps its old scene.
2. Open the scene `Arena` and press **Play**. Click in the viewport: the mouse looks, Esc gives the cursor back.

## Steps

1. Minimap at the bottom left: the light blue arrow is in its centre and points up. The low block in front of you is
   just above the arrow, the wall behind you is below it.
2. Turn right with the mouse: the map turns left around the arrow, which keeps pointing up.
3. Walk with **W** to a yellow square (a pickup): it comes down the map to the arrow.
4. Walk to a corner of the arena: the walls are cut at the edge of the map, nothing is drawn outside it.
5. Press **Stop**. Select `Hud > Minimap` and untick **Heading up**. Press **Play** and turn: the map stays still with
   north (-Z) up and the arrow turns.
6. Open a Feature Showcase project and press **Play**: its minimap and its full map look as before.

## Run by the agent

- `UiMapTest`: positions and angles of the markers, the arrow and the walls for several headings, with and without
  **Heading up**; what is drawn is turned and cut to the map.
- Run lane, the FPS arena in Play with an input timeline that turns and walks (start, walking, near a corner):

![minimap](GUI-67/minimap.png)

Not run by the agent: steps 5 and 6 in a window, and an exported game.
