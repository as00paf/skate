# CLI-86: only JSON on the standard output of `skate run` and `skate-mcp`

In a terminal, in a project's folder:

1. `skate run . --frames 3 > out.json`. `out.json` starts with `{` and is valid JSON: no `Libbulletjme version ... initializing` line.
2. Add a Lua script with `function onCreate(ctx) print('hello') end` to an object of the scene, save, and run step 1 again.
   `hello` shows in the terminal (the error output) and is not in `out.json`.
3. Start `skate-mcp` from an MCP client, open the project and call `scene_run`. Every line of the server's standard output is a JSON-RPC
   reply.

Checked by the agent on the real processes: steps 1 and 2 by `StandardOutputCliTest`, step 3 by `StandardOutputMcpTest`
(on a new project).
