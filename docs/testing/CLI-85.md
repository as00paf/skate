# CLI-85: an error in a batch says which line failed

In a project whose scene is `MainScene`:

1. Write `b.jsonl` with these three lines:

   ```
   {"op": "entity.create", "args": {"scene": "MainScene", "name": "FromBatch"}}

   {"op": "entity.get", "args": {"scene": "MainScene", "path": "B9"}}
   ```

   `skate batch . b.jsonl` prints the result of line 1, then
   `skate: b.jsonl:3: entity.get: Entity 'B9' not found in scene 'MainScene'`. The scene file is unchanged.
2. Change `entity.get` to `entity.gett` and run it again. It prints only
   `skate: b.jsonl:3: Unknown operation 'entity.gett' (see 'skate ops')`: line 1 did not run. The exit code is 2.
3. `skate op entity.get . --scene MainScene --path B9` still gives the message without a file name.

The MCP server has no batch tool: each call gets its own answer, so nothing changes there.

Checked by the agent: steps 1 and 2 by `OperationCommandsTest`, with the Feature Showcase project.
