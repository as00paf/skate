# SCR-80: unsaved text in the Script Editor is asked about

1. In the editor, make a project with the **Empty** template. Open the **Script Editor** tab (bottom panel), type `Spin` in
   **Script name** and click **New**, then do the same with `Hop`.
2. Type a comment in both scripts and do not save: both tabs show a `*`.
3. **File > Quit**: the **Unsaved changes** dialog lists `Hop.kts (script)` and `Spin.kts (script)`. **Cancel**: both are still
   open and unsaved.
4. **File > Export Project**, choose **Pack only**, then **Export**: the dialog lists both. **Export without them**: the export
   succeeds, both tabs keep their `*`, and the files in `Assets/Scripts` do not have the comments.
5. **Back to Options**, **Export**, then **Save and export**: both tabs lose the `*`, and the files and the exported game have
   the comments.
6. Change `Spin.kts` again, then **File > Close Project** and **Discard**. Open the project and the script again: the text is the
   one saved in step 5.
7. Change `Spin.kts`, then **File > Close Project** and **Save all**. Open them again: the change is there.
8. Change `Spin.kts` and close its tab with the **x**: it asks as before, and **Discard** closes the tab only.

`docs/testing/SCR-80.jsonl` runs one script through export (saved), quit (cancelled) and close project (discarded):

```
mkdir -p build && (cd build && skate create ScriptText --template empty)
echo 'onCreate { ctx -> ctx.log.info("created") }' > build/ScriptText/Assets/Scripts/Spin.kts
tools/herdr/build.sh run editor --project build/ScriptText --script docs/testing/SCR-80.jsonl --seconds 75
```

`shot-export-asks.png`, `shot-quit-asks.png` and `shot-close-asks.png` show the question. Afterwards `Spin.kts` and
`build/ScriptText/Builds/game.bin` hold `packed by save and export`, not `discarded with the project`.
