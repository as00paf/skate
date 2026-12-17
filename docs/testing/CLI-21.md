# CLI-21: testing captures over streamed terrain

`scene.capture` (and `scene.record`) now waits for terrain streaming to settle after every simulated frame: no chunk
load in flight or queued, the chunk set no longer changing, the overview and the far-field colours built. When the
wait changed the terrain on a shot frame, the shot is drawn again, so it shows the settled terrain. If streaming does
not settle within 30 s, the capture stops waiting and `errors` says
`Terrain streaming did not settle within 30 s after frame N (...)`.

Known gap: until the terrain renderer draws its chunks in a fixed order (requested from REN), a few far-away pixels
can still differ by 1-2 levels between runs. So step 4 checks the images by eye, not by hash.

Build the tools first: `gradlew.bat :tools:cli:installDist`. Run each command from the repository root with
`tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). Use a scratch folder such as `C:\tmp\c21`.
Captures need a GPU and a desktop session: run them from your normal Windows session.

1. **Make the sample.** Run `skate sample big-island --dir C:\tmp\c21`. Expected: JSON naming
   `C:\tmp\c21\BigIsland\BigIsland.skateproject`.
2. **Make the camera fly.** Replace the whole content of `C:\tmp\c21\BigIsland\Assets\Scripts\bigisland.kts` with:
   ```kotlin
   onUpdate { ctx, dt ->
       ctx.scene.find("Camera")?.transform?.position?.add(150f * dt, 0f, 0f)
   }
   ```
   It moves the game camera 150 m/s east, so the streamed area moves every frame.
3. **Capture three times.** Run this three times, changing the folder (`run1`, `run2`, `run3`):
   `skate op scene.capture C:\tmp\c21\BigIsland --at 0,30,60 --ui false --width 480 --height 270 --out C:\tmp\c21\run1`.
   Expected: each run writes `frame-0000.png`, `frame-0030.png`, `frame-0060.png` and `sheet.png`. `errors` is `[]`.
   The first run takes a little longer (the script compiles and the island's first chunks load).
4. **Compare.** Open `frame-0030.png` and `frame-0060.png` of the three runs side by side. Expected: the same terrain in
   each run: near ground, the plateau and the mountains on the horizon, with no blurry low-detail patches in one run
   that are sharp in another. In PowerShell, `Get-FileHash C:\tmp\c21\run*\frame-0000.png` should give three equal
   hashes; frames 30 and 60 may differ by a few far pixels (the known gap above). Before CLI-21, frames 30 and 60
   differed on most of the image from run to run.
5. **Frame 0 is complete.** Open `run1\frame-0000.png`. Expected: the ground near the camera is detailed terrain, not
   the coarse far-field mesh.

Not run by hand: the timeout. `StreamingSettlerTest` covers it with a fake clock (a load that never finishes and a
far-field bake that never lands), along with the settle rules. The GPU check is `StreamedTerrainCaptureGpuTest` (the
steps above, three runs). It is disabled until the chunk-order fix lands. With that fix applied as a temporary probe,
the agent's three runs were bit-identical. Without the settle, 80 000+ pixels differed.
