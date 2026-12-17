# CLI-18: scenario files and `skate test`

Source: docs/audit/2026-12-16-testing-load.md §3, CLI-a. User reference: docs/scenarios.md.

## Shape

- One operation, `scenario.run` (editor/operations/ScenarioOps.kt), so the CLI (`skate op scenario.run`, alias
  `skate test`) and the MCP server (`scenario_run`) are generated from it (rule 15). The parity guard lists it under
  `designedOperations` (no editor command backs it).
- It runs nothing of its own: a headless scenario calls `scene.run` (QueryOps.sceneRun), a windowed one calls
  `project.play` (PlayOps.play). Scenario.kt holds the file model, the parser and the checks (pure, unit-tested).
- Failures are reported in the result's `errors` as `{path, line, message}`, which the CLI already prints as
  `path:line: message` with exit 1 (`OpResult.Ok.hasErrors`).

## Decisions taken (no human decision needed; revisit on review)

1. **JSON**, `<project>/Scenarios/**/*.scenario.json`: the project's other files are JSON, and the folder is outside
   `Assets/`, so scenarios are never packed. Line numbers come from a small locator over the text (JsonLineLocator),
   since kotlinx.serialization keeps no positions.
2. **Mode by key**: `frames` = headless (`scene.run`), `seconds` = windowed (`project.play`); both is an error.
   Windowed scenarios are skipped (reported, not failed) unless `windowed` / `--windowed`, so `skate test` needs no
   display by default and CI can run it as is.
3. **`expect` is an object** as in the audit: `positions` (min/max box with open `null` bounds, or `at` + `within`),
   `noErrors` (default true; ERROR logs and log lines with the word `FAIL`), `pass` (a log line with the word `PASS`
   and the text; matches the skate-testing convention `TEST Name: PASS`), `fpsLow1` (windowed only).
   `positions`/`track` in a windowed scenario are refused: `project.play` reports no positions.
4. **`images`** is accepted and reported as skipped until CLI-b defines the comparison.
5. **Kind `file`**: a windowed scenario writes `Captures/scenarios/...` and opens a window, so the operation is not
   in the read-only tool lists, as `project.play` and `scene.capture`.
6. Unknown input actions in a timeline fail the scenario at its `input` line (a typo in a scenario must not pass).

## Not in this task

Image baselines (CLI-b), the builder's scenario lane (TLG-d), the showcase scenarios (SMP-12) and the CI job (QA-b).
