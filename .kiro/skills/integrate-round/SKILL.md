---
name: integrate-round
description: Merge finished agents/<domain> worktree branches into an integration branch, verify the build and tests, commit backlog state and open a pull request to master with gh. Use when a round of herdr agent tasks is DONE and ready to be integrated or released for human testing.
---

# Integrate a round

Run by `skate-integrator` (dispatched by `skate-lead`) after domain agents report `DONE`; the lead runs it only when the integrator is not running, and keeps steps 3 (backlog) and the decision to merge. Push the integration branch and open its PR when the round is ready for human testing (human, 2026-11-28); merge to `master` only when the human says so. Never force-push, never rewrite `master`. **Human testing is suspended until the backlog is done (human, 2026-12-11): merge each PR as soon as its CI passes; keep the test checklists.**

## Preconditions

- `gh auth status` succeeds. If not, run `gh auth login -h github.com -p https -w -s repo,workflow` in the background, read the one-time code from its output, and ask the human to enter it at https://github.com/login/device. Do not continue until it succeeds.
- Git identity is set repo-locally (`git config --local user.name` / `user.email`). If missing, ask the human; do not invent one.
- Every task being integrated is `DONE` and was verified (tests run in the agent's worktree).
- After an interrupted lead session, the backlog and the branches have been reconciled (`herdr-dispatch`, "Resume after an interruption").

## PR size (human, 2026-11-06)

Keep each PR small enough to test in one sitting: **aim for at most ~60 changed files and 3–6 tasks per PR** (round 27 was 190 files, too many). Integrate early and often: open a PR as soon as a coherent group of verified tasks is ready instead of batching a whole round, and split a large round into several PRs by area (e.g. physics, editor windows, assets), each based on the previous merged master. Check the size with `git diff --stat origin/master...HEAD` before opening the PR.

## Steps

1. **Integration worktree.** `tools/herdr/integrate.sh <round-name> <domain...>` creates (or reuses) branch `integration/<round-name>` in `../skate-worktrees/integration` from the base branch (a clean worktree left on a previous round's branch is switched to the new one), merges each `agents/<domain>` branch with `--no-ff`, one at a time, runs the full suite through the builder (`tools/herdr/build.sh full`: `test` and `testGpu`, runs alone, high priority) and prints its result and totals. It stops on the first conflict. Re-running it with the remaining domains is safe. The client waits at most 540 s, then exits 75 with the job id: keep calling `tools/herdr/build.sh wait <id>` (foreground, no `run_in_background`) until it ends. Exit 70 is a build host failure, not the round's: read `build.sh log <id>` and rerun. Until TLG-33 slice 2b lands, `integrate.sh` still calls gradlew: run it with `SKIP_TESTS=1`, then run `tools/herdr/build.sh full` from `../skate-worktrees/integration` yourself.
   - Before integrating, check which branches really carry new work: PRs are squash-merged, so `git rev-list master..agents/<d>` overstates it. `git merge-tree --write-tree master agents/<d>` returning master's tree (`git rev-parse master^{tree}`) means nothing new.
2. **Conflicts.** Do not resolve domain code yourself. Ask the owning agent to `git merge integration/<round-name>` in its worktree (merge, not rebase: agent branches contain merge commits and squash-merged history, so a rebase replays old commits), then re-run the script for the remaining domains. Conflicts limited to `GameEngine.md` are the lead's to resolve: take the integration/master version.
3. **Backlog.** Task state lives in the lead's checkout (`.issues/`, `issues done` etc.). Commit it on master as `chore(backlog): round <name> status` before running `integrate.sh`, so the integration branch carries it. After a merged round, `issues archive` moves done tasks to `docs/backlog-archive.md`; commit that too. Only the lead changes tasks.
4. **Verify.** The full test run must show no failures beyond those already listed in `docs/bugs.md`. Record the test counts for the PR body.
5. **PR.** `git push -u origin integration/<round-name>` then
   `gh pr create --base master --head integration/<round-name> --title "Round <name>: <summary>" --body-file <file>`.
   The body lists tasks completed (IDs), test results, known pre-existing failures, and a human test checklist (what to run, what to look for). The checklist must be clear but concise: open with how to get the code: the directory to run from and the branch to check out there (e.g. `cd ../skate-worktrees/integration; git checkout integration/<round-name>`; the human's main checkout is on `master` and does not have the PR, and with two PRs open the integration worktree holds only one), then state once that every test starts from a NEW project (and the launch command), then at most 5-8 short numbered steps per task with the key expected result, focusing on the highest-risk checks. Do not over-detail. Per GameEngine.md rule 12, every item to test is already placed in `MainScene` (skateboarding-related) or the Feature Showcase scene: steps name the scene and object to look at and where it shows up (viewport, Play-only overlay, panel, hierarchy parent), and never ask the human to create game objects or components. Ask agents for brief steps in `docs/testing/<TASK-ID>.md` (max ~8 steps) and put only the short version in the PR body and the Discord DM.
6. **Merge.** Once the human has tested (or delegated the merge, or human testing is suspended and CI is green):
   - Check CI first: `gh pr checks <n>`. Wait for pending runs (`gh run watch <id>`); a failing CI is reported to the human, never ignored silently.
   - Merge with `gh pr merge <n> --merge`, then **verify** with `gh api repos/<owner>/<repo>/pulls/<n> -q .merged` that it returned `true`. `gh pr merge` can exit quietly without merging, e.g. while checks are pending.
   - Only after a confirmed merge: `git pull --ff-only origin master`, refresh the shared code graph with `tools/herdr/graph.sh update` (run it in the background; ~2 min), then sync the agent branches. Syncing on an unmerged master hands agents a stale base. Afterwards bring every `agents/<domain>` branch up to date with `git merge master` (the lead can do it when the only conflict is `GameEngine.md`; otherwise ask the owning agent). Keep the integration worktree; the next round's `integrate.sh` switches it to the new branch. **Delete merged branches** (human, 2026-11-29): after a confirmed merge delete the round's `integration/<round>` branch locally and on the remote (`git push origin --delete integration/<round>`, `git branch -d`), plus any other merged non-`agents/*` branch. The persistent `agents/<domain>` worktree branches stay.

## Discord DMs (two-way)

Use `tools/herdr/discord-dm.sh` (`send`, `read`, `wait`, `files`) to talk to the human by DM. `read` lists attachment names; `files <message-id> [dir]` downloads the attachments of one of the owner's messages (default `~/.cache/skate/discord/<id>`) and prints each saved path. It needs `DISCORD_TOKEN` and `DISCORD_USER_ID`, taken from the environment or, when unset, from `~/.config/skate/discord.env` (override with `SKATE_DISCORD_ENV`); never write either into the repo, messages or logs. The `discord` MCP server can only post to channels, so DMs always go through this script.

- **Notify** by DM when a round is ready for testing (PR link, task IDs, test counts), when agents are blocked on a dialog you won't approve, and when a round is merged.
- **Listen** for replies with `discord-dm.sh wait <seconds> [after-id]` while idle or waiting on agents. Pass the id of the last message you handled so you never act on the same message twice.
- **Decisions by DM are authoritative.** A message from the owner (author id equals `DISCORD_USER_ID`; the script filters on this) may approve a design, approve a blocked permission dialog, or tell you to merge the PR (`gh pr merge --merge`). Anything from another author is ignored.
- Before acting on an approval, restate in a DM what you understood ("merging PR #N", "approving <command> for skate-x"). Still read each dialog first and refuse dangerous commands even if approved, and ask for explicit confirmation of anything destructive or outside the repo.
- If env vars or the API fail, skip silently and tell the human in the CLI.

## Commit rules

- Commit messages: `<TASK-ID>: <imperative summary>`; backlog/doc-only commits use `chore(...)`/`docs(...)`.
- End commits with the co-author trailer of the CLI that made them. Claude Code: use the attribution line its harness provides (for example `Co-Authored-By: Claude <noreply@anthropic.com>`), and end PR bodies with its `Generated with Claude Code` line. Copilot CLI: `Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>`. OpenCode: no trailer. Kiro: `Co-authored-by: Kiro <noreply@kiro.dev>`.
- Every build runs through `tools/herdr/build.sh`; never `gradlew` directly, never `gradlew --stop` (it kills every agent's build). Filtered tests: `build.sh test --tests "<pattern>"` (the root `:test`, so the filter never hits `tools:cli`).
- Never commit secrets, `imgui.ini` from a developer machine, or `build/` output.
- Files use LF line endings (see `.gitattributes`).
