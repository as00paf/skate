# Tests

The Tests window lists the scenarios of your project and runs them in a process of their own, as `skate test` does: with your project's code, and without freezing the editor. A scenario is a `*.scenario.json` file in the project's `Scenarios` folder that plays a scene for a few frames with some input, then checks what happened.

## What it shows

- **The list**: every scenario with its result, **PASS** or **FAIL**, or **SKIP** for a scenario that needs a game window (run it with `skate test --windowed`).
- **The details** of the selected scenario: each expectation with its line in the file and why it failed.
- **The compare sheet**: for a scenario with image expectations that failed, the baseline, the capture and the difference side by side.

## How to use it

1. Press **Alt+F9**, or open Tests from the View menu.
2. Click **Run All**, or select a scenario and click **Run**. Results appear one by one. **Stop** ends the run and keeps the results so far.
3. Click a scenario to read its result.
4. If a changed picture is intended, run `skate test --update-baselines` to accept it.

The tests run the saved files. When the project has unsaved changes, the window says so: save first to test them.

## Related windows

- [Console](console.md): the log of the scenario's run.
- [Project](project.md): where the Scenarios folder lives.
