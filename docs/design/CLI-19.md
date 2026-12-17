# CLI-19: scenario image expectations

Source: docs/audit/2026-12-16-testing-load.md §3, CLI-b. User reference: docs/scenarios.md, "Image expectations".

## Decisions taken (no human decision needed; revisit on review)

1. **Shots come from `scene.capture`**, run after the scenario's `scene.run` with the same scene, input and `dt`
   (ScenarioImages.kt calls `CaptureOps.capture.run`; no second capture path). Capture frames are deterministic since
   REN-114 and wait for terrain streaming since CLI-21. Two plays instead of one keeps `scene.run` headless for
   scenarios without images, so `skate test` still runs in CI without a display.
2. **Headless only**: `images` in a windowed (`seconds`) scenario is refused at its line; a real-time game run does not
   repeat to the pixel.
3. **One check per shot** (`images[<frame>]`), all at the `images` line.
4. **Matching**: a pixel differs when a channel is off by more than `tolerance` (default 2 levels: REN-114 promises
   identical or within 1 LSB) and, when `perceptual` > 0, its YIQ distance (pixelmatch's metric, 0-1) is above it
   too. The shot fails when more than `maxDiff` (share, default 0) of the unmasked pixels differ. `masks` are pixel
   rectangles.
5. **Baselines live with the scenario**: `<scenario>.baselines/frame-<n>.png` (4 digits, as capture names shots),
   overridable with `baselines`. They are committed with the project; `Captures/` holds only run outputs.
6. **Outputs** in `Captures/scenarios/<name>-<time>/`: the shots, `diff-<frame>.png` per failed shot (red on the faded
   baseline, masks blue) and one `compare.png` (baseline, shot, diff per failed shot), also returned to MCP clients
   as the operation's image attachment.
7. **`updateBaselines`** (`skate test --update-baselines`) writes the shots as baselines and reports each as passed
   (`baseline written`); a missing baseline otherwise fails, naming the shot to check first.
8. Default shot size 640 x 360, smaller than `scene.capture`'s 1280 x 720, to keep committed baselines small.

## Not in this task

Streamed-terrain scenes stay out of the acceptance until REN-115 (chunk draw order). The showcase baselines (SMP-12)
and the CI job (QA-b; CI needs a GPU runner, or image scenarios stay out of it).
