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
6. **Kickflip:** hold **Space** for half a second, let go and press **J** in the same moment. He crouches, pops, flicks the
   board over with the front foot, catches it and lands with bent knees.
7. `J` pressed late (once he is in the air) gives the old kickflip. That is expected.

Only riding, the push and the kickflip are new. The other tricks keep the old poses and wait 0.4 s before the pop.

To build the clips again after a change to the keys: `tools/scripts/README.md`, `skate_clips.py`.
