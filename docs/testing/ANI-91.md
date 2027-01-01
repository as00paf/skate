# ANI-91: play the sample push and kickflip

The samples are not in the shipped skater. These steps put them in a new project. Run them from the repository root; `skate`
must come from this branch's build.

1. `skate create SkateClips --dir <folder> --template skate-game`
2. Copy the folder `docs/testing/ANI-91/Assets` over `<folder>/SkateClips/Assets` (it only adds files).
3. `skate batch <folder>/SkateClips docs/testing/ANI-91/use-clips.jsonl`: three lines say `"changed":true`, the last
   one `"saved"`.
4. Open the project in the editor and press Play. Walk to the board and press **Y** on the gamepad to get on.
5. **Push:** hold **A**. After two or three pushes the back foot plants, pushes and returns over the tail, with the front
   foot on the board all along. The first pushes slide: he is still too slow for the clip.
6. **Kickflip:** pull the right stick back, then flick it up-right. He crouches while it is back, pops at the flick, turns the board
   over with the front foot, catches it and lands with bent knees. The shoe never goes through the board.

The board needs a gamepad (INP-44). What ANI-98 added is in [ANI-98](ANI-98.md).

Only riding, the push and the kickflip are new. The other tricks keep the old poses.

To build the clips again after a change to the keys, and to check that no shoe goes through the board:
`tools/scripts/README.md`, `skate_clips.py` and `skate_clips_overlap.py`.
