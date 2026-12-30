# CLI-88: a dry run refuses an output folder it would not keep

What changed: with `--dry-run`, an operation that writes files (`scene.capture`, `scene.record`, `project.play`,
`project.export`, ...) refuses an `--out` or `--outputDir` folder that is inside the project but not in `Captures/` or
`Builds/`. Before, it named files that did not exist afterwards.

## Steps (Git Bash, with the `skate` CLI installed)

1. `skate create DryOut --dir /tmp/skate-dry`, then `cd /tmp/skate-dry/DryOut`.
2. `skate op scene.capture . --frames 2 --out .work/x --dry-run`. Expected: exit 1, `skate: scene.capture: a dry run cannot
   keep files in '.work/x'` (with `\` on Windows) and where to write instead. No `.work` folder.
3. The same with `--out Captures/x`. Expected: exit 0, and the image it names is in `Captures/x`.
4. The command of step 2 without `--dry-run`. Expected: exit 0, and the image it names is in `.work/x`.

## Run by the agent

The refusals (op and batch, relative and absolute folders) are covered by `OperationCommandsTest`. Steps 3 and 4 render an
image and were not run.
