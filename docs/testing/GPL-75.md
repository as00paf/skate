# GPL-75: navigation grid core (GPL-74 slice 74a)

The engine can now bake walkable space and find paths on it. The new **Navigation** component (Add Component ›
Gameplay) holds the settings; when Play starts it bakes a walkable grid from the scene's **static** colliders
(colliders with no body or a Static body; moving bodies and characters are skipped) if it has none yet or the level
changed since the last bake. Path finding is for the agents of the next slices (GPL-74b Nav Agent, 74c enemy AI): in
this slice nothing walks yet, and the grid is not drawn (debug drawing comes with 74b, the editor's Bake button and
overlay with EDT-a, the Feature Showcase demo with TLG-a).

Fields, with English and French tooltips: **Bake Size (m)**, **Cell Size (m)**, **Agent Radius (m)**, **Agent Height
(m)**, **Max Slope (deg)**, **Step Height (m)**, **Walkable Layers**, **Search Budget**; read-only **Walkable Cells**
and **Bake Time (ms)**.

The Player Controller also shows GPL-73's aim (**Aim Heading**, **Aim Pitch**) as read-only rows instead of editable,
untranslated ones.

## Steps (MainScene)

1. Open **MainScene** of a Skate template project. Create an empty object, name it Navigation, and add **Navigation**
   (Add Component › Gameplay). (A placed demo comes with TLG-a; this check only needs the component.)
   - Expected: the fields above with their tooltips; Walkable Cells reads 0.
2. Press **Play** and select the object again.
   - Expected: **Walkable Cells** is in the thousands (the park's floor within the 40 × 40 m box, less the ramps' steep
     faces, rails and the rim along walls) and **Bake Time** is under about 2000 ms.
3. Stop and Play again.
   - Expected: same numbers, Bake Time unchanged (no new bake: nothing changed).
4. Stop, set **Agent Radius** to 1, Play.
   - Expected: fewer Walkable Cells (a wider agent keeps further from walls).
5. Select the **Skater** during Play with the first-person camera (C): **Aim Heading** and **Aim Pitch** are greyed
   read-only values that change with the mouse.
6. Switch the editor language to French: Navigation's fields read Taille du calcul, Taille de cellule, Rayon de
   l'agent, Hauteur de l'agent, Pente max, Hauteur de marche, Couches praticables, Budget de recherche.

## Headless checks

- `NavBakerTest` (fake world of boxes and ramps): an open floor is walkable but for a rim of the agent's radius, a
  wider agent erodes more; a wall, the floor beside it and its narrow top are not walkable, the gap past its end is;
  a low ceiling blocks the floor under it while its top is a floor; a 21° ramp is walkable, a 63° one is not;
  dynamic bodies are neither floors nor obstacles; one ray per column.
- `NavPathQueryTest`: a straight path on open floor; round a wall's end with every leg walkable and only the corners
  kept; up a ramp to a platform; a 0.3 m step taken, a 0.6 m ledge not (partial, ending at its foot); a walled-in goal
  gives the nearest reachable point (partial); a goal over the void is partial, a start off the floor fails; a search
  sliced into 25-step pieces gives the same path; snapping onto the floor; a line ending on a cell corner.
- `NavigationSystemTest`: Play bakes a missing grid once; a new Play keeps a fresh grid and re-bakes after a settings
  change; three path requests share a 40-step budget per frame and all finish; no grid answers at once with no path;
  only static colliders count and moving one changes the level's hash, moving a dynamic crate does not.
