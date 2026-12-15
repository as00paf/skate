---
name: skate-testing
description: "Testing a game headless: validate, `scene.run` with frames and a fixed time step, the project seed for repeatable runs, `logs.list` and a smoke run per scene. Use for checking that a change works, smoke runs and reading the logs. Not for fixing what a test finds (read the skill of that area)."
---

# Skate Testing

After every change run `skate validate .`; for gameplay, `skate run . --frames <n>` and then `skate op logs.list .`
with zero errors. Before trusting a check, break the thing it checks once and see it fail.

## References

- [`references/operations.md`](references/operations.md): Operations
