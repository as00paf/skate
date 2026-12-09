# AUD-25 manual test: AudioDevice seam (desktop unchanged)

AUD-25 routes every OpenAL call (device, listener, sources, buffers, reverb and filters) through one `AudioDevice`
interface, so Android can plug in its own OpenAL later (AND-5). On the desktop the implementation is
`LwjglAudioDevice`, the same LWJGL calls as before. **Nothing should sound different.**

1. Open `FeatureShowcase` and press **Play**.
2. Walk or fly through the audio area: the music plays, positioned sounds get louder as you approach and pan left and
   right as you turn.
3. Enter `[Audio] Reverb zone`: the music gets its cave reverb. Leave it: the reverb fades out.
4. Fly into `[Nature] Pool` and below its surface: sounds become muffled (AUD-22) and the underwater rumble starts
   (AUD-23). Come back up: clear again.
5. In the asset browser's Sounds tab, press a sound's play button: it plays in edit mode too.
6. Stop: every sound stops.

If no sound comes out on a machine that had sound before, report it: `AudioDevices` fell back to the silent device,
which means `META-INF/services/com.pafoid.skate.engine.audio.AudioDevice` is missing from the build.
