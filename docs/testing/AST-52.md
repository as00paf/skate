# AST-52: exported games keep each sound's .meta settings

Uses the Feature Showcase's `[Audio] Emitter3D` (it loops the music on the Music bus). A new Feature Showcase project
already sets that music's import settings (TLG-26), so there is nothing to set up.

1. Create a new Feature Showcase project (File > New Project > Feature Showcase). In the Asset Browser, select
   `Sounds/Music/aquarela do brasil.mp3`: Properties > Sound import settings shows **Stream** *Always* and no loop region (**Loop start** and
   **Loop end** `0`). Press Play and fly the camera to the Audio area: the music plays to its end, then starts over.
2. File > Export (Windows, Release). Run the exported `.exe` and fly the camera to the Audio area.
3. Expected: the same as in step 1: the song plays to its end, then repeats. The check that matters is **Stream** *Always*
   surviving the export; to see a loop region survive too, set **Loop start** `5` and **Loop end** `10` by hand
   (**Apply**) before exporting: the export then repeats 5–10 s after the first 10 s.
4. Optional: in a Debug export, `atlas_report.txt` lists an `engine:Sounds/Music/aquarela do brasil.mp3.meta` entry.

A Feature Showcase project created before TLG-26 has no such settings: set **Stream** *Always* by hand in step 1 (then **Apply**), or create a new one.
