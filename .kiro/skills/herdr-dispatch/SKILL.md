---
name: herdr-dispatch
description: Start, dispatch to, poll and read results from the Skate domain agents running as herdr-core (hc) terminals, including how to handle blocked permission dialogs safely. Use when planning a round, sending a task to a skate-* agent, or collecting DONE/BLOCKED/NEEDS results.
---

# Dispatch and collect with herdr-core (hc)

## Start agents

`tools/herdr/herd.sh --no-lead --worktrees <domain...>` (idempotent; skips terminals already live; `--kind` defaults to `claude`). Each agent is a kept hc terminal named `skate-<domain>` with no parent, so it outlives the shell that started it; the human can open it from the herdr phone app or `hc attach skate-<domain>` (ctrl+\\ detaches). Worktrees live in `../skate-worktrees/<domain>` on branch `agents/<domain>`. Agent definitions come from `.github/agents/*.agent.md`; `tools/herdr/sync-agents.sh` generates `.claude/agents/`, `.opencode/agents/` and `.kiro/agents/` and mirrors `.github/skills` into `.claude/skills` and `.kiro/skills` (`herd.sh` runs it for non-Copilot kinds). Worktrees only contain committed files, so commit `.github/`, `.claude/`, `.opencode/agents/` and `.kiro/agents/` first, and merge master into the agent branches. `herd.sh` starts the `skate-builder` terminal before the domain agents (skip it with `--no-builder` only when debugging); without it every agent build exits 69.

## Dispatch

```bash
hc send skate-<domain> "Work on **<ID>** (<title>; `issues show <ID>`). Follow your agent instructions. Acceptance: <Done when>. End with the DONE/BLOCKED status line."
```

One task per agent at a time. Mark the task first with `issues start <ID>` (assigns the prefix owner). Do not dispatch two tasks that touch the same files unless the agents use separate worktrees.

## Poll and read

- `hc get skate-<domain> --json | jq -r '.status.state'` returns `working`, `blocked`, `idle` or `done` (the agent reports it; `.status.msg` says what a block is about). `hc ls` lists them all.
- `hc wait skate-<domain> --timeout 3600` returns when it stops working (done, idle, blocked, error or exit) or checks in at the timeout with the agent still working: loop on it. `hc send ... --wait` waits for the turn that send started.
- Long waits exceed a foreground Claude Code tool call (2 min default, 10 min max): pass a `timeout` on the Bash call or run the wait in the background.
- `hc read skate-<domain> --lines 200 | grep -E 'DONE|BLOCKED|NEEDS'` (screen plus history; works while blocked too).
- Check that the DONE line names the task you dispatched; older lines stay in the scrollback.
- `BLOCKED <ID>: verification running` means the agent's own test job is still going: wait for its next status line. Do not send a prompt that changes its tree (merge, rebase, new task) until then.
- `BLOCKED <ID>: builder down`: restart the builder (`tools/herdr/herd.sh`, idempotent, or `hc attach skate-builder` to look), check `tools/herdr/build.sh ping`, then tell the agent to rerun. `BLOCKED <ID>: build host failure (<job id>)`: the builder already retried once; read `build.sh log <job id>` and `hc read skate-builder --lines 200` (an `ALERT` line names a foreign `--stop`), then have the agent rerun.

## Resume after an interruption

The backlog (`issues`) and the agent branches are written in separate steps, so an interrupted lead session can leave them disagreeing both ways. Before planning a new round:

1. `issues list -s doing` and, per agent, `hc read` / `git -C ../skate-worktrees/<domain> log --oneline master..HEAD`.
2. A `doing` task whose agent is idle in a fresh session with no commits for it was never dispatched: re-dispatch it.
3. A commit on an agent branch for a task still `todo` is finished but unrecorded work: verify it (tests, diff), then `issues done`.
4. Commits without a task-ID prefix hide work from step 3: before dispatching "start fresh", also search master and the branch for the task's named symbols (`git log -S<symbol> --oneline`).
5. Report uncommitted changes in the lead checkout to the human; do not commit them blind.

## Blocked dialogs

Read the visible screen first. Approve (`hc keys skate-<domain> enter`) only when the command is plainly within the dispatched task: edits and commits inside its own worktree, `git rebase` or `git merge` of branches named in the prompt, `tools/herdr/build.sh` builds and tests, read-only greps. Never approve a direct `gradlew`/`gradlew.bat` call, `gradlew --stop`, or killing `java.exe`/Gradle processes: deny it and tell the agent to use `build.sh`. Never approve deleting outside the worktree, pushing, force operations, installing system packages, or anything touching credentials. Choose option 1 (once), never "don't ask again". If in doubt, ask the human.

Claude Code agents usually run in auto mode: most actions need no dialog, and the classifier denies risky ones itself, so a denial shows up in the agent's report rather than as a `blocked` state. Its dialogs offer `1. Yes`, `2. Yes, and don't ask again ...`, `3. No`; the same rule applies (option 1 only). `esc` cancels a dialog.

## Result handling

- `DONE`: verify by running the task's tests with `tools/herdr/build.sh test --tests ...` (from the agent's worktree) and skimming the diff, then `issues done <ID>`.
- `BLOCKED`: answer, or `issues block <ID> <reason>` and escalate.
- Questions for the human (GameEngine.md rule 11): domain agents never ask the human; their questions arrive in `BLOCKED` lines and in design notes (*Questions for the human*). Answer what you can; ask the rest yourself with the question tool (`AskUserQuestion` in Claude Code), one decision per question with the recommended option first, then relay the answer. An agent waiting on a question to the human breaks the rule: answer or relay it and remind the agent.
- `NEEDS <PREFIX>`: create it with `issues new <PREFIX> "title" -p P? -d DEPS -m "Do: ..." -m "Done when: ..."` and dispatch it when ready.
- Tests failing for reasons listed in `docs/bugs.md` are pre-existing and are not the agent's responsibility.
- All builds and tests go through `tools/herdr/build.sh` (skate-builder: 3 slots, serial GPU lane, full suite alone). Filtered runs: `build.sh test --tests "<pattern>"` (the root `:test`; `--module tools:cli` for the CLI). Exit 75 = still running (`build.sh wait <id>`), 69 = builder down, 70 = build host failure (not the agent's code).
