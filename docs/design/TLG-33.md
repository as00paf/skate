# TLG-33 — Build orchestrator for the herdr setup (`skate-builder`)

Request (human, 2026-12-05, skill review): parallel agents kill each other's builds. A single `gradlew --stop` kills
every daemon, and many concurrent compiles run the Kotlin daemon out of memory. One component should own every Gradle
run: agents submit build/test requests, it queues them under a concurrency cap, runs them and returns the results.

Status: **approved with changes (human, 2026-12-05)**, see §10. Slices 1 and 4 are implemented; slice 2 is with the
lead.

## 1. What goes wrong today (observations 0020, 0021, 0022, 0026, 0027, 0029)

Every agent runs `cmd.exe /c gradlew.bat ...` in its own worktree. All of them share one Windows `GRADLE_USER_HOME`.

| Failure | Mechanism | Cost seen in round 44 |
|---|---|---|
| `Gradle build daemon has been stopped: stop command received` | `--stop` stops **every** daemon in the shared home: other agents' runs, and the human's IDE daemons too. The prose rule "never run `gradlew --stop`" was broken in at least 6 sessions. The sender was never identified; it may have been an agent, the integrator or the IDE. | Hit by 7 agents, some twice in one task |
| `OutOfMemoryError: GC overhead limit exceeded` in `:compileKotlin` / `:compileTestKotlin` | 10–18 Gradle daemons busy at once ("17 busy Daemons could not be reused"). They all compile through one shared Kotlin daemon (same `kotlin.daemon.jvmargs`, so it is reused) or through a 2 GB Gradle heap. | Runs failed after 3–24 min |
| Half-initialised compiler: `NoClassDefFoundError: Could not initialize class ...FirErrors` | Kotlin daemon left broken by an earlier OOM | One 24-min run lost |
| Orphaned Windows JVMs, locked `build/test-results` | The WSL side was killed (a tool timeout, a `timeout` wrapper, a stopped background shell), but the Windows client and test executor kept running | Manual PowerShell kills |
| 23–25 min for one narrow test class across retries | All of the above | Repeated in most round-44 tasks |

Host (measured 2026-12-05): 63.5 GB RAM, 16 logical CPUs, Gradle 8.14. Per-build memory before this task:
`org.gradle.jvmargs=-Xmx2048m`, `kotlin.daemon.jvmargs=-Xmx3g`, test forks `maxHeapSize = 2G` ×
`maxParallelForks = cores/2 = 8`. One package-wide test run alone could take 2 + 3 + 16 GB.

## 2. Decisions

1. `skate-builder` is a **deterministic script service, not an LLM agent**. It runs in its own herdr pane (tab
   `builder`), started by `herd.sh`.
2. Agents call one shell command, `tools/herdr/build.sh`, instead of `cmd.exe /c gradlew.bat`. It works the same in
   Copilot, OpenCode, Claude Code, Kiro and agy, because every CLI has a shell tool.
3. The queue is a **file spool** in the WSL home: one JSON file per request, results written next to it. No sockets.
   It survives builder restarts.
4. **One shared Gradle home** (`%USERPROFILE%\.gradle`), as today. The builder never runs `--stop` itself. A
   foreign `--stop` (the IDE, or an agent that breaks the rule) is detected in the run's log and retried; see §8.
5. **Concurrency cap:** 3 slots. Kotlin compiles **in-process** with a 4 GB Gradle heap per run, so no Kotlin
   daemon is shared. The GPU lane is serial; the full suite runs alone. Agent runs use 2 test forks
   (`-Pskate.testForks=2`); the full suite and CI keep `cores/2`.
6. **No technical barrier:** no `gradlew.bat` guard and no Claude hook. The rule is written in every agent file:
   build only through `tools/herdr/build.sh`, never run Gradle directly, never `--stop`.
7. Build host failures (stop, OOM, broken compiler daemon, locked results, stale classes) are **retried by the
   builder** and never reported to agents as their own failures.

## 3. Components and wiring

| Path | What | Owner | Status |
|---|---|---|---|
| `tools/herdr/builder.py` | Client and server in one stdlib-only Python 3 file: spool, scheduler, Gradle runner, failure classifier, result summary | TLG | slice 1 ✔ |
| `tools/herdr/build.sh` | Client entry point for agents (`exec python3 builder.py "$@"`) | TLG | slice 1 ✔ |
| `tools/herdr/builder.sh` | `builder.sh serve`: the server, in the foreground of the `builder` pane | TLG | slice 1 ✔ |
| `tools/herdr/builder_test.py`, `builder.test.sh` | Offline tests against a fake Gradle (`SKATE_BUILDER_GRADLE`) and a fake kill command (`SKATE_BUILDER_KILL`) | TLG | slice 1 ✔ |
| `tools/herdr/herd.sh` | Starts the builder pane before the domain agents, unless `build.sh ping` says one is already running; `--no-builder` skips it; requires `python3` | TLG | slice 1 ✔ |
| `tools/herdr/README.md` | "Builds (skate-builder)" section | TLG | slice 1 ✔ |
| `build.gradle.kts` | `maxParallelForks` reads `-Pskate.testForks`; default unchanged | TLG (approved, Q5) | slice 4 ✔ |
| `.github/agents/*.agent.md` Build & test block; `herdr-dispatch` and `integrate-round` skills | Replace the gradlew commands, rerun rules and PowerShell executor kill with `build.sh` | lead | slice 2 (text in the TLG-33 result) |
| `tools/herdr/integrate.sh` | `cmd.exe /c gradlew.bat test testGpu` → `build.sh full` with a wait-on-75 loop (`WAIT_MAX`); main checkout from `--git-common-dir` (TLG-36); `integrate.test.sh` | TLG | slice 2b ✔ |
| `tools/herdr/sync-agents.sh` | Refuse an agent file whose Build & test names `gradlew` outside a "never" sentence or lacks `tools/herdr/build.sh` (no section: whole file); `sync-agents.test.sh` | TLG | slice 2b ✔ |
| `tools/herdr/builder.py` | `--rhi vulkan\|gl`, `--ci`, `--profile` (JFR): per-request test environment through `WSLENV` | TLG | slice 2b ✔ |

`skate-builder` is **not** in `ALL_DOMAINS` and has no `.agent.md`: it takes no tasks.

## 4. Client: `tools/herdr/build.sh`

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.*" --tests "com.pafoid.skate.architecture.*"
tools/herdr/build.sh test --module tools:cli             # :tools:cli:test
tools/herdr/build.sh gpu  --tests "com.pafoid.skate.engine.render.*"   # :testGpu (serial lane)
tools/herdr/build.sh compile [--module M]                # compileKotlin compileTestKotlin
tools/herdr/build.sh clean [--module M]                  # replaces ':<module>:clean' after stale classes
tools/herdr/build.sh full                                # test testGpu; runs alone
tools/herdr/build.sh wait <id> | status [<id>] | log <id> [--failed] | cancel <id> | ping
tools/herdr/build.sh test|gpu|full [--rhi vulkan|gl] [--ci]            # slice 2b: SKATE_RHI, CI for the test JVM
tools/herdr/build.sh test|gpu --profile --tests "…"                     # slice 2b: JFR into build/jfr/<job id>/
```

- **Test environment (slice 2b):** the builder starts Gradle with its own environment, so a client-side variable never
  reached the test JVM. The request carries `env` (`SKATE_RHI`, `CI`) and `profile`; the builder adds them to the
  Gradle process and lists their names in `WSLENV` (bare names: on this host a `/u` flag drops the variable, checked
  with `cmd.exe /c set`). The Gradle daemon takes the client's environment for each build, and test JVMs inherit it.
  `--profile` sets `JAVA_TOOL_OPTIONS=-XX:StartFlightRecording=filename=<dir>\,dumponexit=true,settings=profile`
  (one file per JVM), adds `--no-daemon` so no recording daemon stays behind for other builds, and implies `--rerun`.
  `env` and `profile` are part of the request key. They are optional fields of protocol v1 (an older request has
  neither).
- **Worktree:** the git toplevel of the current directory. **Requester:** taken from the worktree
  (`skate-worktrees/<domain>` → `skate-<domain>`; `skate-worktrees/integration` → `skate-integrator`; anything else
  → `skate-lead`). The lead and the integrator get high priority.
- **Allowlist:** agents never pass Gradle arguments. The verbs map to fixed tasks with `--tests` filters (pattern
  characters `[A-Za-z0-9_.*$ -]`) and `--rerun`. Any other option (`--stop`, `--no-daemon`, `-D…`, `-P…`) or raw task
  (`run`, `runGame`, `installDist`, …) is refused with exit 2. **No launch verb:** agents never start the editor or
  the game on the human's machine (lead rule, master a8a63863); they check their `docs/testing` steps with headless
  tests and by reading them against the code.
- `full` is open to every requester (the agent rules allow the full suite when a change touches shared build files);
  it waits until every slot is free and runs alone.
- **Bounded wait:** the client submits, prints the job id, then blocks until the result or `--wait-max` (default
  540 s, under Claude Code's 10-min tool limit). On timeout it exits 75 with `still running: tools/herdr/build.sh wait
  <id>`. **The job keeps running.** The builder owns the process, so killing the client no longer orphans JVMs.
- **Output:** status, duration, queue time, attempts and retried host failures; JUnit totals; `FAILED <class> >
  <test>: <first message line>`; `e:` compiler lines; a warning when the tree changed during the run; the log path.
  `log <id> --failed` prints the failing sections of the full log.
- **Exit codes:** 0 passed · 1 failed or timed out (the agent's code) · 2 refused · 69 builder not running · 70 build
  host failure after the retry (not the agent's code; report `BLOCKED`) · 75 still running.

## 5. Protocol (spool)

Spool root: `${SKATE_BUILDER_HOME:-$HOME/.skate-builder}` on the WSL filesystem (atomic renames, shared by every
pane):

```
queue/<id>.json        request; written as a temp file and renamed in
running/<id>.json      claimed by the builder (rename); rewritten with attempt and retry flags
cancel/<id>            cancel request (the builder acts on it)
jobs/<id>/log.txt      Gradle output of every attempt, each after an "=== attempt N: <command>" line
jobs/<id>/result.json  written last (temp + rename): its presence means the job is done
state.json             heartbeat, pid, slots, running jobs and queue, code_sha256 and fields (TLG-78); `ping`, `status` and waiting clients read it
server.lock            flock: a second builder on the same spool exits at once
```

Request (`"v": 1`; another version is refused with "merge master into your branch", because a worktree on an older
branch carries an older client):

```json
{"v":1,"id":"20261205-142233-tooling-7f3a","requester":"skate-tooling",
 "worktree":"/mnt/c/workspace/kotlin/skate-worktrees/tooling","lane":"unit",
 "tasks":[":test"],"tests":["com.pafoid.skate.game.samples.*"],"rerun":false,
 "priority":"normal","submitted":1796499753.2}
```

Result:

```json
{"v":1,"id":"…","status":"passed|failed|infra_failed|timed_out|cancelled|refused","exit":0,
 "attempts":1,"infra":["stop_command_received"],"queued_s":1,"run_s":169,"head":"9773a8c6","tree_changed":false,
 "totals":{"tests":26,"failures":0,"errors":0,"skipped":0},
 "failed":[{"test":"a.FooTest > breaks()","message":"expected: 1 but was: 2"}],
 "compile_errors":["e: file:///…/Foo.kt:3:5 Unresolved reference: bar"],"note":"","log":"…/jobs/<id>/log.txt"}
```

- **The tree at run time is what gets tested.** The builder hashes `HEAD`, `git status` and the changed files' size
  and mtime when the job starts and when it ends; a difference sets `tree_changed`.
- JUnit totals count only XML files written after the job started, so earlier runs' results never leak in.
- If an identical request is still in `queue/`, the client shares that job instead of adding another.
- Results are kept 24 h.

## 6. Scheduling

| Lane | Gradle arguments added by the builder | Rule |
|---|---|---|
| `unit` (`test`, `compile`, `clean`) | `-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8 -Pkotlin.compiler.execution.strategy=in-process -Pskate.testForks=2` | up to 3 at once (`SKATE_BUILDER_SLOTS`) |
| `gpu` (`testGpu`) | same | also one GPU job at a time |
| `full` (`test testGpu`) | same, without the fork cap | starts only when nothing runs; while it waits at the head of the queue, nothing behind it starts |

- **Order:** high priority first, then submission time. At most **one running job per requester and per worktree**
  (same build directory and `test-results` lock), so one agent cannot take every slot.
- **Why in-process Kotlin:** the OOMs came from many builds sharing one Kotlin daemon. In-process, each run compiles
  inside its own Gradle daemon with its own 4 GB heap. A broken compiler then stays in one daemon. The 4 GB jvmargs
  also make the builder's daemons incompatible with the IDE's 2 GB ones, so the two never reuse each other's
  daemons.
- **No `--stop`, ever:** the builder never stops daemons in the shared home. A broken compiler daemon is bypassed by
  retrying with `--no-daemon`, and idle daemons retire through Gradle's idle timeout.
- **Wall-clock limit per job** (`SKATE_BUILDER_TIMEOUT_UNIT|GPU|FULL`: 1800 / 1800 / 7200 s). When the limit is hit,
  the builder kills the job's process group, then that worktree's Windows Gradle client and test executors
  (PowerShell, matching `GradleWrapperMain` or `Gradle Test Executor` and the worktree's Windows path), and reports
  `timed_out`. No `timeout` wrapper on the WSL side.
- Measured on the real host (2026-12-05): `build.sh test --tests …FeatureShowcaseTest` passed through the builder
  in 169 s, with all the flags above. Memory per lane under 3 concurrent jobs is still to be measured during the
  first round on the builder; `SKATE_BUILDER_SLOTS` is the knob.

## 7. Failure classification and retries

The builder scans the last attempt's log. The first matching signature names the failure; one retry, then
`infra_failed` (exit 70).

| Signature | Class | Retry |
|---|---|---|
| `Gradle build daemon has been stopped: stop command received` | `stop_command_received` | Immediately. The pane prints an `ALERT` line, since someone broke the never-`--stop` rule |
| `Could not initialize class …FirErrors`, `NoClassDefFoundError` in `org.jetbrains.kotlin` | `compiler_broken` | With `--no-daemon` |
| `OutOfMemoryError: GC overhead limit exceeded`, `Not enough memory to run compilation`, `OutOfMemoryError: Java heap space` | `compile_oom` | With a 6 GB heap |
| `Unable to delete … test-results`, results file locked | `locked_results` | After killing that worktree's Gradle processes |
| `Could not connect to the Gradle daemon`, `Timeout waiting to lock`, `Could not receive a message from the daemon` | `daemon_unreachable` | After 30 s (`SKATE_BUILDER_RETRY_DELAY`) |
| `Exception during IR lowering`, in a task that failed with `Internal compiler error` (TLG-171) | `compiler_crash` | With `:<module>:clean` of the module(s) that crashed first; a second crash is `failed`. The result's note says so |
| `java.lang.NoSuchMethodError`, `java.lang.NoClassDefFoundError` (test output) | `stale_classes` | With `<module>:clean` first; if the clean run fails the same way it is the agent's failure (`failed`) |

Anything else is the agent's result (`failed`, exit 1). `attempts` and `infra` in the result show what was retried.

## 8. The rule, and what happens when it is broken

The human chose a written rule over a technical barrier: agents build only through `tools/herdr/build.sh`, never run
Gradle directly, never `--stop` (exact text in the slice 2 hand-off). The builder limits the damage when someone
breaks it anyway:

- **A foreign `--stop`** (an agent, the IDE, the human) kills the builder's running Gradle clients with `stop command
  received`. Each affected job is retried once, so agents see a slower result, not a failure. The `builder` pane prints
  `ALERT <job>: a foreign 'gradlew --stop' killed the run`. The lead can spot repeats there, and in the `infra` field
  of the results.
- **An agent running Gradle directly** adds an unqueued build. It cannot stop the builder's runs (unless it uses
  `--stop`, above), but it uses memory the cap does not see. An OOM in a builder run is retried with a larger heap.

## 9. Failure modes of the builder itself

| Situation | Behaviour |
|---|---|
| Builder not running | The client exits 69 at once and queues nothing: `report BLOCKED <task>: builder down`. A client that is already waiting exits 69 as soon as the heartbeat goes stale (15 s). The lead restarts it with `herd.sh` (idempotent) or `tools/herdr/builder.sh serve` in the `builder` tab |
| Two builders started | `flock` on `server.lock`; the second exits 1 with "another builder is already running" |
| Builder crashes or the pane closes mid-job | On restart it reads `running/`, kills each job's Windows processes and re-queues each job once (`infra: builder_restarted`). A second interruption reports `infra_failed`. Waiting clients just keep polling (or exit 69 while it is down, then `wait <id>` picks the result up) |
| Client killed or turn ended while waiting | The job continues; `wait <id>` picks up the result for 24 h |
| Agent edits the tree while its job is queued or running | It runs anyway; `tree_changed` warns |
| Queue starvation of `full` | Admission stops while `full` waits at the head (§6) |
| One job hogs a slot (hung test) | Per-lane wall-clock limit, scoped kill, `timed_out` |
| Old client from a branch that predates a protocol change | `"v"` mismatch → `refused`, "merge master into your branch" |
| Builder started before master changed `builder.py` (TLG-78) | `state.json` carries the sha256 of the `builder.py` the server read at start (`code_sha256`) and the request fields it reads (`fields`). The client compares the hash with `git show master:tools/herdr/builder.py`: when they differ, the request and `status` print a warning (the job still runs). A request that sets a field the server does not read (for example `env` on a builder that predates it) is refused with exit 2 before it is queued, and the server refuses it too when it admits it, so no field is silently dropped. The fix in both cases: the lead restarts the builder with `tools/herdr/builder.sh serve` in the `builder` tab, between jobs. A new request field goes into `REQUEST_FIELDS` in the commit that makes the server apply it |
| Windows sleep or reboot | Running jobs fail with `daemon_unreachable` and are retried once |
| The human builds from IntelliJ during a round | Its 2 GB daemons and the builder's 4 GB ones are separate. They still compete for RAM, and an IDE `--stop` is retried (§8) |

## 10. Decisions of the human (2026-12-05)

1. Script service, not an LLM agent: **yes**.
2. Barrier: **changed**. No `gradlew.bat` guard and no Claude hook; just the rule in the agent files.
3. Separate Gradle home: **changed**. Share `%USERPROFILE%\.gradle`; the builder retries a foreign `--stop`.
4. Concurrency: **3 slots**, in-process Kotlin, 4 GB, serial GPU lane, full suite alone.
5. Fork cap: **yes**. `-Pskate.testForks`, agent runs at 2 forks, default unchanged.

## 11. Slices

1. **Builder core (TLG) ✔:** `builder.py`, `build.sh`, `builder.sh`, offline tests, `herd.sh` pane, README.
2. **Switch the herd:** the lead replaces the agent files' Build & test block and the two skills (text in the TLG-33
   result). Then TLG moves `integrate.sh` to `build.sh full` and adds the sync-agents guard.
   **2b (TLG-37) ✔:** `integrate.sh` on `build.sh full`, the sync-agents guard, `--rhi`/`--ci`, `--profile` (JFR), and
   TLG-36 (`--git-common-dir`).
3. ~~Barrier~~: dropped (decision 2).
4. **Fork cap ✔:** `-Pskate.testForks` in `build.gradle.kts`.

## 12. Not in scope

- CI (GitHub Actions runs Gradle directly; no herd there).
- The human's own builds outside herd panes.
- Remote or distributed build caches.
