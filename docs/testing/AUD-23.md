# AUD-23 manual test: swim sounds

Four new sounds for swimming (GPL-29 §6A, §7). All are synthetic placeholders, our own work, released CC0
(`assets/Sounds/Swim/CREDITS.txt`):

- **Strokes:** a water swish at the swimmer on each `swim_stroke` marker of the swim clips (`assets/Sounds/Water/stroke_01..03.wav`).
- **Underwater ambience:** a low rumble with bubbles, heard while the listener is under water. It fades in and out with
  the underwater filter (AUD-22) (`assets/Sounds/Swim/underwater_ambience_loop.wav`).
- **Gasp:** when a swimmer surfaces after its breath went below the warning (30 % by default). Surfacing with more
  breath left makes no gasp (`gasp_01..02.wav`).
- **Heartbeat:** a loop on a swimmer while its breath is below the warning; it stops when the swimmer surfaces
  (`heartbeat_loop.wav`).

## 1. Listen to the clips

Open `assets/Sounds/Swim/` and `assets/Sounds/Water/stroke_0N.wav` in any audio player. The ambience and the heartbeat
loop without a click when set to repeat.

## 2. Underwater ambience (testable now)

1. Open `FeatureShowcase` and press **Play**.
2. Fly the camera to `[Nature] Pool` (W/S, A/D, E/Q up and down, right mouse button to look).
3. Fly below the surface (Q). Along with the muffled pool sound, a low bubbling rumble fades in.
4. Fly back up (E). The rumble fades out within a fraction of a second.

## 3. Strokes, gasp and heartbeat (once the skater swims)

The skater swims by default only after GPL-72 (GPL-29 g6). Its full playthrough, `docs/testing/GPL-29.md`, covers
these sounds. Before that, select the skater in the Showcase and set its character controller's `waterResponse` to
`SWIM` (with a **Swim** component on it), then press **Play**:

1. Walk into the pool until the skater swims. Each arm stroke makes a soft splash.
2. Dive (the swim dive input) and stay under until the breath meter turns to its warning colour: a heartbeat starts.
3. Surface: the heartbeat stops and the skater gasps once.
4. Dive again, surface well before the warning: no heartbeat and no gasp.
