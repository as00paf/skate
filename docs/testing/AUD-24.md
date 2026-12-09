# AUD-24 manual test: Ogg music streaming after the NativeMemory move

AUD-24 changes only where the Ogg Vorbis stream decoder (`StbVorbisDecoder`) gets its native memory: from
`NativeMemory` (TLG-12 §6) instead of LWJGL's `MemoryStack`/`MemoryUtil`, and it now keeps one sample buffer per
stream instead of allocating one per read. Nothing should sound different. MP3 and WAV are not touched.

The project has no bundled `.ogg`, so bring one (any music file, a minute or longer):

1. Copy the `.ogg` into the project's `assets/Sounds/Music/`.
2. In `FeatureShowcase`, add an **Audio** component to an empty object. Set its sound file to the `.ogg`, tick
   `loops` and `playOnAwake`, set `bus` to `MUSIC` and `streamMode` to `ALWAYS`, so it goes through the stream
   decoder.
3. Press **Play**. The music plays from the start without clicks or gaps, and loops back to the start at its end.
4. Stop and Play again a few times: it starts each time, and the editor's memory does not climb between runs.
5. Remove the test object and the file (or don't save the scene).
