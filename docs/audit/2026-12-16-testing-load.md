# Herd testing load: what it costs, a leaner policy, and a user-like testing toolkit (2026-12-16)

## Sources

- **Build queue jobs:** `~/.skate-builder/jobs/*/result.json`, 340 jobs from 2026-12-15 20:39 to 2026-12-16 20:44. The folder keeps only about the last day, so every figure is per day from one busy day (rounds 60b-33 to 60b-37, QA-49 lint gate rollout).
- **Agent files:** the build and test sections of `.github/agents/*.agent.md`.
- **Tooling:** `tools/herdr/README.md` and `builder.py` (run lane), `tools/cli` (`CliArguments.kt`), the editor operations (`editor/operations/PlayOps.kt`, `PlayAutomation.kt`), `engine/input/InputTimeline.kt`, and the AI kit's `skate-testing` skill.
- **Analysis script:** `/tmp/claude-1000/-mnt-c-workspace-kotlin-skate/2baf8dfe-5486-4deb-a2e7-db5f3699fb03/scratchpad/jobs.py`.

## 1. Where the time goes

**Headline: in one day the queue ran 20.9 h of builds, and requests waited another 19.8 h in the queue before starting.** The waiting is what the human feels: an agent's 2-minute test often takes 20–40 minutes end to end.

| Kind | Jobs | Run (h) | Median run | Max run | Queue wait (h) | Max wait | Not passed |
|---|---:|---:|---:|---:|---:|---:|---:|
| Unit tests (`:test`, filtered) | 162 | 10.1 | 189 s | 826 s | 7.4 | 2637 s | 47 |
| GPU tests (serial lane) | 32 | 4.6 | 490 s | 1722 s | 3.5 | 2157 s | 4 |
| Phone (device lane) | 25 | 3.3 | 408 s | 1143 s | 3.7 | 2008 s | 11 |
| Lint (detekt) | 102 | 2.3 | 53 s | 252 s | 3.3 | 1657 s | **52** |
| Android build/emulator | 13 | 0.4 | 106 s | 320 s | 1.2 | 2267 s | 1 |
| Run lane (real window) | 6 | 0.2 | 94 s | 158 s | 0.8 | 1021 s | 0 |

By requester, run hours: render 3.8, tooling 3.1, integrator 3.0, qa 2.3 (+0.8 qa-lint), gameplay 1.5, android 1.3, ecs 1.2, samples 1.0, animation 0.9, physics 0.8, cli 0.5, others under 0.3.

### What drives it

1. **Nobody ran `build.sh full`** in the window, so the 2026-12-15 rule holds.
2. **Architecture guards are the biggest avoidable unit cost.**
   - `com.pafoid.skate.architecture.*` (about 158 tests) was in 75 of 162 unit runs.
   - Guards alone: median 140 s, p90 389 s, up to 652 s.
   - Package plus guards: median 254 s, against 136 s for a package without guards. The guards add about 2 minutes to every pre-DONE run.
   - CI and the integrator run them again on every PR.
3. **Unfiltered or package-wide GPU runs by domain agents.**
   - skate-tooling ran the whole `testGpu` three times (1107 s, 1138 s, 1196 s) for builder changes (TLG-105) and a design-note commit.
   - skate-qa ran the whole `testGpu` (1203 s) on a commit that only baselined lint findings (QA-61/QA-62).
   - skate-render ran `render.*` GPU five times (440–770 s), several on "Merge master into agents/render" commits, which the integrator re-checks anyway.
   - The integrator's per-round whole `testGpu` took 540–1722 s, eight times (about 2 h).
   - Because the GPU lane is serial, every one of these runs also blocks other agents' GPU jobs: waits of 1000–2157 s for 60–130 s probe runs.
4. **Lint fails half the time.** 52 of 102 detekt runs failed, so the agent fixes the findings and queues again. Each retry waits in the same queue as the tests. Failure rates by requester: render 11 of 16, ecs 7 of 9, tooling 6 of 8, samples 3 of 3.
5. **Fixed overhead per unit run.** A single-class run takes a median 108 s, almost all Gradle configuration, up-to-date checks and test-JVM start. Many small runs pay that each time. TLG-105 (incremental compile in the shared daemon) is already on it.
6. **The phone is a single shared resource.** 25 jobs took 3.3 h run and 3.7 h wait (render 10, android 8, physics 3, animation 2). Several were fps A/B runs that the observation log shows needed repeating (thermal state, phone in use).
7. **The user-like path barely gets used.** The run lane ran 6 times in a day. `project.play` and `scene.capture` (CLI/MCP) don't go through the builder at all, and agents prove behaviour with long unit runs instead.

## 2. (a) Leaner test policy

The principle is **CI is the unit check, the integrator is the GPU check, and the agent checks only what it changed**. Run locally only what CI can't run, or what gives a faster answer than CI.

### For every domain agent

| When | Run | Do not run |
|---|---|---|
| While working | The changed or new test classes, by class (`--tests "<pkg>.<Class>"`) | Whole packages; guards; GPU |
| Before DONE | Your packages (`<pkg>.*`) once; lint for changed modules (with the fast local lint below, not a queued job) | `architecture.*` unless the branch adds, moves or renames files, adds an import across top-level packages, or edits a guard allowlist. The integrator and CI run all guards. |
| After merging master | Nothing, unless the merge had conflicts in your files; then the classes in those files | Package or GPU runs to "re-check" a merge |
| Real behaviour (anything the human will test) | One scenario run (section 3) or one `build.sh run ... --shot` with a screenshot you look at | Long unit runs that simulate a user |

### Per agent

| Agent | GPU / device / special | CI is enough for |
|---|---|---|
| render | GPU: only the `@GpuTest` classes covering the change (name them in DONE). Run `render.*` GPU only for a shared pass or RHI change, and never on a merge commit. | Unit suite, guards |
| vulkan | GPU: parity classes for the ported pass, with `--rhi vulkan`. One run per change, not per iteration. | Unit suite |
| android | Device: only for AND tasks whose acceptance names the phone. Perf A/Bs are one interleaved session with logged phone state, as the observations ask. Emulator smoke is CI's `android-smoke`. | Unit suite, guards |
| physics, animation | Device only for a perf task that names the phone. Physics keeps the `FeatureShowcaseSmokeTest` rule for terrain changes. | Guards, GPU |
| tooling | No GPU, unless the change touches the builder's GPU lane; then one small named GPU class as a smoke (about 60 s), never the whole `testGpu`. Offline `tools/herdr/*.test.sh` stays. | Unit suite |
| qa | Lint, baseline and CI tasks: no GPU, no packages beyond what the task touches. Guard tasks: the guards. | Everything else |
| editor, gameui, gameplay, samples, scripting, cli | Prove behaviour with scenario runs (headless in CI) instead of large package runs; one run-lane screenshot for UI tasks. | Guards, GPU |
| ecs, assets, audio, input, online | Own packages only. | Guards, GPU |
| integrator | GPU: the classes in packages the round changed (`git diff --name-only master...integration/<round>` mapped to packages, or `graphify affected`), plus a small fixed GPU smoke set. Whole `testGpu` once a day (nightly or the first round of the day) and before human testing resumes. Guards once per round. | Unit suite (sharded CI) |
| lead | Never reruns tests (already the rule). | — |

### Expected time saved per day

Estimated from this day's jobs; treat them as orders of magnitude.

| Change | Run time saved | Queue effect |
|---|---|---|
| Guards out of the default pre-DONE tier (57 runs × about 118 s, 18 guard-only runs × about 140 s) | **about 2.6 h** | Fewer long unit jobs; the 4 slots free up sooner |
| No unfiltered GPU by tooling/qa, no `render.*` on merge commits (4 × about 1150 s, about 3 × 700 s) | **about 1.9 h** | GPU lane waits (up to 36 min) mostly disappear |
| Integrator runs affected GPU classes per round, whole `testGpu` once a day (about 2 h → about 0.8 h) | **about 1.2 h** | Same |
| Fast local lint before the queued lint (half the 102 runs are retries) | **about 0.9 h** | About 1.5 h less queue (lint retries wait behind tests) |
| Phone runs gated to AND and named perf tasks | **about 1 h** | Device waits (up to 33 min) drop |
| **Total** | **about 7.5 h of 20.9 h (about 35%)** | Queue wait should fall more than run time: it comes from saturation of the serial GPU lane and the 4 unit slots |

How to apply the policy (these are tasks for the lead to file):
- edit the `Build & test` and Testing tiers blocks of `.github/agents/*.agent.md` (the source; then `sync-agents.sh`);
- edit `integrate-round` step 1/4 (see prompt-audit F4);
- make the builder enforce the parts that matter (TLG-a and TLG-b below), because a rule in prose gets broken under pressure (an unfiltered GPU run on a lint commit).

## 3. (b) User-like testing toolkit

### What already exists

The game side is mostly built. The editor side and the herd's use of it are the gaps.

| Capability | Where | Runs in CI? | Used by the herd? |
|---|---|---|---|
| Headless scene play: physics, systems, scripts, fixed dt | `skate run <project> --scene --frames --dt` / op `scene.run` | yes | rarely |
| Input playback by frame, from project input actions (never raw keys) | `--input <timeline.jsonl>` on `scene.run`, `scene.capture`, `scene.record`; `InputTimeline` (Value / Press / Tap) | yes (headless) | rarely |
| End-state checks | `--track A,B` (world positions); test scripts logging PASS/FAIL; `logs.list` in the same batch | yes | rarely |
| What the player sees | `scene.capture` (PNGs + contact sheet `sheet.png`; MCP `scene_capture` returns the image); `scene.record` (clip, sheet, with input) | no (GPU) | rarely |
| Real game in a window, real time | op `project.play`: `--input` (timeline in seconds), `--shotAt`, `--shotEvery`, `--record` (mp4), `--sheet`, `--window hidden`; returns errors, warnings, `fps.avg`, `fps.low1` (MCP `project_play` returns the sheet) | no | rarely |
| Real editor or game window through the queue | `build.sh run editor\|game` with `--project`, `--scene`, `--play`, `--shot T`, `--video`, `--seconds`; isolated editor userdata per job | no | 6 runs/day |
| Installed engine for agents and humans | `build.sh dist` (puts `skate.bat` and `skate-mcp.bat` on PATH) | — | 3 runs/day |
| Deterministic runs | project seed and `RandomService.reseed`; zero-dt settle frames | — | — |

### What's missing

1. **No input in the run lane.** `build.sh run game|editor` can't play an input timeline, though `project.play` can.
2. **No editor automation.** Nothing drives the editor UI like a user: open a project, select an entity, edit an inspector field, use a menu, enter Play, press keys in Play.
3. **No visual pass/fail.** Screenshots exist but nothing compares them against a baseline, so a person or agent must look at every shot.
4. **No scenario files.** Input, checks and expected images live in ad hoc JSONL and test scripts per task, not as a suite that CI and the run lane both run.
5. **No input recorder.** The human can't record a repro in Play and hand it to an agent as a timeline.
6. **No scenario lane in the builder.** Running a scenario against a `dist` build needs no Gradle and could skip the unit-slot queue.

### Tasks to build it, by owner prefix (for the lead to file; deps in brackets)

**TLG (builder and run lane)**

| Task | What | Done when |
|---|---|---|
| **TLG-a: test-scope guard in the builder** | `build.sh gpu` without `--tests` is refused for every requester except skate-integrator and skate-render with `--allow-wide`. `build.sh test` adds a note when `architecture.*` rides along with a package run. Each refusal names the policy line. | An unfiltered GPU request from skate-tooling exits 2 with the policy text; offline test in `tools/herdr/*.test.sh` |
| **TLG-b: fast local lint** | `build.sh lint --local` runs detekt CLI on the branch's changed Kotlin files outside the queue (JVM in WSL, the module's baseline and config), and can autocorrect formatting rules. The queued `lint` stays the gate before DONE. | Under 30 s on a 10-file change; same findings as the queued run on a fixture |
| **TLG-c: `--input` in the run lane** | `build.sh run game\|editor --input <timeline>` passes the timeline to the player (PlayAutomation `input`) and to the editor's Play. | A run-lane job with a jump timeline shows the player in the air in `shot-1s.png` |
| **TLG-d: scenario lane** [CLI-a] | `build.sh scenario <project> [<scenario>...]` runs scenario files against the worktree's `dist` build, without Gradle, in its own lane (GPU-serial only for scenarios that render). | Feature Showcase scenarios run in under 2 min with no Gradle task in the log |
| **TLG-e: affected GPU selection** | `build.sh gpu --affected <base>` maps changed files to GPU test classes (package match and `graphify affected`) plus a fixed smoke set. The integrator uses it per round. | On round 60b-37's diff it picks a subset under 40% of `testGpu` that includes the classes that failed in that round's history |

**CLI (operations, CLI, MCP)**

| Task | What | Done when |
|---|---|---|
| **CLI-a: scenario files and `skate test`** | A scenario file per check: `{scene, frames\|seconds, dt, input (timeline), track, expect: {positions within boxes, no ERROR logs, script PASS lines, fps.low1 >= N (windowed only), images}}`. `skate test <project> [scenario...]` runs them headless where possible and reports pass/fail per expectation; MCP tool `scenario_run`. Parity guard covers it. | A failing expectation exits non-zero with the failing line named; CI runs `skate test` on the Feature Showcase |
| **CLI-b: image expectations** [REN determinism] | `expect.images` compares `scene.capture` shots with baselines (per-pixel tolerance, masked regions, perceptual threshold), writes a diff PNG and sheet, and `skate test --update-baselines` refreshes them. | A one-material colour change fails with a diff image; an unchanged scene passes three runs in a row |
| **CLI-c: editor automation operations** [EDT-a] | Ops for editor-level actions headless and windowed: `editor.select`, `editor.inspector.set`, `editor.menu`, `editor.play`, `editor.shot`, all backed by EditorSession commands so undo, redo and saving behave as for a user. | A JSONL script creates a cube from the menu, moves it in the inspector, enters Play and saves a shot; the same script runs headless (minus shots) in CI |

**EDT (editor)**

| Task | What | Done when |
|---|---|---|
| **EDT-a: UI automation hooks** | A test-only driver that finds ImGui items by window and label path, clicks, types and drags them, waiting a frame between steps. Read by `build.sh run editor --script <jsonl>` (TLG-c follow-up) and CLI-c. No effect unless the run sets the script. | A script opens Project Settings, changes the target FPS, closes and reopens it, and the shot shows the new value |
| **EDT-b: record input in Play** [INP-a] | A Play-toolbar button records the session's input actions to `Captures/input/<scene>-<time>.jsonl` (the `InputTimeline` format). | A recorded 10 s session replays through `project.play --input` to the same tracked end position within tolerance |

**INP (input)**

| Task | What | Done when |
|---|---|---|
| **INP-a: input action recorder** | Records the resolved project actions (not raw keys) per frame and per second from `InputSystem`, in both timeline forms. | Round-trip test: record → timeline → playback gives the same action stream |

**REN (rendering)**

| Task | What | Done when |
|---|---|---|
| **REN-a: deterministic capture mode** | Fixed dt, reseeded RNG, no time-based shader noise and a stable exposure for `scene.capture` and scenario shots, so baselines don't flicker. | The same capture three times gives identical (or within 1 LSB) pixels on the dev GPU |

**QA (policy, CI, porting slow tests)**

| Task | What | Done when |
|---|---|---|
| **QA-a: fast architecture guards** | Profile the 158 guard tests (140–650 s): build one shared parsed-source index per JVM instead of re-reading every source file per test. Add `build.sh guards --changed` to run only guards whose scope intersects the diff. | Guards under 60 s; `--changed` on a one-package change under 20 s |
| **QA-b: scenario CI job** [CLI-a] | CI runs `skate test` on the Feature Showcase and MainScene samples (headless scenarios) on every PR. | A PR that breaks a showcase scenario fails CI with the scenario named |
| **QA-c: port slow pseudo-integration tests** | List the slowest test classes from `build/test-results` (for example `FeatureShowcaseSmokeTest`, `*RealAssetsTest`, `GameStartupTest`, run 6× in a day), and move the ones that test user-visible behaviour to scenarios. | The ported classes are deleted, the scenarios cover their assertions, and unit wall time drops by the measured amount |
| **QA-d: test policy in the agent files** | Apply section 2 to the Build & test blocks of `.github/agents/*.agent.md` and `integrate-round` (with the lead; then `sync-agents.sh`). | The guards, GPU and device rules read as in section 2 in all 20 files |

**SMP (samples)**

| Task | What | Done when |
|---|---|---|
| **SMP-a: showcase and MainScene scenarios** [CLI-a, CLI-b] | One scenario per Feature Showcase area and per MainScene skate feature: input timeline, tracked checks, one baseline image each. These become the "steps for the human" source: a `docs/testing/<TASK-ID>.md` step names its scenario. | `skate test templates/showcase` passes; each showcase area has a scenario |

**AND (Android)**

| Task | What | Done when |
|---|---|---|
| **AND-a: device scenario runs** [CLI-a] | `build.sh android device --scenario <file>` plays a scenario on the phone and logs the device state (charging, thermal, foreground app) in the result, refusing to measure fps when the phone is busy. | A device run while charging is marked "fps not valid" in the result |

### Suggested order

Cheapest win first:
1. TLG-a, QA-d and TLG-e (policy plus enforcement: most of the 7.5 h).
2. TLG-b (lint retries).
3. QA-a (guards).
4. CLI-a, SMP-a and QA-b (scenarios in CI).
5. TLG-c, REN-a and CLI-b (input and visual checks in the run lane).
6. INP-a, EDT-b, EDT-a and CLI-c (editor automation and recording).
7. TLG-d and AND-a.

The first four steps need no new engine features. Everything after builds on `scene.run`, `project.play` and `InputTimeline`, which already exist.
