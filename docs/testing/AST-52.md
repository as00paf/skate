# AST-52: exported games keep each sound's .meta settings

Uses the Feature Showcase's `[Audio] Emitter3D` (it loops the music on the Music bus).

1. Open the Feature Showcase project in the editor. In the Asset Browser, select the music file the emitter plays
   (`Sounds/Music/aquarela do brasil.mp3`; use the project copy if the project has one).
2. In Properties > Sound import settings, set **Stream** to *Always*, **Loop start** to `5`, **Loop end** to `10`, then
   **Apply**. Press Play: the music plays from 0 to 10 s, then repeats 5–10 s.
3. File > Export (Windows, Release). Run the exported `.exe` and fly the camera to the Audio area.
4. Expected: the same as in step 2, played from 0 to 10 s, then 5 to 10 s over and over. Before AST-52 the exported game played
   the whole song in a loop.
5. Optional: in a Debug export, `atlas_report.txt` lists an `aquarela do brasil.mp3.meta` entry.
