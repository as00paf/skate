# ANI-91: play the sample push and kickflip

The samples are not in the shipped skater. These steps put them in a new project. Run them from the repository root; `skate`
must come from this branch's build.

1. `skate create SkateClips --dir <folder> --template skate-game`
2. Copy the folder `docs/testing/ANI-91/Assets` over `<folder>/SkateClips/Assets` (it only adds files).
3. `skate batch <folder>/SkateClips docs/testing/ANI-91/use-clips.jsonl`: three lines say `"changed":true`, the last
   one `"saved"`.
4. Open the project in the editor and press Play. Walk to the board and press **E** to get on.
5. **Push:** hold **W**. After two or three pushes the back foot plants, pushes and returns over the tail, with the front
   foot on the board all along. The first pushes slide: he is still too slow for the clip.
6. **Kickflip, with a gamepad:** pull the right stick back, then flick it up-left. He pops at the flick, turns the board
   over with the front foot, catches it and lands with bent knees. The shoe never goes through the board.
7. **Kickflip, on the keyboard:** hold **Space**, let go and press **J** in the same instant. `J` pressed even a little
   late gives the old kickflip. The new controls (INP-44) replace this.

He does not crouch before the pop yet: the crouch is in its own clip, `skate_kickflip_crouch`, to be played while the stick
is pulled back once the new controls (INP-44) are in. The videos in [docs/design/ANI-91](../design/ANI-91.md) show it.

Only riding, the push and the kickflip are new. The other tricks keep the old poses.

To build the clips again after a change to the keys, and to check that no shoe goes through the board:
`tools/scripts/README.md`, `skate_clips.py` and `skate_clips_overlap.py`.
