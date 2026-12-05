# TLG-33 — Build orchestrator for the herdr setup (`skate-builder`)

Request (human, 2026-12-05, skill review): parallel agents kill each other's builds. A single `gradlew --stop` kills
every daemon, and many concurrent compiles run the Kotlin daemon out of memory. One component should own every Gradle
run and the daemon lifecycle. Agents submit build/test requests; it queues them under a concurrency cap, runs them,
returns the results, and is the only thing allowed to stop or restart daemons.

Status: design only. No code before approval.

## 1. What goes wrong today (observations 0020, 0021, 0022, 0026, 0027, 0029)

Every agent runs `cmd.exe /c gradlew.bat ...` in its own worktree. All of them share one Windows `GRADLE_USER_HOME`.

| Failure | Mechanism | Cost seen in round 44 |
|---|---|---|
| `Gradle build daemon has been stopped: stop command received` | `--stop` stops **every** daemon in the shared home: other agents' runs, and the human's IDE daemons too. The prose rule "never run `gradlew --stop`" was broken in at least 6 sessions. The sender was never identified; it may have been an agent, the integrator or the IDE. | Hit by 7 agents, some twice in one task |
| `OutOfMemoryError: GC overhead limit exceeded` in `:compileKotlin` / `:compileTestKotlin` | 10–18 Gradle daemons busy at once ("17 busy Daemons could not be reused"). They all compile through one shared Kotlin daemon (same `kotlin.daemon.jvmargs`, so it is reused) or through a 2 GB Gradle heap. | Runs failed after 3–24 min |
| Half-initialised compiler: `NoClassDefFoundError: Could not initialize class ...FirErrors` | Kotlin daemon left broken by an earlier OOM | One 24-min run lost |
| Orphaned Windows JVMs, locked `build/test-results` | The WSL side was killed (a tool timeout, a `timeout` wrapper, a stopped background shell), but the Windows client and test executor kept running | Manual PowerShell kills |
| 23–25 min for one narrow test class across retries | All of the above | Repeated in most round-44 tasks |

Host (measured 2026-12-05): 63.5 GB RAM, 16 logical CPUs, Gradle 8.14. Per-build memory today:
`org.gradle.jvmargs=-Xmx2048m`, `kotlin.daemon.jvmargs=-Xmx3g`, test forks `maxHeapSize = 2G` ×
`maxParallelForks = cores/2 = 8`. One package-wide test run alone can therefore take 2 + 3 + 16 GB.

The interim fix (agent files, 2026-12-05) tells agents to rerun on `stop command received` and to rerun with `-Xmx4g`
on OOM. That treats the symptom and costs a rerun every time. Under the task-observer second-violation rule
(observation 0020), a rule broken twice needs a barrier, not more wording.

## 2. Decision summary (recommended; questions in §10)

1. `skate-builder` is a **deterministic script service, not an LLM agent**. It runs in its own herdr pane, started by
   `herd.sh` (Q1).
2. Agents call one shell command, `tools/herdr/build.sh`, instead of `cmd.exe /c gradlew.bat`. It works the same in
   Copilot, OpenCode, Claude Code, Kiro and agy, because every CLI has a shell tool.
3. The queue is a **file spool** in the WSL home: one JSON file per request, results written next to it. No sockets.
   It survives builder restarts.
4. The builder uses its **own Gradle home** (`GRADLE_USER_HOME=%USERPROFILE%\.gradle-skate-herd`). A `--stop` from
   anywhere else (the human's IntelliJ, a rogue agent) cannot reach the herd's daemons, and the herd cannot reach the
   human's (Q3).
5. **Concurrency cap with memory weights:** 3 build slots by default. Kotlin compiles **in-process** with a 4 GB
   Gradle heap per slot, so no Kotlin daemon is shared. The GPU lane is serial, and the full suite runs alone (Q4).
6. **Barrier:** a guard at the top of `gradlew.bat` refuses any run from a herd pane that does not come from the
   builder, `--stop` included. A Claude Code PreToolUse hook adds a second layer (Q2).
7. Herd infra failures (stop, OOM, broken compiler daemon, locked results) are **retried by the builder** and never
   reported to agents as their failures.

## 3. Components and wiring

| Path | What | Owner |
|---|---|---|
| `tools/herdr/build.sh` (new) | Client: validates and submits a request, waits, prints the result | TLG |
| `tools/herdr/builder.sh` (new; bash, with a small Python helper for JSON and JUnit XML, as `integrate.sh` already does) | Server: spool, scheduler, Gradle runner, failure classifier, daemon lifecycle | TLG |
| `tools/herdr/builder.test.sh` (new) | Offline tests: protocol, scheduling, retries and crash recovery against a fake Gradle (`SKATE_BUILDER_GRADLE=<script>`) | TLG |
| `tools/herdr/herd.sh` | Starts the builder pane in the `skate` workspace (tab `builder`, cwd = main checkout) before the agents. Idempotent: `build.sh ping` first. New flag `--no-builder`. Exports `WSLENV=HERDR_ENV/u` in agent panes so `gradlew.bat` sees `HERDR_ENV` | TLG |
| `tools/herdr/sync-agents.sh` | New guard, like the existing ones: refuse an agent file whose Build & test section still tells it to run `cmd.exe /c gradlew.bat` directly (except the documented escape hatch, §8) | TLG |
| `tools/herdr/integrate.sh` | `cmd.exe /c gradlew.bat test testGpu` → `build.sh full`; reads totals from the result file | TLG |
| `tools/herdr/README.md` | New "Builds" section | TLG |
| `.github/agents/*.agent.md` Build & test block, `herdr-dispatch` and `integrate-round` skills | Replace the gradlew commands, the rerun rules and the PowerShell executor kill with `build.sh` | lead (`NEEDS`) |
| `gradlew.bat` (guard, 4 lines) | Shared build file | human approval (Q2), then TLG or QA |
| `build.gradle.kts` (optional `-Pskate.testForks=N`) | Shared build file | human approval (Q5), then QA |

`skate-builder` is **not** in `ALL_DOMAINS` and has no `.agent.md`: it takes no tasks, so the sync and the lead's
agent table do not include it. `herd.sh` lists it in its startup output, and `herdr pane list` shows it like any pane.

## 4. Client: `tools/herdr/build.sh`

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.*" --tests "com.pafoid.skate.architecture.*"
tools/herdr/build.sh test --module tools:cli             # :tools:cli:test
tools/herdr/build.sh gpu  --tests "com.pafoid.skate.engine.render.*"   # testGpu lane (serial)
tools/herdr/build.sh compile                             # compileKotlin compileTestKotlin
tools/herdr/build.sh app                                 # installDist in a slot, then starts the editor OUTSIDE Gradle
tools/herdr/build.sh full                                # test testGpu: lead/integrator only, runs alone
tools/herdr/build.sh clean [--module m]                  # replaces ':<module>:clean' after stale classes
tools/herdr/build.sh wait <id> | status [<id>] | log <id> [--failed] | cancel <id> | ping
```

- **Worktree:** the git toplevel of the current directory. **Requester:** taken from the worktree
  (`skate-worktrees/<domain>` → `skate-<domain>`; main checkout → `skate-lead`; `integration` → `skate-integrator`).
  Agents never pass raw Gradle arguments. The verbs map to an allowlist of tasks (`test`, `testGpu`, `compileKotlin`,
  `compileTestKotlin`, `installDist`, `clean`, `jacocoTestReport`, `:tools:cli:*`, `:tools:mcp:*`) with `--tests`
  filters. `--stop`, `--no-daemon`, `-D`/`-P` heap flags and `--rerun-tasks` are refused (exit 2) with the reason.
  The builder sets the memory flags itself. `--rerun` is an allowed verb option that maps to `--rerun` on the test
  task.
- **Blocking with a bounded wait:** the client submits, prints `job <id> queued (position N)`, then blocks until the
  result or `--wait-max` (default 540 s, under Claude Code's 10-min tool limit). On timeout it exits 75 and prints
  `still running: tools/herdr/build.sh wait <id>`. **The job keeps running.** The builder owns the Windows process, so
  killing the client (tool timeout, Ctrl-C, a stopped background shell) no longer orphans JVMs. This replaces the
  current "run in the background, never end the turn while it runs" guidance with "call `wait` again".
- **Output:** a short summary to stdout: status, duration, failed test names with the first assertion line, `e:`
  compiler lines, JUnit totals, the log path. `log <id> --failed` prints the full failing sections.
- **Exit codes:** 0 passed · 1 build or test failure (the agent's code) · 2 request refused · 69 builder not running
  · 70 infra failure after retries (not the agent's code; report `BLOCKED`) · 75 still running.

## 5. Protocol (spool)

Spool root: `${SKATE_BUILDER_HOME:-$HOME/.skate-builder}` on the WSL filesystem (fast, atomic `mv`, shared by every
pane). Layout:

```
queue/<id>.json        request; the client writes .tmp and renames it in (atomic)
running/<id>.json      claimed by the builder (rename), plus windows_pid and slot
jobs/<id>/log.txt      full Gradle output
jobs/<id>/result.json  written last (tmp + rename), so its presence means the job is done
server.lock, server.pid, state.json (slots, queue, daemon health; read by `status`)
```

Request (`"v": 1`; the builder rejects unknown versions, because a worktree on an older branch carries an older
client):

```json
{"v":1,"id":"20261205-142233-tooling-7f3a","requester":"skate-tooling",
 "worktree":"/mnt/c/workspace/kotlin/skate-worktrees/tooling","lane":"unit",
 "tasks":[":test"],"tests":["com.pafoid.skate.game.samples.*"],"rerun":false,
 "priority":"normal","submitted":"2026-12-05T14:22:33Z"}
```

Result:

```json
{"v":1,"id":"…","status":"passed|failed|infra_failed|cancelled|timed_out",
 "exit":0,"attempts":1,"infra":["stop_command_received"],"queued_s":12,"run_s":95,
 "head":"9773a8c6","tree_at_start":"<hash of git status --porcelain + diff>","tree_changed":false,
 "totals":{"tests":214,"failures":0,"errors":0,"skipped":3},
 "failed":[{"test":"FeatureShowcaseTest > widget panel…","message":"…"}],
 "compile_errors":["e: file:///…/FeatureShowcase.kt:1022:5 …"],"log":"jobs/<id>/log.txt"}
```

- **The tree at run time is what gets tested**, not the tree at submission. The builder records `HEAD` and a hash of
  the working tree when the job starts and again when it ends. If they differ, `tree_changed: true` and the client
  prints a warning. This makes the existing rule ("a test result only describes the tree it started on")
  checkable.
- **One job per worktree at a time.** A second job from the same worktree waits behind the first: same build dir,
  same `test-results` lock. If the newer request is identical to one still in `queue/`, it replaces it, so retries do
  not pile up.
- Results are kept 24 h, then deleted by the builder.

## 6. Scheduling and daemon lifecycle

**Lanes and weights** (budget: `SKATE_BUILDER_SLOTS=3` weight units by default; 3 × ~8 GB stays well under the
63.5 GB host with 17 agent CLIs, the human's IDE and editor running; §9 measures it):

| Lane | Gradle invocation (by the builder) | Weight |
|---|---|---|
| `unit` (`test`, `compile`, `clean`, `app` build step) | `-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8 -Pkotlin.compiler.execution.strategy=in-process` (+ `-Pskate.testForks=2` if Q5 is approved) | 1 |
| `gpu` (`testGpu`) | same; at most one `gpu` job at a time (one GPU) | 1 |
| `full` (`test testGpu`, lead/integrator only) | same, forks uncapped | all 3: the builder stops admitting new jobs once a `full` job reaches the head, then runs it alone |

- **Order:** priority (`high` for the lead and integrator), then FIFO, with **at most one running job per requester**,
  so one agent's burst cannot take every slot. `status` shows the queue position and the median run time of the
  lane, so the lead can see contention without polling agents.
- **Why in-process Kotlin:** the OOMs came from many builds sharing one Kotlin daemon. With in-process compilation
  each slot compiles inside its own Gradle daemon, so memory is bounded per slot and one broken compiler cannot fail
  another slot. A warm Gradle daemon keeps compiler classes warm too. (0020 and 0026 used this flag successfully as
  a workaround.)
- **Daemons:** with at most 3 concurrent builds in the builder's own home, Gradle keeps at most ~3 warm daemons and
  reuses them. Nothing else uses that home, so nothing else can stop them.
- **Stop and restart is a builder-only maintenance step:** drain (finish the running jobs, hold the queue), run
  `gradlew --stop` in the builder's home, then resume. Triggers: two infra failures in a row on different jobs, a
  `FirErrors`/`Could not initialize class` signature, the lead asking (`build.sh daemons restart`, refused unless the
  requester is `skate-lead`), or the daemons' memory above a threshold.
- **Per-job wall-clock limit** (unit 30 min, gpu 30 min, full 120 min, configurable). When it is hit, the builder
  kills **that job's** Windows process tree (it recorded the PID; the fallback is the existing
  `Gradle Test Executor` + worktree-path match) and reports `timed_out`. No `timeout` wrapper on the WSL side, ever.
- **`app` lane:** rule 12 now asks agents to follow their testing steps in the real editor. `gradlew run` would hold
  a Gradle daemon and a slot for as long as the editor is open, so the builder runs `installDist` in a slot, frees
  the slot, then starts `build/install/skate/bin/skate.bat` from the worktree outside Gradle. That process belongs
  to the agent.

## 7. Failure classification and retries

The builder scans the log of every failed run. Infra signatures are retried; agents only see their own failures.

| Signature | Class | Builder action |
|---|---|---|
| `Gradle build daemon has been stopped: stop command received` | `stop_command_received` | Retry once immediately. It should no longer happen inside the builder's home; if it does, log it in `state.json` as an alert for the lead |
| `OutOfMemoryError: GC overhead limit exceeded`, `Not enough memory to run compilation`, `Java heap space` in a compile task | `compile_oom` | Retry once with `-Xmx6g`. A second OOM → `infra_failed`, and the alert says to lower the slot count |
| `Could not initialize class …FirErrors`, `NoClassDefFoundError` inside `org.jetbrains.kotlin` | `compiler_broken` | Drain, restart the daemons, retry once |
| `NoSuchMethodError` / `NoClassDefFoundError` in **test** output right after a branch update | `stale_classes` | Retry once with a `clean` of that module first (today's manual rule, automated) |
| `Unable to delete … test-results`, file locked | `locked_results` | Kill that worktree's orphaned executors, retry once |
| `Could not connect to the Gradle daemon`, `Timeout waiting to lock` | `daemon_unreachable` | Retry once after 30 s |

Anything else is the agent's result (`failed`, exit 1). Retries are listed in `result.json` (`attempts`, `infra`),
so the lead can spot a host problem from the results alone.

## 8. Barrier against direct Gradle runs

Prose was violated at least 6 times, so the rule needs enforcement that does not depend on each CLI's permission
system. That system differs between Copilot, OpenCode, Claude Code, Kiro and agy, and herd.sh starts Copilot with
`--allow-all`.

- **Primary (every CLI): a guard in `gradlew.bat`.** `herd.sh` exports `HERDR_ENV` to Windows through
  `WSLENV=HERDR_ENV/u` in every agent pane. The builder runs Gradle with `SKATE_BUILDER=1` (also via `WSLENV`). At
  the top of `gradlew.bat`:
  `if "%HERDR_ENV%"=="1" if not "%SKATE_BUILDER%"=="1" (echo Herd agents build through tools/herdr/build.sh ^(TLG-33^) & exit /b 1)`.
  This refuses `--stop` as well, because the guard runs before the Gradle client. The human's own shells, IntelliJ
  and CI never set `HERDR_ENV`, so they are unaffected. `gradle wrapper` regenerates `gradlew.bat` and would drop the
  guard, so `herd-setup.test.sh` asserts the guard is present.
- **Second layer (Claude Code only):** a PreToolUse hook in `.claude/settings.json` that rejects Bash commands
  matching `gradlew` when `HERDR_ENV=1`, with the same message. It fails earlier and more clearly, but only covers one
  CLI.
- **Escape hatch:** with the builder down and the human's consent, the lead may run
  `SKATE_BUILDER=1 cmd.exe /c gradlew.bat …`. It is documented once, in the lead's files only.

This stops accidents and habit, not deliberate bypass (an agent could unset `HERDR_ENV`). That is enough: every
recorded violation was habit or a stale instruction.

## 9. Failure modes of the builder itself

| Situation | Behaviour |
|---|---|
| Builder not running | The client fails at once with exit 69: `skate-builder is not running: report BLOCKED <task>: builder down`. The guard stops agents from falling back to gradlew. The lead restarts it with `herd.sh` (idempotent) |
| Two builders started | `flock` on `server.lock`; the second one exits with a message |
| Builder crashes or the pane closes mid-job | On restart it reads `running/`, kills each job's Windows tree (recorded PID, then the worktree-path match), and re-queues each job once (`attempts+1`) or reports `infra_failed`. The waiting clients just keep polling |
| Client killed or turn ended while waiting | The job continues. `wait <id>` picks up the result for 24 h. A job nobody reads is deleted |
| Agent edits the tree while its job is queued or running | It runs anyway. `tree_changed` warns. Agents should not edit while waiting, but the result says so if they did |
| Queue starvation of `full` | Admission stops when `full` reaches the head (§6) |
| One job hogs a slot (hung test) | Per-lane wall-clock limit, scoped kill, `timed_out` |
| Old client from a branch that predates a protocol change | `"v"` mismatch → refused with "merge master into your branch" |
| Windows sleep or reboot | Running jobs fail with `daemon_unreachable`. On resume the builder retries once, then reports `infra_failed` |
| Disk | Logs over 24 h are deleted. A dedicated home duplicates the dependency cache once (~1–3 GB); `GRADLE_RO_DEP_CACHE` pointing at the main home's cache avoids most of the download (Q3) |
| The human builds from IntelliJ during a round | Separate Gradle home, so they do not compete for daemons. They still compete for RAM; the slot count is the knob |
| Slot count wrong for the host | `SKATE_BUILDER_SLOTS` env var, read at builder start. Slice 1 measures peak memory per lane on the real host and sets the default from it |

## 10. Questions for the human

1. **Is `skate-builder` a script service or an LLM agent?**
   - **(Recommended) A deterministic script service** in its own herdr pane. It is fast (no LLM turn per build),
     free (no tokens), predictable, and many agents can wait on it at once.
   - An LLM agent prompted with `herdr agent prompt skate-builder "…"`. Every build would cost an LLM turn. Requests
     from 16 agents would pass through one conversation, and `herdr agent read` returns its *last* output, so
     concurrent requesters would read each other's results.
2. **How is direct Gradle use blocked?**
   - **(Recommended) A guard in `gradlew.bat`** (refuses herd panes unless the builder runs it), plus a Claude Code
     hook as a second layer. Works in every CLI and blocks `--stop`.
   - Per-CLI deny rules only (Claude hook, OpenCode permission config, Copilot `--deny-tool`). No change to a shared
     build file, but coverage differs by CLI and Kiro/agy may have no equivalent.
   - Instructions only. This is the current state, and it has failed 6+ times.
3. **Does the herd get its own Gradle home?**
   - **(Recommended) Yes**: `%USERPROFILE%\.gradle-skate-herd`, sharing the dependency cache read-only through
     `GRADLE_RO_DEP_CACHE`. Herd and IDE daemons can never stop each other; costs ~1–3 GB of disk.
   - No: share `%USERPROFILE%\.gradle` with the human's IDE. Less disk, but an IDE `--stop` or a daemon refresh still
     kills herd builds.
4. **Concurrency default?**
   - **(Recommended) 3 slots**, in-process Kotlin with a 4 GB heap per slot, serial GPU lane, full suite exclusive.
     The default gets tuned from slice 1's measurements.
   - 2 slots: safer on memory, longer queues.
   - 4 slots: shorter queues, risks OOM again when package-wide test runs use 8 forks of 2 GB.
5. **May the builder cap test forks for agent runs?** This needs a small `build.gradle.kts` change:
   `maxParallelForks` reads `-Pskate.testForks`, default unchanged.
   - **(Recommended) Yes**: agent runs use 2 forks; the full suite and CI keep `cores/2`.
   - No: agent runs keep 8 forks × 2 GB, so the slot count has to stay at 2.

## 11. Slices (each ≤ 15 files)

1. **Builder core (TLG):** `build.sh`, `builder.sh`, `builder.test.sh` with fake Gradle; `herd.sh` starts the pane;
   README section. Measure peak memory per lane on the host with real jobs and set the slot default from it.
   Agents keep the old instructions until slice 2, so this slice can be tried by one agent first.
2. **Switch the herd (TLG + lead):** `integrate.sh` → `build.sh full`; the sync-agents guard; the lead updates the
   agent Build & test block and the `herdr-dispatch` / `integrate-round` skills (`NEEDS` lead).
3. **Barrier (after Q2 and Q3):** the `gradlew.bat` guard and its test, `WSLENV` export in `herd.sh`, the Claude
   hook, the dedicated Gradle home.
4. **Fork cap (after Q5, QA):** `-Pskate.testForks` in `build.gradle.kts`.

## 12. Not in scope

- CI (GitHub Actions runs Gradle directly; no herd there).
- The human's own builds outside herd panes.
- Remote or distributed build caches.
