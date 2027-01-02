# SMP-93: Big Island, trees and a crate in the first view

## Steps

Create a new project from the **Big Island** template and press **Play**. Do not move.

1. Look at the view. Expected: a crate under the crosshair with "Crate 21 m away: B break, T throw", the park beside it, and a
   band of round and pine trees in front of the mountains.
2. Press **B**. Expected: the crate is gone and "Crate broken" shows.
3. Press **E** until you are about 100 m up, hold **Shift** and **W** and fly over the trees and the mountains. Expected: no
   stutter; the trees stand on the ground, and there are none on the plateau, on the beaches or in the sea.
4. Follow test 4 of the *Test list* in `docs/samples.md`, section Big Island.

## First view, before and after

![Before and after](SMP-93/first-view.jpg)

## Run by the agent (2027-01-02)

- `BigIslandFirstViewTest`: in a new project the crosshair is on a crate, at least 50 trees stand ahead within 200 m, and B
  breaks the crate. `BigIslandStreamingTest` passes. The pictures are exported games in a window; B was pressed there too.
- The 2 km flight at 60 m/s in exported games, before and after, on the same island and path, vsync off, two flights each:

  | | Median | 99 % | Worst frame |
  |---|---|---|---|
  | Before, first flight | 7.8 ms | 22.4 ms | 84.0 ms |
  | After, first flight | 7.3 ms | 19.3 ms | 46.0 ms |
  | Before, second flight | 7.6 ms | 17.8 ms | 27.7 ms |
  | After, second flight | 7.3 ms | 17.3 ms | 18.4 ms |

  The single worst frame varies from flight to flight; the trees do not make the flight slower.
- Not run: the editor's Play, a gamepad, the French texts (unchanged).
