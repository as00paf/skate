# CLI-90: running a scenario in the Tests window no longer closes the editor

The Tests window plays scenarios on their own thread. The graphics device was registered for the whole process, so a
crate breaking there uploaded its pieces from a thread without a graphics context, and the JVM aborted. `RhiContext.device`
is now the device of the calling thread only: on any other thread there is none, as in `skate test`.

1. Create a new project from the **Feature Showcase** template and open it.
2. **View > Windows > Tests**, then **Run All**.
   Expected: the editor stays open and usable, and each scenario gets a result, `Showcase Destruction` among them
   (**PASS**). It takes about two and a half minutes. The two `Shot:` scenarios compare images, which this window cannot
   capture: they report **FAIL** with "Pixel operations are not available in this session".
3. Press **Play** and drop or hit a crate in the Destruction area.
   Expected: the broken pieces are visible, as before.

Scripted version of step 2 (the run lane closes the window after 120 s, before the last scenarios):
`tools/herdr/build.sh project feature-showcase build/projects/cli90`, then
`tools/herdr/build.sh run editor --project build/projects/cli90 --script docs/testing/CLI-90.jsonl --seconds 120`.
