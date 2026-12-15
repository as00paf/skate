---
name: skate-operations
description: "How to drive the engine headless: `skate op`, `skate ops`, `skate batch`, operation kinds, `--dry-run`, JSONL batches, the MCP tools and reading results and errors. Use for finding the operation for a task and running operations from the shell or through MCP. Not for what a given area's operations mean (read that area's skill)."
---

# Skate Operations

`skate ops --grep <words>` finds the operations whose id, description or options contain every word (MCP:
`operations_search`); `skate ops --area <area>` lists an area's operations with their options; the operation index
below lists them all with the skill that documents each one. An MCP tool has the operation's id with `.` as `_` (`entity_get`).

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/operation-index.md`](references/operation-index.md): Operation index
