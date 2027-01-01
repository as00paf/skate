---
name: integrate-round
description: Send the work on the local branch landing to master as one batch with tools/herdr/train.sh, handle red CI, merge the pull request with gh when every check is green, and do the follow-up. Use when a batch is due or out, when its CI turned red, or after its merge; also for the human test checklist and Discord DMs.
---

# Send a batch to master

Run by `skate-lead`. Finished work is already on the local branch `landing`: the owner landed it after your review (`herdr-dispatch`, *Landing finished work*), merged, compiled, linted and checked with the guards and the affected tests. `tools/herdr/train.sh` sends landing to master, one pull request per batch; details in `tools/herdr/README.md`, *Batches to master*. Nobody merges agent branches by hand, and `skate-integrator` only keeps landing healthy: no batch waits for its GPU runs. Never force-push, never rewrite `master`, never check `landing` out. **Human testing is suspended until the backlog is done (human, 2026-12-11): merge each PR as soon as its CI passes; keep the test checklists.**

## Preconditions

- `gh auth status` succeeds. If not, run `gh auth login -h github.com -p https -w -s repo,workflow` in the background, read the one-time code from its output, and ask the human to enter it at https://github.com/login/device. Do not continue until it succeeds.
- Git identity is set repo-locally (`git config --local user.name` / `user.email`). If missing, ask the human; do not invent one.
- Every task on landing was reviewed (`tools/herdr/land.sh status` lists them).
- After an interrupted lead session, the backlog, landing and the branches have been reconciled (`herdr-dispatch`, "Resume after an interruption").

## Steps

1. **Run** `tools/herdr/train.sh run` in the background (Bash `run_in_background`). It waits until 8 tasks have landed or the oldest landing is 2 hours old (`--now` skips the wait), pushes that snapshot as `integration/<round>`, opens one PR to `master` and waits for CI. That size keeps a PR near 8–10 tasks (human, 2026-12-21). Agents land on meanwhile. Never push to the batch's branch by hand: each push is a CI run.
   Lines `not proven before CI: <task> ...; Jolt tests left to CI: <classes>` name landings whose Jolt tests Windows blocked (TLG-205): only this batch's CI runs them.
   When CI is red in one of those classes, look at these landings first.
2. **Green (exit 0).** When the batch changes `assets/Shaders` or the `android` module, first run `gh workflow run android-smoke.yml --ref integration/<round>` and wait for it: the PR's checks link no shader on a GL ES 3.0 driver. Read the PR's checks once more (`gh pr checks <n>`): merge only when every one has passed (or was skipped); the only failed ones you may pass over are those the green verdict lists by link, from a run that another run of the same commit replaced. Merge with the command it prints (`gh pr merge <n> --merge --match-head-commit <sha>`; never `--admin`, never squash). Then **verify** with `gh api repos/<owner>/<repo>/pulls/<n> -q .merged` that it returned `true`: `gh pr merge` can exit quietly without merging.
3. **Red (exit 1).** Landings are stopped, and it lists the failed checks and the batch's landings. Have the owner land the fix (`tools/herdr/land.sh <commit> --fix`, in a `--keep` prompt that names the failing test and message) or take the landing off (`tools/herdr/land.sh revert <merge>`), then run `tools/herdr/train.sh fix` in the background. A failure of GitHub's runner needs no fix: `gh run rerun <run> --failed`, then `train.sh run`. Failures listed in `docs/bugs.md` are known, but the check must still be green to merge.
4. **Exit 2** says what is missing (for example code on origin's master that the batch lacks: `land.sh master`, then `train.sh fix`); **3** landings are stopped and no batch is out; **70** git or GitHub failed: `train.sh run` goes on where it was; when it says `CANCELLED`, first look why and run the `gh run rerun <run>` it prints.

## After the merge

Only after a confirmed merge, in the main checkout:

1. `git pull --ff-only origin master`, then `tools/herdr/train.sh merged` (master goes back into landing, and the next batch may leave).
2. Run the `issues archive <IDs>` command that `train.sh merged` printed (the batch's tasks that are on master), never without IDs: the bare command also takes accepted tasks that are not on master yet. Commit it as `chore(backlog): ...` and push it to `origin/master` (fast-forward). Task state lives in the lead's checkout; only the lead changes tasks.
3. `tools/herdr/ci-red.py`: a red run on master becomes a fix for its owner.
4. `tools/herdr/graph.sh update` in the background (~2 min), and `tools/herdr/prune.sh` when no build is running.
5. **Delete merged branches** (human, 2026-11-29): the batch's `integration/<round>` locally and on the remote (`git push origin --delete integration/<round>`, `git branch -d`), plus any other merged non-`agents/*` branch. Keep `landing` and the `agents/<domain>` branches; agents take landing over at their next task.
6. Start the next `train.sh run`.

## Human test checklist

`train.sh` lists the batch's tasks and their `docs/testing` steps in the PR body. To edit an open PR's title or body use `gh api -X PATCH repos/{owner}/{repo}/pulls/<n> -f title=... -F body=@<file>`: `gh pr edit` fails on this repo (Projects classic deprecation).

The body lists tasks completed (IDs), test results, known pre-existing failures, and a human test checklist (what to run, what to look for). The checklist must be clear but concise: open with how to get the code: the directory to run from and the branch to check out there (e.g. `cd ../skate-worktrees/integration; git checkout integration/<round-name>`; the human's main checkout is on `master` and does not have the PR, and with two PRs open the integration worktree holds only one), then state once that every test starts from a NEW project (and the launch command), then at most 5-8 short numbered steps per task with the key expected result, focusing on the highest-risk checks. Do not over-detail. Per GameEngine.md rule 12, every item to test is already placed in `MainScene` (skateboarding-related) or the Feature Showcase scene: steps name the scene and object to look at and where it shows up (viewport, Play-only overlay, panel, hierarchy parent), and never ask the human to create game objects or components. Each step names an object or area that exists in that scene: grep the scene or sample generator before you write it, and list behaviour the scenes cannot show as covered by unit tests. Ask agents for brief steps in `docs/testing/<TASK-ID>.md` (max ~8 steps) and put only the short version in the PR body and the Discord DM.

## Discord DMs (two-way)

Use `tools/herdr/discord-dm.sh` (`send`, `read`, `wait`, `files`) to talk to the human by DM. `read` lists attachment names; `files <message-id> [dir]` downloads the attachments of one of the owner's messages (default `~/.cache/skate/discord/<id>`) and prints each saved path. It needs `DISCORD_TOKEN` and `DISCORD_USER_ID`, taken from the environment or, when unset, from `~/.config/skate/discord.env` (override with `SKATE_DISCORD_ENV`); never write either into the repo, messages or logs. The `discord` MCP server can only post to channels, so DMs always go through this script.

- **Notify** by DM when a batch is ready for testing (PR link, task IDs, test counts), when agents are blocked on a dialog you won't approve, and when a batch is merged.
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
