# SMP-7: prose for five kit skills (slice SMP-b of CLI-5)

Skills: `skate-game-ui`, `skate-animation`, `skate-audio`, `skate-ship`, `skate-testing`. The other five and the
`AGENTS.md` hub are SMP-6.

Checked headless by `AiKitSyncTest` (operation ids and `ctx.` members named in the prose exist, at most 200 lines
per skill, golden copy `docs/ai-kit/` current) and `AiKitWorkedExamplesTest`. That test runs every `jsonl` worked
example of the five skills, line by line, as a `skate batch` file on a new Empty-template project, and checks that
the testing skill's smoke run logs no error.

1. Read the rendered skills on GitHub or locally in `docs/ai-kit/_claude/skills/skate-<name>/SKILL.md`. Each one has
   a description with `Use for` and `Not for`, the concepts, the steps, a worked example and common mistakes, with
   no `{{` left in it.
2. Optional, on a real project: `skate create Demo --dir <folder> --ai-files`, then from the project folder copy one
   worked example into `example.jsonl` (`skate-game-ui`'s HUD example: first add its two strings to
   `Assets/strings.properties`) and run
   `skate batch . example.jsonl`. Every line prints a JSON result and the command exits 0. Open the project in the
   editor: `MainScene` shows `Canvas/ScoreText` in the top-right corner and `Canvas/TitleText` centred, showing
   "Score  0" and "My Game".

Not run by the agent: step 2 in the editor (no GUI here). The same batch lines are run by `AiKitWorkedExamplesTest`.
