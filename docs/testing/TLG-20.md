# TLG-20: Big Island sample (slices 1 and 2)

Setup: in the editor, **New Project**, pick the **Big Island** template, any name. The project opens on the `BigIsland` scene.
A project made before this change has no crates and no script: make a new one.

Steps 11 to 17 (save and load) need EDT-148 (`ProjectManager` opens the game's save folder, on `agents/editor`) in the
build you test. Without it no save folder is open: F6 shows nothing, F9 says *No save yet*, and the Console logs a warning.

## In the editor

1. Look at the viewport.
   - Expected: an island under a sky, seen from above a flat plateau with six skatepark pieces on it (kicker, funbox, grind box, rail, manual pad, quarter pipe). The pieces stand on the plateau: none floats or sinks.
   - Expected: small wooden crates (1 m cubes) scattered over the plateau's flat top, sitting on the ground. Some may overlap a park piece.
   - Expected: a dark panel at the top-left titled **Terrain streaming**, with the resident, queued, upload, memory and frozen-focus lines (REN-67).
2. Select `Island` in the Hierarchy.
   - Expected: Properties shows a Terrain of size 4096, Streaming set to ON, and one stamp in the stamp list.
3. Select the scene and open its **Environment** component.
   - Expected: **Streaming Stats** is ticked.

## In Play: flying and streaming

4. Press **Play**. Hold the right mouse button and drag to look around; use W/S/A/D to fly, E/Q to go up and down.
   - Expected: the camera flies at a steady speed; the plateau and the park stay where they were.
   - Expected: a `+` crosshair in the middle of the screen, a line under it saying *Aim at a crate on the plateau*, and the controls along the top.
5. Hold **Shift** and fly forward (W) away from the plateau for about 30 seconds, over hills and the beach.
   - Expected: the ground ahead keeps its shape and fills in detail as you approach. You never see holes, gaps, black areas or cracks between ground pieces, and there is no visible stutter. (Distant ground is coarser on purpose.)
   - Expected: in the stats panel, *resident* and *queued* rise while chunks load and drop back when the queue drains; *worst frame* shows any hitch for 2 seconds. Write down the highest *worst frame* and *upload* values you see.
6. Turn around and fly back to the plateau with Shift held.
   - Expected: the same island on the way back (the same hills in the same places), and the park and the crates are still on the plateau.

## In Play: breaking, throwing, saving

7. Fly to about 10 m from a crate and put the crosshair on it.
   - Expected: the line under the crosshair says *Crate N m away: B break, T throw*.
8. Press **B**.
   - Expected: the crate disappears and *Crate broken* shows at the top for about 2 seconds. Remember where it was.
9. Aim at another crate and press **T**.
   - Expected: it flies forward in an arc, spinning, lands on the ground about 15 to 20 m away and stops there (*Crate thrown*). Remember where it landed.
10. Hold **Shift** and fly about 2 km away (30 to 40 seconds with W), then fly back to the plateau.
    - Expected: the broken crate is still gone; the thrown crate lies where it landed, not where it started; all the other crates are back.
11. Press **F6**.
    - Expected: *Game saved (F9 loads it)* shows at the top.
12. Aim at a third crate and break it with **B**, then press **F9**.
    - Expected: *Game loaded*; the third crate is back (the save was made before you broke it), the first one is still gone and the thrown one is still where it landed.
13. Stop Play.

## In an export: save, quit, load

14. **File > Export Project** (defaults), run the exported game, and repeat steps 4 to 6.
    - Expected: the same as in Play, the stats panel included.
15. Break one crate (B), throw another (T), press **F6**, then quit the game.
16. Run the exported game again and fly to the plateau.
    - Expected: every crate is back in its first place (a new run starts from the scattered layout).
17. Press **F9**.
    - Expected: *Game loaded*; the crate you broke is gone again and the thrown one lies where it landed.

Known limits:

- A thrown crate's new place is recorded when its chunk unloads (step 10). If you save right after a throw without flying away first, the save does not have the throw yet, and loading puts that crate back where it started. Broken crates are recorded at once.
- Thrown crates fly by script (they do not tumble or bounce off the park): scattered crates have no physics body.
- There is no key to pick up (take) a crate yet; the engine supports it and the automated test covers it.
- F9 with no save shows *No save yet: press F6 first*.

Automated:

- `tools/herdr/build.sh test --module tools:cli --tests "com.pafoid.skate.cli.BigIslandSampleTest"` creates the project, loads it from disk, and runs the engine's terrain, streaming and scatter systems with the project's own `bigisland.kts`. It aims and presses B and T, takes a crate through the engine, flies 2 km away and back (teleport), saves with F6, starts a second run from disk and loads with F9. The broken and taken crates stay gone, and the thrown one lies where it landed.
- `BigIslandStreamingTest` (root `:test`) checks the streaming budgets.
