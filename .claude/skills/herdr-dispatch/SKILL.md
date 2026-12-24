---
name: herdr-dispatch
description: Start, dispatch to, poll and read results from the Skate domain agents running in herdr, including how to handle blocked permission dialogs safely. Use when planning work, sending a task to a skate-* agent, or collecting DONE/BLOCKED/NEEDS results.
---

# Dispatch and collect with herdr

## Start agents

`tools/herdr/herd.sh --kind claude --no-lead --worktrees <domain...>` (idempotent; skips agents already running; without `--kind`/`--worktrees` it starts agents like the running herd, else as `tools/herdr/herd.conf` says: claude, worktrees). Worktrees live in `../skate-worktrees/<domain>` on branch `agents/<domain>`. Agent definitions come from `.github/agents/*.agent.md`; `tools/herdr/sync-agents.sh` generates `.claude/agents/`, `.opencode/agents/` and `.kiro/agents/` and mirrors `.github/skills` into `.claude/skills` and `.kiro/skills` (`herd.sh` runs it for non-Copilot kinds). Worktrees only contain committed files, so commit `.github/`, `.claude/`, `.opencode/agents/` and `.kiro/agents/` first; agents take them over when they merge landing at their next task. The script can exceed shell time limits, so start large batches in groups of 3 or fewer. `herd.sh` starts the `builder` pane before the domain agents (skip it with `--no-builder` only when debugging); without it every agent build exits 69.

## Dispatch

```bash
tools/herdr/dispatch.sh --await skate-<domain> "Work on **<ID>** (<title>; `issues show <ID>`). Follow your agent instructions. Acceptance: <Done when>. End with the DONE/BLOCKED status line."
```

Every new task starts with a fresh context (human, 2026-12-13, to save tokens): `dispatch.sh` sends `/clear`, waits for the agent to be idle, then sends the prompt, and refuses a working or blocked agent. The prompt must stand on its own: name the task ID, the branch state the agent needs (a commit to keep) and any decision it would otherwise remember. Use `dispatch.sh --await --keep` (same session) only for a follow-up on the task the agent just reported: an answer to its BLOCKED line, a fix after review, "Accepted. Land `<sha>`".

`dispatch.sh` refuses a new task (exit 2, it says why and what to do; TLG-184) for an agent whose work is not on landing or master, for anyone while 8 finished tasks wait to land, and for a seventh coding agent. Land or finish the work it names with `--keep`; do not work around the refusal. `--lost-work` is only for a P0 task that brings lost work back. Start a QA review's prompt with "Review ...": reviews pass. New tasks start from landing (`dispatch.sh` tells the agent), so do not write "merge master" in the prompt.

One job per agent at a time: one task, or two or three small tasks of that agent on the same code in one prompt (human, 2026-12-23), each ID with its own acceptance; expect one status line per ID. Mark each task first with `issues start <ID>` (assigns the prefix owner). Do not dispatch two tasks that touch the same files unless the agents use separate worktrees.

Before you dispatch, run the task checks in the lead's Rules: the Done when against the owner's paths, the artefacts the Do names exist, shared wiring is on landing before a fan-out.

`dispatch.sh --await` is the one dispatch command: run it in the background (Bash `run_in_background`). After the prompt it waits for the agent to start working, then for `done`/`blocked`, and prints only the `DONE`/`BLOCKED`/`NEEDS` lines written after your prompt (never older scrollback). Exit 0: status lines printed. Exit 3: the agent is blocked (a dialog; see *Blocked dialogs*), the screen tail is printed. An agent that ends its turn while its own background shell or monitor still runs (its footer shows `1 shell` or `2 shells, 1 monitor`) is not finished: the same `--await` keeps waiting and ends with exit 0 on its later status line, so start no second wait (TLG-181). Exit 4: it stopped without a status line and nothing of its own is left running; read its screen. Exit 5: the agent, or its background run, is still working when the wait runs out (`AWAIT_TIMEOUT_MS`, default 3 h; TLG-107): not a failure, so wait on it again with `herdr agent wait skate-<domain> --until done --until blocked` in the background, then read its status lines. Exit 1: the wait failed and the agent is not running. A status line names a task ID (`DONE TLG-107:`), a prefix (`NEEDS AST:`) or, for skate-integrator, `landing` (`DONE landing:`); leading spaces and the UI's bullet are ignored. A turn never ends with a dispatched agent that has no waiter. Never wait on a text pattern over its scrollback yourself: old status lines and the echo of your own prompt match it.

## Poll and read

- `herdr agent get skate-<domain> | jq -r '.result.agent.agent_status'` returns `working`, `blocked`, `idle` or `done`.
- `herdr agent wait skate-<domain> --until done --until blocked --timeout 900000`. Right after `agent prompt` the agent can still read `idle` for a moment, so `--until idle` may return before it has started; wait for `done`/`blocked`, or confirm it is `working` first.
- Long waits exceed a foreground Claude Code tool call (2 min default, 10 min max): pass a `timeout` on the Bash call or run the wait in the background.
- `herdr agent read skate-<domain> --source recent-unwrapped --lines 200 | grep -E 'DONE|BLOCKED|NEEDS'` works only when the agent is not blocked. When blocked use `--source visible`.
- Check that the DONE line names the task you dispatched; older lines stay in the scrollback.
- `BLOCKED <ID>: verification running` means the agent's own test job is still going: wait for its next status line. Do not send a prompt that changes its tree (merge, rebase, new task) until then.
- `BLOCKED <ID>: builder down`: restart the builder with `tools/herdr/herd.sh --builder-only` (or `tools/herdr/builder.sh serve` in the `builder` tab; a bare `herd.sh` also starts every missing agent, like the running herd, else as `tools/herdr/herd.conf` says), check `tools/herdr/build.sh ping`, then tell the agent to rerun. `BLOCKED <ID>: build host failure (<job id>)`: the builder already retried once; read `build.sh log <job id>` and the `builder` pane (an `ALERT` line names a foreign `--stop`), then have the agent rerun.

## Resume after an interruption

The backlog (`issues`) and the agent branches are written in separate steps, so an interrupted lead session can leave them disagreeing both ways. Before you plan new work:

1. `issues list -s doing` and, per agent, `herdr agent read` / `git -C ../skate-worktrees/<domain> log --oneline landing..HEAD`; also `tools/herdr/land.sh status` and `tools/herdr/train.sh status` (`train.sh run` picks up a batch that is out).
2. A `doing` task whose agent is idle in a fresh session with no commits for it was never dispatched: re-dispatch it.
3. A commit on an agent branch for a task still `todo` is finished but unrecorded work: review it (tests, diff), then `issues done` and have its agent land it.
4. Commits without a task-ID prefix hide work from step 3: before dispatching "start fresh", also search landing and the branch for the task's named symbols (`git log -S<symbol> --oneline`).
5. Report uncommitted changes in the lead checkout to the human; do not commit them blind.

## Blocked dialogs

Read the visible screen first. Approve (`herdr agent send-keys skate-<domain> enter`) only when the command is plainly within the dispatched task: edits and commits inside its own worktree, `git rebase` or `git merge` of branches named in the prompt, `tools/herdr/build.sh` builds and tests, read-only greps. Never approve a direct `gradlew`/`gradlew.bat` call, `gradlew --stop`, a commit with `--no-verify` (a refused hook is fixed by changing the content or the hook), or killing `java.exe`/Gradle processes: deny it and tell the agent to use `build.sh`. Never approve deleting outside the worktree, pushing, force operations, installing system packages, or anything touching credentials. Choose option 1 (once), never "don't ask again". If in doubt, ask the human.

Claude Code agents usually run in auto mode: most actions need no dialog, and the classifier denies risky ones itself, so a denial shows up in the agent's report rather than as a `blocked` state. Its dialogs offer `1. Yes`, `2. Yes, and don't ask again ...`, `3. No`; the same rule applies (option 1 only). `esc` cancels a dialog.

## Landing finished work (TLG-182)

The agent finishes and reports `DONE` with its sha, you review, you accept, the agent lands its own work on the local branch `landing`, and only then gets its next task. Accept in a `--keep` follow-up: "Accepted. Land `<sha>`: `tools/herdr/land.sh <sha>` (Bash timeout 600000; on exit 75 `land.sh wait <id>`)". Nothing is pushed and no CI runs. The agent may have started other work: only the commit it names lands, with the commits below it on its branch.

- `LANDED` (exit 0): the agent reports `DONE <ID>: landed <merge>` and is free for its next task. `tools/herdr/land.sh status` lists what is on landing and not on master.
- Exit 1, a conflict or a red check: the agent's to fix. It merges `landing` into its branch, fixes, runs `build.sh check`, commits and lands the new commit. landing did not change. A conflict in several agents' code comes back as `BLOCKED <ID>: landing conflict with <agent>`: send it to `skate-integrator`.
- Exit 3: the stop is set. `land.sh stop "<reason>"` blocks landings while a batch is red, `land.sh resume` opens them again; the red batch's own fix lands with `--fix`, which only you allow. `train.sh` sets the stop itself when a batch turns red and clears it when the batch is green.
- `land.sh revert <merge>` takes a landing off again. Its owner brings the work back with `git merge landing`, `git revert <the revert>`, the fix and a new landing.
- Exit 70 with "master conflicts with landing": have one agent merge `landing` and `master` on its branch, resolve, and land that.
- Never check `landing` out and never work in `../skate-worktrees/landing`: landings then refuse to run. Details: *Landing* in `tools/herdr/README.md`.

## Result handling

- `DONE`: when the line reports a green test run, skim the diff, `issues done <ID>` and send "Accepted. Land `<sha>`" (*Landing finished work*); rerun the tests (`tools/herdr/build.sh test --tests ...` from the agent's worktree) only when it names none or a failed one (human, 2026-12-13).
- `BLOCKED`: answer, or `issues block <ID> <reason>` and escalate.
- Questions for the human (GameEngine.md rule 11): domain agents never ask the human; their questions arrive in `BLOCKED` lines and in design notes (*Questions for the human*). Answer what you can; ask the rest yourself with the question tool (`AskUserQuestion` in Claude Code), one decision per question with the recommended option first, then relay the answer. An agent waiting on a question to the human breaks the rule: answer or relay it and remind the agent.
- `NEEDS <PREFIX>`: create it with `issues new <PREFIX> "title" -p P? -d DEPS -m "Do: ..." -m "Done when: ..."` and dispatch it when ready.
- Tests failing for reasons listed in `docs/bugs.md` are pre-existing and are not the agent's responsibility.
- All builds and tests go through `tools/herdr/build.sh` (skate-builder: 4 slots, serial GPU lane, full suite alone). Filtered runs: `build.sh test --tests "<pattern>"` (the root `:test`; `--module tools:cli` for the CLI). An agent's `build.sh gpu` names each test class (a package is refused), and its tests stop after 10 minutes on the GPU with the results of the classes that finished; `skate-integrator` keeps 30 minutes and runs the broad checks (TLG-175): never ask an agent for a whole GPU package. Exit 75 = still running (`build.sh wait <id>`), 69 = builder down, 70 = build host failure (not the agent's code). To check a project by eye: `build.sh run editor --project <dir> [--scene <name>] [--play] [--seconds 30]` opens that project (a folder with one `.skateproject`, relative to the worktree) instead of the editor's last one, enters Play on the default layout (the editor's settings and layout live in the job, never the human's) and returns screenshots (`--shot T`, `--video`); `run game --bin <game.bin>` runs an export (TLG-100, TLG-89). To hand an agent or a human the installed engine (no Gradle, no source): `build.sh dist` from that worktree installs it into `%LOCALAPPDATA%\skate-builder\dist\<worktree>` (replaced each run; stop any `skate-mcp` running from it first) and prints the paths of `skate.bat` and `skate-mcp.bat`, `skate --version` and the AI kit it carries; put its `bin` on the agent's `PATH` (TLG-109).
