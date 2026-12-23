# CLI-60: a label in the 3D world from the CLI and MCP

What changed: tests and documentation. The existing operations already add and edit a `WorldTextComponent`. In a checkout
that has CLI-60, run `tools/herdr/build.sh dist` and open a bash terminal where `skate` is that install (`bin/skate`,
see docs/cli.md).

1. Run `skate create Label --dir <folder>`. It prints the project folder; go into it.
2. Follow docs/cli.md, *Example: a label in the 3D world*: save the three lines as `label.jsonl`, then run the commands.
   The project's scene is `MainScene`, as in the example. Expected: every command exits 0, and the last one prints
   `"text":"Finish"`, `"size":0.8`, `"facing":"CAMERA"` and `"outline":0.6`.
3. Ask an AI tool connected to `skate-mcp` for the same label in a new project, then to save, close and open the project
   again and read the label with `entity_get`. Expected: the text and fields it set.
