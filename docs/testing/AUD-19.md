# AUD-19 manual test: surface sound sets

AUD-19 adds the audio half of REN-44 §6: footsteps, landings, a wheel roll loop and a slide loop that play the sound set of the surface underneath. The sets are named `surface.<id>.footstep|roll|land|slide`. Every built-in surface has synthetic placeholder clips in `assets/Sounds/Surfaces/<id>/`. Water reuses the water splashes and has no roll or slide sound.

**Nothing in the editor makes these sounds yet.** Two pieces still have to be wired up:
- `Engine.kt` has to pass the physics system's `surfaceQueries` to the `AudioSystem`. Until then every surface sounds like concrete.
- Gameplay has to publish `SurfaceContact` every fixed step for the board, and `SurfaceLanded` on landings.

Footsteps also need `footstep` markers on the walk and run states of an animation controller, and an `AnimationSystem` that publishes events. Steps 1 and 2 below work today. Steps 3 to 7 apply once those pieces land (TLG-34 adds the Showcase "Surfaces" area).

1. In a file browser, open `assets/Sounds/Surfaces/`. There are 18 folders, one per built-in surface except water. Each holds `footstep_01..03.wav`, `land_01..02.wav`, `roll_01.wav` and `slide_01.wav`.
2. Play a few clips in any audio player. `sand`/`snow` are soft and crunchy, `wood`/`plywood` hollow, `metal`/`coping` ring, and `brick`/`tile` clack in a steady rhythm in `roll_01`. `roll_01` and `slide_01` loop without a click. These are placeholders, made to tell the surfaces apart, not to sound final.
3. Once wired: in Play, skate from concrete onto sand. Over about a sixth of a second the roll sound cross-fades from the concrete loop to the sand loop. On the border both play at about half volume. Go faster and the roll gets louder and higher.
4. Ollie. The roll fades out in the air. On landing you hear the `land` sound of the ground you land on, louder for a bigger drop.
5. Powerslide or revert. The slide loop of the surface under the board plays while you slide sideways.
6. Walk (step off the board). Each footstep marker plays a footstep of the surface under the character; in shallow water it splashes.
7. Press **Stop**. Every surface sound stops at once.
