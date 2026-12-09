# AUD-26 manual test: streamed sounds through the platform's audio decoder

Streamed sounds (long music, and any sound whose `streamMode` is `ALWAYS`) are now opened through the platform's
`AudioDecoder` (`PlatformDecoders.audio.openStream`, AST-71) instead of the audio code picking stb_vorbis or JavaMP3
itself. On the desktop the decoder makes the same choice, so **nothing should sound different**.

1. Open `FeatureShowcase` and press **Play**. The music (`aquarela do brasil.mp3`, streamed on the music bus) plays from
   the start without clicks or gaps.
2. Walk or fly to the positional music emitter in the audio area: it pans as you turn and gets quieter as you move
   away (a positional stream is decoded as mono).
3. Stop, then Play again: the music starts again from the beginning.
4. Optional, with an `.ogg` of your own: follow `docs/testing/AUD-24.md`. It loops the same way as before.
