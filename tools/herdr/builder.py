#!/usr/bin/env python3
"""skate-builder (TLG-33): the herd's build queue.

Every herd agent builds through `tools/herdr/build.sh <verb>` instead of running Gradle itself. Requests are JSON
files in a spool directory; one `builder.sh serve` process (a herdr pane) runs them under a concurrency cap, retries
failures caused by the shared build host, and writes a result file the client prints. Design: docs/design/TLG-33.md.

Stdlib only. Environment:
  SKATE_BUILDER_HOME      spool directory (default ~/.skate-builder)
  SKATE_BUILDER_SLOTS     concurrent unit/gpu jobs (default 4)
  SKATE_BUILDER_GRADLE    Gradle command, split on spaces (default "cmd.exe /c gradlew.bat"); tests use a fake
  SKATE_BUILDER_KILL      command run with the worktree path to kill its Windows Gradle processes (default: PowerShell
                          when the default Gradle command is used, nothing otherwise)
  SKATE_BUILDER_POLL      server loop period in seconds (default 1)
  SKATE_BUILDER_TIMEOUT_<LANE>  wall-clock limit per lane in seconds (UNIT 1800, GPU 1800, FULL 7200, DEVICE 2400)
  SKATE_BUILDER_TIMEOUT_GPU_TESTS  seconds the tests of an agent's gpu job may hold the GPU (default 600, TLG-175);
                          skate-integrator's jobs have the lane's limit only
  SKATE_BUILDER_TIMEOUT_DEVICE_FULL  limit of a full device run, no --tests (default 4800; it runs alone, TLG-144)
  SKATE_BUILDER_RETRY_DELAY     seconds before retrying an unreachable daemon or a Smart App Control block (default 30)
  SKATE_BUILDER_REQUESTER override the requester derived from the worktree (tests)
  SKATE_BUILDER_VK_LAYER  1/0: whether the Khronos validation layer is installed on the build host (default: asks the
                          Windows registry on each Vulkan job; tests and manual overrides set it)

Per-request test environment (client options, part of the request key): --rhi vulkan|gl sets SKATE_RHI, --ci sets
CI=true, --profile sets JAVA_TOOL_OPTIONS to a JFR recording. They reach Windows Gradle through WSLENV and the test JVMs
through the daemon's per-build environment.

A Vulkan job (SKATE_RHI=vulkan) on a host without the Khronos validation layer also gets SKATE_VK_VALIDATION=0 (TLG-49):
the Vulkan GPU tests ask for validation by default and fail without the layer. With the layer installed nothing is set,
so validation stays on. The result's "test environment" line shows the variable when it was added.

Test policy (TLG-127, TLG-175, docs/audit/2026-12-16-testing-load.md §2): the client refuses a `build.sh gpu` whose
--tests do not all name a class (exit 2) for every requester but skate-integrator; `build.sh test` prints a note when
architecture.* rides along with a package run (the job still runs).

Per-round GPU selection (TLG-128, TLG-175): `build.sh gpu --affected <base> [--list]` adds to --tests a fixed quick set,
and the @GpuTest classes changed since the merge base with <base> (see affected_gpu); --list prints the selection without queueing a job. The classes with Vulkan tests
run in a job of their own with SKATE_RHI=vulkan (TLG-177): without it they skip themselves. A gpu job fails when a class
its --tests name skipped every test.

Full showcase comparison (TLG-186): `build.sh gpu --comparison` starts GPU_COMPARISONS on landing's tree and returns at
once. skate-integrator only, once a day at most (<spool>/comparison.json), behind every other job in the queue; no
landing and no batch waits for it (run_comparison).

Lint (TLG-95): `build.sh lint [--module M] [--baseline]` runs detekt (or detektBaseline) in every project, or in one,
on the unit lane with --continue; the result lists the findings the log printed. `--module android` (TLG-111) lints
:android on the android lane (-Pskate.android=true, ANDROID_HOME); plain lint leaves :android out, as Gradle does.
`build.sh lint --local|--fix` (TLG-129, TLG-108) runs the detekt CLI in the caller's shell instead, outside the queue:
see lint_local.py.

Android lane (AND-1, docs/design/TLG-12.md §5): `build.sh android compile|test|assemble|template|device|clean` runs the
`:android` module, which Gradle includes only with -Pskate.android=true (the builder passes it). Android jobs get
ANDROID_HOME. `device` runs through `builder.py device-run`, which picks the target: --serial (ANDROID_SERIAL, e.g. a phone), else
an emulator, booting the AVD headless when none is up (the builder owns that process; it stays up
for the next device job and is stopped once no device job has needed it for a while, or restarted when its package
service is down). It reports the device's GL ES version, runs the connected tests and keeps logcat and a
screenshot in the job directory. A full device run (no --tests) runs alone like full (TLG-144); a device job that hits its
limit names the test running then. --scenario <file> pushes the file (and the .jsonl it names) to the device, runs
DeviceScenarioTest on it and lifts its [device-scenario] logcat lines into the result (AND-30). adb always comes from the SDK (never from PATH). Environment:
  SKATE_BUILDER_ANDROID_SDK      Windows path of the SDK (default %LOCALAPPDATA%/Android/Sdk)
  SKATE_BUILDER_ADB              adb command, split on spaces (default <SDK>/platform-tools/adb.exe); tests use a fake
  SKATE_BUILDER_EMULATOR         command that starts the emulator detached, given the AVD name (default: PowerShell
                                 Start-Process of <SDK>/emulator/emulator.exe, headless)
  SKATE_BUILDER_AVD              AVD to boot (default Medium_Phone_API_37.0)
  SKATE_BUILDER_EMULATOR_GPU     emulator -gpu mode (default host: the host GPU's GL ES, not SwiftShader's)
  SKATE_BUILDER_EMULATOR_BOOT_S  seconds to wait for boot (default 300)
  SKATE_BUILDER_EMULATOR_IDLE_S  stop the headless emulator this long after the last device job (default 900; 0 = never)
  SKATE_BUILDER_EMULATOR_CHECK_S seconds between two looks for an idle emulator (default 600)
  SKATE_BUILDER_EMULATOR_PS      command that prints the command lines of the running headless emulators

Run lane (TLG-89): `build.sh run editor|game` starts the editor (Gradle :run) or an exported game (:runGame on a
game.bin) from the worktree's build in a real window, through `builder.py run-session`. It waits for a GLFW
window of the app it started (run.init.gradle.kts marks that process with the job's ID: other sessions' windows are
never followed or closed), then closes it after --seconds (WM_CLOSE, killed after 15 s). The app captures itself (REN-103): run-session
sets SKATE_RUN_CAPTURE_DIR (the job directory), _SHOTS (--shot) and _FPS (--video), and packs its JPEG frames into an
MJPEG video.avi. `run editor --project P [--scene S] [--play]` (TLG-100) also sets SKATE_EDITOR_PROJECT (the
.skateproject file, as a Windows path; --project itself takes a WSL or worktree-relative one), SKATE_EDITOR_SCENE and
SKATE_EDITOR_PLAY=1: the editor opens that project instead
of the last one, makes the scene active and enters Play. The editor keeps its settings and layout in <job>/userdata
(JAVA_TOOL_OPTIONS=-Dskate.userDataDir), which starts with a copy of the human's editor.config and no layout: a run never
rewrites the human's layout, and always starts on the default one. `run editor --script S` (TLG-132) copies the JSONL
UI script S into the job (script.jsonl) and sets SKATE_EDITOR_SCRIPT (EDT-205 plays it once the project opens); the
result lists the editor's [editor-script] lines and `script: done N/N`, and the job fails unless the script finished.
The client checks S first (ui_script.py), a failed step closes the window early, and {job} in S becomes a folder on the
Windows disk (TLG-193).
`run game --input T` (TLG-130) writes a project.play automation file (automation.json: T's events, a visible window,
a close well after --seconds) and sets SKATE_PLAY_AUTOMATION, so the game plays the input timeline T from its first
frame. `run editor --project P --input T` (TLG-135) copies T into the job (input.jsonl) and sets SKATE_EDITOR_INPUT:
the editor (EDT-206) plays it from the first frame of the launch project's first Play (--play, or a --script that
presses Play); the result shows the editor's [editor-launch] input timeline lines, and the job fails unless the
timeline started playing. One window session at a time, never beside the GPU or device lanes. Environment:
  SKATE_BUILDER_RUN_HOST       the Windows helper, split on spaces (default: PowerShell running run-host.ps1); tests
                               use a fake
  SKATE_BUILDER_RUN_STARTUP_S  seconds to wait for the window, build included (default 900)
  SKATE_BUILDER_RUN_POLL       seconds between window checks (default 2)
  SKATE_BUILDER_RUN_FAILED_S   seconds the window stays open after a UI script failed (default 3)
  SKATE_BUILDER_RUN_FILES      where the {job} folders of UI scripts go, a WSL path (default:
                               %LOCALAPPDATA%\\skate-builder\\run)
  SKATE_BUILDER_EDITOR_USER_DATA  the human's editor user-data folder, a WSL path (default: %APPDATA%\\Skate; empty:
                               copy nothing)

Dist (TLG-109): `build.sh dist` runs :installDist and :gameJar on the unit lane through `builder.py dist-install`, then
moves the worktree's build/install/skate into one stable folder outside every worktree, <dist root>/<worktree name>
(replaced on each run; while a skate or skate-mcp still runs from it the job fails before it builds, naming the process:
TLG-199, install_holders). The
game jars (build/libs/skate-game*.jar) go into its lib/, beside the engine's jars, where an installed CLI's export
finds them. It then runs `skate --version` (falling back to `skate help` on a CLI without it) and lists the AI kit the
install's jars carry (templates/ai/). The result prints the bin paths of skate and skate-mcp. Environment:
  SKATE_BUILDER_DIST         the dist root, a WSL path (default: %LOCALAPPDATA%\\skate-builder\\dist, on the Windows
                             disk the engine runs from; else <spool>/dist)
  SKATE_BUILDER_DIST_SHELL   command that runs an installed launcher, split on spaces, given bin/<name> (default:
                             cmd.exe /c on bin\\<name>.bat); tests use a fake

GPU gate (TLG-165): a gpu, run or device job compiles on a normal slot and takes the one-at-a-time GPU slot only for the
test JVM, the window or the device. Gradle runs with gate.init.gradle.kts, which stops testGpu, run and runGame right
before they start their JVM until the builder grants the slot (files <job>/gate-<attempt>.ready, .grant, .go, .cancelled,
.released); the device lane builds its APKs first and touches adb only after the grant. A job that waits, compiled, holds
no slot at all, so the granted one can make one job more than SKATE_BUILDER_SLOTS. Full device runs still run alone.
  SKATE_BUILDER_GATE          0: the old behaviour, the GPU slot from the start of the job to its end
  SKATE_BUILDER_GPU_AHEAD     jobs that may compile, or wait compiled, for the GPU at once (default 2)

GPU jobs of one worktree that wait in the queue together (same test environment, no --profile) run as one Gradle job
(TLG-165): their --tests are put together, each keeps its id and gets its own result (joined_verdict).

History (TLG-165): every finished job adds a line to <spool>/history/<day>.jsonl (lane, times, a hash of the request and
of the tree; a check also its parts, TLG-164). `build.sh summary [YYYY-MM-DD]` prints that day's jobs, run and wait time
per lane, the runs repeated on an unchanged tree and what the checks ran; `build.sh status` shows each lane's queue,
today's waits and a running check's parts. Nothing removes these files.

Project (TLG-193): `build.sh project <template> [<folder>]` is a dist job that then runs the fresh install's `skate
create`, so the project comes from the same tree as the window or the scenario run that uses it.

Scenario lane (TLG-131): `build.sh scenario <project> [<scenario>...] [--windowed] [--update-baselines]` runs
`skate test` (CLI-18, docs/scenarios.md) from the worktree's dist install through `builder.py scenario-run`: no Gradle,
no tree snapshot, no host-failure retry. The client refuses it until build.sh dist installed a CLI for the worktree.
Scenario jobs have their own slots beside the Gradle ones and stay one job per worktree; a job whose scenarios render
(expect.images, or `seconds` with --windowed) is GPU-serial like the gpu, device and run lanes. The result lists each
scenario, the failed expectations (path:line: message) and the commit the install was built from, with a warning when
it is not the worktree's HEAD. Environment:
  SKATE_BUILDER_SCENARIO_SLOTS  scenario jobs at once (default 2)
  SKATE_BUILDER_TIMEOUT_SCENARIO  wall-clock limit (default 900 s)

Check (TLG-164): `build.sh check [--tests P]...` is the one check before a commit and DONE: the given tests, detekt for
every module whose Kotlin the branch changed since the merge base with master, and the guards when guards --changed
would run them, in one Gradle job with --continue. The client first runs lint --fix in the caller's shell. The server
plans the job when it starts it (check_plan), so an edit made while it waited counts. Each part (tests, guards, one lint
per module) that passes is stored in <spool>/checks/<worktree>.json under a hash of the files it reads (check_reads):
a later check with the same hash skips that part, and one with nothing left to run returns at once, without a job. A
part counts as passed only on evidence (its Gradle tasks ended without failing); anything unclear runs again.
"""
from __future__ import annotations

import fcntl
import fnmatch
import hashlib
import json
import os
import re
import secrets
import shlex
import shutil
import signal
import subprocess
import sys
import threading
import time
from concurrent.futures import Future, ThreadPoolExecutor
from concurrent.futures import wait as wait_futures
import xml.etree.ElementTree as ET
import zipfile
from dataclasses import dataclass, field
from pathlib import Path

PROTOCOL = 1
# TLG-78: every request field this builder reads (the server adds the rest). A request that sets a field outside this
# set comes from newer code: the server would drop it without a word, so the client and the server refuse it instead.
# A new request field goes here, in the same commit that teaches the server to apply it.
# Keys inside "run" count too, as "run.<key>", except the ones every run-lane builder reads (RUN_BASE_KEYS, TLG-89).
REQUEST_FIELDS = frozenset({"v", "id", "submitted", "requester", "worktree", "lane", "tasks", "tests", "rerun", "env",
                            "profile", "priority", "run", "run.project", "run.scene", "run.play", "run.script",
                            "run.input", "run.editor_input", "dist", "create", "task_tests", "scenario",
                            "device_scenario", "check"})
WINDOWS_PATH = re.compile(r"[A-Za-z]:|\\\\")
RUN_BASE_KEYS = frozenset({"target", "bin", "seconds", "shots", "video"})
SERVER_FIELDS = frozenset({"attempts", "infra", "queued_s", "flags", "blocked_native_loads", "gate_wait_s", "gpu_s",
                           "check_plan"})
LANES = ("unit", "gpu", "full", "android", "apk", "device", "run", "scenario")
ANDROID_LANES = ("android", "apk", "device")
# build.sh android <sub>: lane and Gradle tasks. apk runs one at a time, device is serial and never beside the GPU lane.
ANDROID_VERBS = {
    "compile": ("android", [":android:compileDebugKotlin", ":android:compileDebugUnitTestKotlin",
                            ":android:compileDebugAndroidTestKotlin"]),
    "test": ("android", [":android:testDebugUnitTest"]),
    "clean": ("android", [":android:clean"]),
    "assemble": ("apk", [":android:assembleDebug"]),
    "template": ("apk", [":android:playerTemplate"]),  # release APK -> build/libs/skate-player.apk
    "device": ("device", [":android:connectedDebugAndroidTest"]),
}
LANE_TIMEOUTS = {"unit": 1800, "gpu": 1800, "full": 7200, "android": 1800, "apk": 1800, "device": 2400, "run": 1800,
                 "scenario": 900}
# TLG-144: a full device run (every connected test, no --tests) took over 2400 s on a busy host (AND-35): it runs alone,
# like full, and gets its own limit (SKATE_BUILDER_TIMEOUT_DEVICE_FULL).
DEVICE_FULL_TIMEOUT = 4800
GPU_TESTS_TIMEOUT = 600  # how long the tests of an agent's gpu job may hold the GPU (TLG-175)
# TLG-144 (AND-30): build.sh android device --scenario <file> pushes the file (and the .jsonl it names) here and runs
# DeviceScenarioTest on it; the test's report is the logcat lines holding DEVICE_SCENARIO_TAG.
DEVICE_SCENARIO_DIR = "/data/local/tmp/skate-scenario"
DEVICE_SCENARIO_TEST = "com.pafoid.skate.android.DeviceScenarioTest"
DEVICE_SCENARIO_TAG = "[device-scenario]"
# Lanes that use the host GPU or the screen: one of them at a time (AND-1, TLG-89).
GPU_LANES = {"gpu", "device", "run"}
GPU_AHEAD = 2  # gated jobs that compile, or wait compiled, while another one uses the GPU (TLG-165)
GATE_SCRIPT = "gate.init.gradle.kts"
DEVICE_PREPARE_TASKS = (":android:assembleDebug", ":android:assembleDebugAndroidTest")
# build.sh run <target> (TLG-89): the Gradle task that opens its window.
RUN_TARGETS = {"editor": ":run", "game": ":runGame"}
RUN_SECONDS, RUN_MAX_SECONDS, RUN_MAX_SHOTS, RUN_VIDEO_FPS = 15, 120, 10, 8
RUN_TAG = "[run]"
RUN_SCRIPT_MARK = "run.init.gradle.kts"
# build.sh dist (TLG-109): installDist's folder (distributionBaseName "skate"), the game jars an installed CLI exports
# with, and where the AI kit sits in the engine's jars (AiKit.RESOURCES).
DIST_TASKS = (":installDist", ":gameJar")
DIST_INSTALL = "build/install/skate"
DIST_GAME_JARS = "build/libs/skate-game*.jar"
DIST_KIT = "templates/ai/"
DIST_TAG = "[dist]"
DIST_CLI_MAIN = "com.pafoid.skate.cli.SkateCliKt"  # bin/skate's main class; an older dist's bin/skate was the editor
PROJECT_CREATE_S = 600  # limit of the skate create of build.sh project
# cmd.exe takes 8191 characters: what skate.bat may get as scenario files; its own java line needs the rest (TLG-193)
SCENARIO_ARGS_MAX = 6000
SCENARIO_TAG = "[scenario]"
SCENARIO_SLOTS = 2  # scenario jobs at once (TLG-131): beside the Gradle slots, not in them
SCENARIO_DIR = "Scenarios"  # ScenarioFiles.DIR
SCENARIO_EXT = ".scenario.json"  # ScenarioFiles.EXTENSION
DEFAULT_AVD = "Medium_Phone_API_37.0"
EMULATOR_IDLE_S = 900
EMULATOR_CHECK_S = 600
EMULATOR_STOP_S = 60
# For the git commands that look at the whole working tree: Windows git where the checkout is on a Windows drive.
GIT = str(Path(__file__).resolve().parent / "shims" / "git")
DEVICE_TAG = "[android-device]"
TEST_TASKS = ("test", "testGpu")  # the Gradle test tasks a job can run in each project
ALL_TEST_TASKS = (*TEST_TASKS, "testGameJar", "testDebugUnitTest", "connectedDebugAndroidTest")
MODULES = {"": "", "engine-runtime": ":engine-runtime", "engine-desktop": ":engine-desktop", "tools:cli": ":tools:cli",
           "tools:mcp": ":tools:mcp", "guards": ":guards", "services:online": ":online"}
# TLG-140: the online service (NET-22 §5) is an included build (settings.gradle includeBuild), not a project: its
# tasks are :online:<task>. An unqualified lint adds its detekt, a plain clean its clean.
ONLINE_BUILD = "services/online/build.gradle.kts"
# TLG-112 (TLG-106 phase A): the projects whose tests `build.sh test` and `gpu` run, with their test sources. The root
# project always runs; another runs when its test sources exist, and a --tests pattern goes to the projects whose test
# sources hold a class it matches.
TEST_PROJECTS = (("", "src/test"), (":engine-runtime", "engine-runtime/src/test"),
                 (":engine-desktop", "engine-desktop/src/test"), (":guards", "guards/src/test"))
PATTERN_PROJECTS = ((":tools:cli", "tools/cli/src/test"), (":tools:mcp", "tools/mcp/src/test"),
                    (":online", "services/online/src/test"))
TOP_CLASS_RE = re.compile(r"^(?:@\S+ )*(?:(?:public|internal|private|open|abstract|final|sealed) )*class (\w+)", re.M)
# A file whose top-level class carries the gpu tag (@GpuTest at column 0) holds only testGpu's tests
GPU_CLASS_RE = re.compile(r'^@(?:GpuTest\b|Tag\("gpu"\))', re.M)
GPU_ANY_RE = re.compile(r'@(?:GpuTest\b|Tag\("gpu"\))')
RHI_VALUES = {"vulkan": "vulkan", "gl": "opengl", "opengl": "opengl"}
PROFILE_DIR = "build/jfr"
# Where the Vulkan loader finds explicit layers on Windows (LunarG SDK and driver installs register their manifests here).
VK_LAYER_KEYS = (r"HKLM\SOFTWARE\Khronos\Vulkan\ExplicitLayers", r"HKCU\SOFTWARE\Khronos\Vulkan\ExplicitLayers")
VK_VALIDATION_MANIFEST = "vklayer_khronos_validation.json"
HEARTBEAT_STALE_S = 15     # older than this: the builder may be busy; the client checks its pid
HEARTBEAT_DEAD_S = 300     # older than this, or no live pid: the builder is down
HEARTBEAT_PERIOD_S = 2     # the heartbeat thread rewrites state.json this often, whatever tick() is doing
RESULT_TTL_S = 24 * 3600
RESTART_MARKER = "restart"  # in the spool: drain and re-exec (TLG-126)
# TLG-134: exec keeps the pid, so a re-exec is invisible from outside unless the builder says so. The old process
# hands its sha and the restart count to the new one in this variable; each re-exec also appends a line to RESTART_LOG.
RESTART_ENV = "SKATE_BUILDER_RESTARTED"
RESTART_LOG = "restarts.log"
HISTORY_DIR = "history"  # in the spool: one JSON line per finished job and day (TLG-165)
MAX_ATTEMPTS = 2

EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_DOWN, EXIT_INFRA, EXIT_RUNNING = 0, 1, 2, 69, 70, 75
STATUS_EXIT = {"passed": EXIT_OK, "reused": EXIT_OK, "failed": EXIT_FAILED, "timed_out": EXIT_FAILED, "cancelled": EXIT_FAILED,
               "refused": EXIT_USAGE, "infra_failed": EXIT_INFRA}
EXIT_JOLT = 71  # what the client returns for an infra_failed job that jolt_blocked() explains (TLG-205)

# A detekt finding as its console reports print it: `<file>.kt:<line>:<col>: <message> [<RuleId>]`, or the older
# `<RuleId> - ... at <file>.kt:<line>:<col>`. Kotlin's own `e:`/`w:` lines are not findings.
LINT_FINDING = re.compile(r"^(?![ew]: )\S.*\.kts?:\d+:\d+: .* \[\w+\]$|^\s*\w+ - .* at \S.*\.kts?:\d+:\d+")
LINT_FINDINGS_MAX = 40

# Not at a line start: a failed build's log glues it to the end of the "Run with --scan" line.
GRADLE_DEPRECATED = "Deprecated Gradle features were used"
SMART_APP_CONTROL = re.compile(r"An Application Control policy has blocked this file")
JOLT_BLOCK = re.compile(r"joltjni\.dll: An Application Control policy has blocked this file")
COMPILER_CRASH = "compiler_crash"
# A task that failed on a compiler crash, as Gradle's summary gives it (code that does not compile: "Compilation error").
INTERNAL_COMPILER_ERROR = re.compile(r"Execution failed for task '(:[^']+)'\.\s*\n> [^\n]*\n\s+> Internal compiler error")
# Order matters: the first match names the failure. Smart App Control comes first because a blocked native library
# makes every later class that needs it throw NoClassDefFoundError, which would otherwise read as stale classes.
INFRA_SIGNATURES = [
    # Windows Smart App Control blocks an unsigned DLL (joltjni.dll) while its cloud reputation check has not answered
    # (PHY-42, docs/bugs.md); the same file loads moments later.
    ("smart_app_control", SMART_APP_CONTROL),
    ("stop_command_received", re.compile(r"Gradle build daemon has been stopped: stop command received")),
    ("compiler_broken", re.compile(r"Could not initialize class \S*FirErrors|NoClassDefFoundError: \S*org/jetbrains/kotlin|NoClassDefFoundError: Could not initialize class org\.jetbrains\.kotlin")),
    ("compile_oom", re.compile(r"OutOfMemoryError: GC overhead limit exceeded|Not enough memory to run compilation|OutOfMemoryError: Java heap space")),
    ("locked_results", re.compile(r"Unable to delete (directory|file) .*test-results|test-results.*(being used by another process|locked)")),
    ("daemon_unreachable", re.compile(r"Could not connect to the Gradle daemon|Timeout waiting to lock|Could not receive a message from the daemon")),
    # TLG-171: the incremental Kotlin compiler trips over its own stale output of another file; [crashed_modules] names
    # what to clean. Before stale_classes: the crash's stack may name a missing method.
    (COMPILER_CRASH, re.compile(r"Exception during IR lowering")),
    ("stale_classes", re.compile(r"java\.lang\.(NoSuchMethodError|NoClassDefFoundError|AbstractMethodError)")),
    ("emulator_down", re.compile(re.escape(DEVICE_TAG) + r" (emulator did not boot|adb failed)")),
    ("run_host_failed", re.compile(re.escape(RUN_TAG) + r" window helper failed")),
]


def env_float(name: str, default: float) -> float:
    try:
        return float(os.environ.get(name, default))
    except ValueError:
        return default


def code_sha256(data: bytes | None = None) -> str:
    """sha256 of builder.py: the file on disk now, or the given bytes (master's copy)."""
    return hashlib.sha256(Path(__file__).resolve().read_bytes() if data is None else data).hexdigest()


def unknown_fields(req: dict, known) -> list[str]:
    """Fields the request sets (a non-empty value) that a builder reading only `known` would silently drop."""
    def set_(v) -> bool:
        return v not in (None, False, "", [], {})
    top = [k for k, v in req.items() if set_(v) and k not in known and k not in SERVER_FIELDS]
    run = req.get("run") if "run" in known else None
    nested = [f"run.{k}" for k, v in (run if isinstance(run, dict) else {}).items()
              if set_(v) and k not in RUN_BASE_KEYS and f"run.{k}" not in known]
    return sorted(top + nested)


def spool() -> Path:
    return Path(os.environ.get("SKATE_BUILDER_HOME", Path.home() / ".skate-builder"))


def ensure_dirs(root: Path) -> None:
    for d in ("queue", "running", "jobs", "cancel"):
        (root / d).mkdir(parents=True, exist_ok=True)


def write_json(path: Path, data: dict) -> None:
    tmp = path.with_name(f".{path.name}.{os.getpid()}.{threading.get_ident()}.tmp")
    tmp.write_text(json.dumps(data, indent=1))
    os.replace(tmp, path)


def read_json(path: Path) -> dict | None:
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError):
        return None


def default_gradle() -> list[str]:
    return ["cmd.exe", "/c", "gradlew.bat"]


def gradle_cmd() -> list[str]:
    raw = os.environ.get("SKATE_BUILDER_GRADLE")
    return shlex.split(raw) if raw else default_gradle()


def requester_for(worktree: Path) -> str:
    if os.environ.get("SKATE_BUILDER_REQUESTER"):
        return os.environ["SKATE_BUILDER_REQUESTER"]
    if worktree.parent.name.endswith("-worktrees"):
        return "skate-integrator" if worktree.name == "integration" else "skate-" + worktree.name
    return "skate-lead"


def priority_of(requester: str) -> str:
    """skate-landing is land.sh's worktree (TLG-182): every agent that lands waits for its build."""
    return "high" if requester in ("skate-lead", "skate-integrator", "skate-landing") else "normal"


# ---------------------------------------------------------------------------------------------------------------- jobs

def build_request(verb: str, worktree: Path, module: str = "", tests: list[str] | None = None,
                  rerun: bool = False, rhi: str = "", ci: bool = False, profile: bool = False,
                  android: str = "", serial: str = "", run: dict | None = None, baseline: bool = False,
                  scenario: dict | None = None, device_scenario: str = "", create: dict | None = None) -> dict:
    """Maps a client verb to an allowlisted Gradle request. Raises ValueError for anything else."""
    if baseline and verb != "lint":
        raise ValueError("--baseline applies to lint only")
    # `--module root` (TLG-104) is the root project: the same as no module, except that lint runs `:detekt` in the root
    # project only instead of `detekt` in every project.
    root_only = module == "root"
    if root_only:
        module = ""
    if scenario and verb != "scenario":
        raise ValueError("--windowed and --update-baselines apply to scenario only")
    if verb == "scenario":
        if module or root_only or tests or rerun or rhi or ci or profile or serial or run or baseline:
            raise ValueError("scenario takes a project, scenario files, --windowed and --update-baselines")
        return scenario_request(worktree, scenario or {})
    if device_scenario and not (verb == "android" and android == "device"):
        raise ValueError("--scenario applies to android device only (build.sh scenario runs a project's scenarios)")
    if verb == "android":
        return android_request(worktree, android, module, tests or [], rerun, bool(rhi or ci or profile), serial,
                               device_scenario)
    if verb == "run":
        if module or tests or rerun or rhi or ci or profile or serial:
            raise ValueError("run takes only a target and --bin, --seconds, --shot, --video, --project, --scene, --play, "
                             "--script, --input")
        return run_request(worktree, run or {})
    if run:
        raise ValueError("--bin, --seconds, --shot, --video, --project, --scene, --play, --script and --input apply to run "
                         "only")
    if verb == "check":
        if module or root_only or rhi or ci or profile or serial:
            raise ValueError("check takes only --tests and --rerun")
        return check_request(worktree, tests or [], rerun)
    if verb in ("dist", "project"):
        if module or tests or rerun or rhi or ci or profile or serial:
            raise ValueError("dist installs the whole engine (installDist); it takes no options" if verb == "dist" else
                             "project takes a template and a folder")
        who = requester_for(worktree)
        return {"v": PROTOCOL, "requester": who, "worktree": str(worktree), "lane": "unit", "tasks": list(DIST_TASKS),
                "tests": [], "rerun": False, "env": {}, "profile": False, "dist": True,
                **({"create": create_spec(worktree, create or {})} if verb == "project" else {}),
                "priority": priority_of(who)}
    if verb == "guards":
        # TLG-133: every architecture guard, always rerun: the guards read files no test task declares as an input
        # (docs, tools/, the whole checkout), so an up-to-date :test would skip a change that breaks one
        if module or root_only or tests or rerun or rhi or ci or profile or serial:
            raise ValueError("guards runs every architecture guard (always rerun); it takes only --changed")
        verb, tests, rerun = "test", [GUARDS_PATTERN], True
    if serial:
        raise ValueError("--serial applies to android device only")
    if module == "android":
        # TLG-111: lint only; the android lane passes -Pskate.android=true and gives the job ANDROID_HOME (android_env)
        if verb != "lint":
            raise ValueError("--module android applies to lint only (build.sh android <command> runs the rest)")
        if rerun or rhi or ci or profile:
            raise ValueError("--rerun, --rhi, --ci and --profile do not apply to lint")
        if tests:
            raise ValueError("--tests only applies to test and gpu")
        who = requester_for(worktree)
        return {"v": PROTOCOL, "requester": who, "worktree": str(worktree), "lane": "android",
                "tasks": [":android:" + ("detektBaseline" if baseline else "detekt")], "tests": [], "rerun": False,
                "env": {}, "profile": False, "priority": priority_of(who)}
    if module not in MODULES:
        raise ValueError(f"unknown module '{module}' (allowed: root, {', '.join(m for m in MODULES if m)}"
                         + (", android (lint only)" if verb == "lint" else "") + ")")
    prefix = MODULES[module]
    tests = tests or []
    task_tests: dict[str, list[str]] = {}
    for t in tests:
        if not re.fullmatch(r"[A-Za-z0-9_.*$ -]+", t):
            raise ValueError(f"bad --tests pattern '{t}'")
    if verb in ("test", "gpu"):
        task = "test" if verb == "test" else "testGpu"
        lane = "unit" if verb == "test" else "gpu"
        if verb == "gpu" and (module.startswith(("tools:", "services:")) or module == "guards"):
            raise ValueError(f"{module} has no GPU tests (testGpu: root, engine-runtime, engine-desktop)")
        if module or root_only:
            tasks = [f"{prefix}:{task}"]
            route_tests(worktree, tests, gpu=verb == "gpu", only=prefix, strict=True)
        else:
            routes = route_tests(worktree, tests, gpu=verb == "gpu", strict=True)
            tasks = [f"{p}:{task}" for p in routes]
            if list(routes) != [""]:
                task_tests = {f"{p}:{task}": pats for p, pats in routes.items()}
    elif verb == "compile":
        lane, tasks = "unit", [f"{prefix}:compileKotlin", f"{prefix}:compileTestKotlin"]
        if not module and not root_only:
            # TLG-112, TLG-179: the other projects' test sources too, once they hold tests (this compiles their main code);
            # not the online service, a standalone build no engine change can break
            tasks += [f"{p}:compileTestKotlin" for p, _ in TEST_PROJECTS + PATTERN_PROJECTS
                      if p and p != MODULES["services:online"] and test_classes(worktree, p)]
    elif verb == "clean":
        # Unqualified, like lint: a stale Kotlin cache is as often in engine-runtime as in root (TLG-174)
        lane, tasks = "unit", [f"{prefix}:clean" if module or root_only else "clean"]
        if not module and not root_only and (worktree / ONLINE_BUILD).is_file():
            tasks.append(f"{MODULES['services:online']}:clean")
    elif verb == "gamejar":
        # TLG-173: packs the three game jars and runs the tests tagged gamejar on them (:test leaves them out)
        if module or root_only:
            raise ValueError("gamejar tests the packed game jars (:testGameJar); it takes only --rerun")
        lane, tasks = "unit", [":testGameJar"]
    elif verb == "lint":
        # Unqualified, Gradle runs the task in every project that has it; --module narrows it to one.
        task = "detektBaseline" if baseline else "detekt"
        lane, tasks = "unit", [f"{prefix}:{task}" if module or root_only else task]
        if not module and not root_only and (worktree / ONLINE_BUILD).is_file():
            # An unqualified task does not reach an included build: name the service's
            tasks.append(f"{MODULES['services:online']}:{task}")
    elif verb == "full":
        if module or tests:
            raise ValueError("full runs the whole suite (test testGpu); it takes no module or filters")
        lane, tasks = "full", ["test", "testGpu"]
    else:
        raise ValueError(f"unknown verb '{verb}'")
    if rerun and verb == "lint":
        raise ValueError("--rerun applies to test and gpu")
    if tests and verb not in ("test", "gpu"):
        raise ValueError("--tests only applies to test and gpu")
    env: dict[str, str] = {}
    if rhi:
        if rhi not in RHI_VALUES:
            raise ValueError(f"bad --rhi '{rhi}' (allowed: vulkan, gl)")
        env["SKATE_RHI"] = RHI_VALUES[rhi]
    if ci:
        env["CI"] = "true"
    if (env or profile) and verb not in ("test", "gpu", "full"):
        raise ValueError("--rhi, --ci and --profile only apply to test, gpu and full")
    if profile:
        if verb == "full":
            raise ValueError("--profile records one filtered run: use it with test or gpu")
        rerun = True  # an up-to-date test task records nothing
    req = {"v": PROTOCOL, "requester": requester_for(worktree), "worktree": str(worktree), "lane": lane,
           "tasks": tasks, "tests": tests, "rerun": rerun, "env": env, "profile": profile,
           "priority": priority_of(requester_for(worktree))}
    if task_tests:
        # Only when a job runs another project's tests: a root-only job stays the request an older builder takes
        req["task_tests"] = task_tests
    return req


# TLG-127: the test policy (docs/audit/2026-12-16-testing-load.md §2, human-approved 2026-12-16), enforced in the client.
TEST_POLICY = "docs/audit/2026-12-16-testing-load.md §2"
WIDE_GPU_OK = "skate-integrator"  # may run GPU tests without naming classes, for the lane's whole limit
TEST_CLASS_NAMED = re.compile(r"(?:^|\.)[A-Z]\w*(?:[.$]|$)")


def policy_refusal(verb: str, req: dict) -> str:
    """Why the test policy refuses this request, or empty: only the integrator runs GPU tests without naming their
    classes. A package of them (engine.render.*) can hold the GPU for over half an hour (TLG-175)."""
    tests = req.get("tests", [])
    if verb != "gpu" or req.get("requester") == WIDE_GPU_OK or (tests and all(map(TEST_CLASS_NAMED.search, tests))):
        return ""
    return (f"an agent's build.sh gpu names each test class. Test policy ({TEST_POLICY}): run only the @GpuTest "
            f"classes covering your change, e.g. build.sh gpu --tests "
            f"\"com.pafoid.skate.engine.render.RuntimeMeshGpuTest\"; the broad run is {WIDE_GPU_OK}'s")


def policy_notes(verb: str, req: dict) -> list[str]:
    """Advice printed with a request the policy lets through (the job still runs)."""
    if (req.get("run") or {}).get("script"):
        import ui_script
        try:
            ui_script.Rules(Path(req["worktree"]))
        except LookupError as e:
            return [f"note: the UI script was not checked before queueing: {e}"]
    tests = req.get("tests", [])
    guards = [t for t in tests if ".architecture." in f".{t}" or t.startswith("architecture.")]
    if verb == "test" and guards and len(guards) < len(tests):
        return [f"note: the architecture guards ride along with this package run. Test policy ({TEST_POLICY}): "
                "while you work, run only your classes; build.sh check runs both, and lint, before the commit."]
    return []


# TLG-133 (docs/design/QA-67.md): build.sh guards runs this pattern; --changed skips it when every path changed since
# the merge base with GUARDS_BASE is a Markdown file under docs/ or a file under .issues/.
GUARDS_PATTERN = "com.pafoid.skate.architecture.*"
GUARDS_BASE = "master"


def is_guards(req: dict) -> bool:
    """A `build.sh guards` job: every guard, rerun (the same request as test --tests GUARDS_PATTERN --rerun)."""
    return req.get("tests") == [GUARDS_PATTERN] and bool(req.get("rerun")) and req.get("lane") == "unit"


def guards_skippable(path: str) -> bool:
    """Whether a change to [path] cannot break a guard: a Markdown file under docs/, or a tracker file."""
    return (path.startswith("docs/") and path.lower().endswith(".md")) or path.startswith(".issues/")


def changed_files(worktree: Path, base: str) -> tuple[str, list[str]]:
    """(merge base, every path changed since the merge base of [base] and HEAD: commits, working tree, untracked).
    Names only, renames as a deletion and an addition, the two git calls at once (a full diff stats and reads every
    changed file, seconds on /mnt/c). Raises ValueError without a merge base."""
    mb = subprocess.run(["git", "merge-base", base, "HEAD"], cwd=worktree, capture_output=True, text=True)
    if mb.returncode != 0 or not mb.stdout.strip():
        raise ValueError(f"no merge base between '{base}' and HEAD (is '{base}' a branch or commit?)")
    sha = mb.stdout.strip()
    calls = [[GIT, "diff", "--name-only", "--no-renames", "-z", sha],
             [GIT, "ls-files", "--others", "--exclude-standard", "-z"]]
    procs = [subprocess.Popen(c, cwd=worktree, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True,
                              encoding="utf-8", errors="replace") for c in calls]
    files: list[str] = []
    for proc in procs:
        stdout, _ = proc.communicate()
        files += [f for f in stdout.split("\0") if f]
    return sha, list(dict.fromkeys(files))


def guards_selection(worktree: Path, base: str = GUARDS_BASE) -> tuple[bool, str]:
    """`guards --changed`: (run the guards?, the line that says why)."""
    return guards_decision(base, *changed_files(worktree, base))


def guards_decision(base: str, mb: str, files: list[str]) -> tuple[bool, str]:
    """[guards_selection] for the paths [files] changed since the merge base [mb]; check decides with it too."""
    need = [f for f in files if not guards_skippable(f)]
    since = f"since {base} ({mb[:9]})"
    if not files:
        return False, f"guards skipped (--changed): nothing changed {since}"
    if not need:
        return False, (f"guards skipped (--changed): the {len(files)} path(s) changed {since} are all Markdown under "
                       "docs/ or .issues/ files")
    shown = ", ".join(need[:3]) + (f" and {len(need) - 3} more" if len(need) > 3 else "")
    return True, f"guards --changed: {len(need)} of {len(files)} path(s) changed {since} can break a guard ({shown})"


def test_classes(worktree: Path, project: str) -> list[tuple[str, Path]]:
    """[project]'s test classes as (fully qualified name, file), named after their files (one class per file, as the
    repo writes them). Empty when the project has no test sources."""
    src = dict(TEST_PROJECTS + PATTERN_PROJECTS)[project]
    found: list[tuple[str, Path]] = []
    for lang, ext in (("kotlin", ".kt"), ("java", ".java")):
        base = Path(worktree) / src / lang
        if not base.is_dir():
            continue
        for d, _, files in os.walk(base):
            for f in files:
                if f.endswith(ext):
                    path = Path(d) / f
                    rel = path.relative_to(base).with_suffix("")
                    found.append((".".join(rel.parts), path))
    return found


def pattern_matches(pattern: str, fqcn: str) -> bool:
    """Whether Gradle's `--tests [pattern]` can select tests of class [fqcn]. `*` matches anything; a pattern that
    starts with an upper-case letter matches the simple class name; up to two trailing segments may be a method or a
    nested class (`a.FooTest.works`, `FooTest.Inner.works`, `FooTest$Inner`)."""
    name = fqcn.rsplit(".", 1)[-1] if pattern[:1].isupper() else fqcn
    candidate = re.sub(r"\$[^.*]*", "", pattern)  # a nested class by its binary name (Outer$Inner) is in Outer's file
    for _ in range(3):
        if re.fullmatch(".*".join(re.escape(part) for part in candidate.split("*")), name):
            return True
        if "." not in candidate:
            return False
        candidate = candidate.rsplit(".", 1)[0]
        if not re.search(r"[A-Za-z]", candidate):
            return False
    return False


def lane_holds(path: Path, gpu: bool) -> bool:
    """Whether the test file can hold tests for testGpu ([gpu]) or for test (a file tagged gpu at class level cannot)."""
    try:
        text = path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return True
    return bool(GPU_ANY_RE.search(text)) if gpu else not GPU_CLASS_RE.search(text)


def declared_classes(found: list[tuple[str, Path]]) -> list[tuple[str, Path]]:
    """The top-level classes the files of [found] declare, for a class that is not named after its file."""
    def read(entry: tuple[str, Path]) -> list[tuple[str, Path]]:
        name, path = entry
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            return []
        package = name.rpartition(".")[0]
        return [(f"{package}.{c}" if package else c, path) for c in TOP_CLASS_RE.findall(text)]
    with ThreadPoolExecutor(16) as pool:
        return [c for classes in pool.map(read, found) for c in classes]


def unmatched_note(pattern: str, ran: list[str], elsewhere: list[str]) -> str:
    """Why a --tests pattern is refused: [ran] and [elsewhere] are project prefixes."""
    names = {p: m or "root" for m, p in MODULES.items()}
    text = f"--tests '{pattern}' matches no test class in {', '.join(names[p] for p in ran)}"
    if elsewhere:
        text += "; it matches classes in " + ", ".join(names[p] for p in elsewhere)
    return text + ": nothing was queued"


def route_tests(worktree: Path, patterns: list[str], gpu: bool = False, listed=None, only: str | None = None,
                strict: bool = False) -> dict[str, list[str]]:
    """The projects (prefixes, "" for root) a test or gpu job runs, each with the --tests patterns it gets.
    Unfiltered: root plus every TEST_PROJECTS project with test sources. Filtered: each pattern goes to the projects
    whose test classes it matches, PATTERN_PROJECTS included for test; when it matches in several, a project where
    every match belongs to the other lane (gpu-only files for test, untagged ones for gpu) is left out, so Gradle does
    not fail it with "no matching tests". A pattern that matches nothing goes to root, or raises ValueError when
    [strict]: beside a pattern that matches, Gradle would pass without a word about it. [only]: the one project of
    --module. [listed]: a stand-in for test_classes(worktree, project) that already knows the files."""
    listed = listed or (lambda p: test_classes(worktree, p))
    if not patterns:
        return {p: [] for p, _ in TEST_PROJECTS if not p or listed(p)} if only is None else {only: []}
    order = [p for p, _ in TEST_PROJECTS + PATTERN_PROJECTS]
    runs = [only] if only is not None else [p for p, _ in TEST_PROJECTS + (() if gpu else PATTERN_PROJECTS)]
    classes = {p: listed(p) for p in order}
    if not any(classes.values()):
        return {only or "": list(patterns)}
    declared: dict[str, list[tuple[str, Path]]] = {}
    routes: dict[str, list[str]] = {}
    for pattern in patterns:
        def matches(index: dict[str, list[tuple[str, Path]]]) -> dict[str, list[Path]]:
            hits = {p: [path for name, path in found if pattern_matches(pattern, name)] for p, found in index.items()}
            return {p: paths for p, paths in hits.items() if paths}
        found = matches(classes)
        if not any(p in runs for p in found):
            declared = declared or {p: declared_classes(c) for p, c in classes.items()}
            found = {**matches(declared), **found}
        hits = {p: paths for p, paths in found.items() if p in runs}
        if strict and not hits:
            raise ValueError(unmatched_note(pattern, [p for p in runs if classes[p]] or runs,
                                            [p for p in order if p in found]))
        if len(hits) > 1:
            hits = {p: paths for p, paths in hits.items() if any(lane_holds(f, gpu) for f in paths)} or hits
        for p in hits or [only or ""]:
            routes.setdefault(p, []).append(pattern)
    return {p: routes[p] for p in order if p in routes}


# ------------------------------------------------------------------------------- one check before the commit (TLG-164)
# The parts of a check: "tests" (the given patterns), "guards", and "lint <module>" for each module the branch changed.
CHECK_VERSION = 1  # part of every stored hash: raise it when a part starts to run or read something else
CHECK_KEEP = 8     # passed trees remembered per part
CHECK_LINT_CONFIG = "config/detekt/"
CHECK_BUILD_FILES = {"build.gradle.kts", "build.gradle", "settings.gradle", "settings.gradle.kts", "gradle.properties",
                     ".editorconfig"}
CHECK_NOTES = ("docs/design/", "docs/testing/")  # Markdown here is for people: no test reads it


def check_request(worktree: Path, tests: list[str], rerun: bool) -> dict:
    """The request of a check. It names no Gradle task: the server plans them when the job starts."""
    for t in tests:
        if not re.fullmatch(r"[A-Za-z0-9_.*$ -]+", t):
            raise ValueError(f"bad --tests pattern '{t}'")
    who = requester_for(worktree)
    return {"v": PROTOCOL, "requester": who, "worktree": str(worktree), "lane": "unit", "tasks": [],
            "tests": list(dict.fromkeys(tests)), "rerun": rerun, "env": {}, "profile": False, "check": True,
            "priority": priority_of(who)}


def check_git(worktree: Path, *args: str, stdin: str | None = None) -> str:
    r = subprocess.run(["git", *args], cwd=worktree, input=stdin, capture_output=True, text=True, encoding="utf-8",
                       errors="surrogateescape", env={**os.environ, "GIT_OPTIONAL_LOCKS": "0"})
    if r.returncode != 0:
        raise ValueError(f"git {args[0]}: {r.stderr.strip() or r.returncode}")
    return r.stdout


def check_listing(worktree: Path, commit: str) -> dict[str, str]:
    """{path: "<mode> <blob>"} of a commit."""
    files = {}
    for entry in check_git(worktree, "ls-tree", "-r", "-z", commit).split("\0"):
        if entry:
            meta, path = entry.split("\t", 1)
            mode, _, blob = meta.split(" ")
            files[path] = f"{mode} {blob}"
    return files


def check_snapshot(worktree: Path, base: str = GUARDS_BASE) -> dict:
    """The worktree as it is now: "files" {path: "<mode> <blob>"} (commits, working tree, untracked, not ignored), so
    committing a tree does not change it; "stamps" {path: [size, mtime]} of the uncommitted files, which show an edit
    that was undone; "base", "mb" and "changed", the paths that differ from the merge base. Raises ValueError without a
    merge base."""
    mb = subprocess.run(["git", "merge-base", base, "HEAD"], cwd=worktree, capture_output=True, text=True).stdout.strip()
    if not mb:
        raise ValueError(f"no merge base between '{base}' and HEAD (is '{base}' a branch or commit?)")
    head = check_git(worktree, "rev-parse", "HEAD").strip()
    with ThreadPoolExecutor(max_workers=4) as pool:
        listing = pool.submit(check_listing, worktree, head)
        before = pool.submit(check_listing, worktree, mb)
        raw = pool.submit(check_git, worktree, "diff", "--raw", "--no-renames", "--no-abbrev", "-z", head)
        untracked = pool.submit(check_git, worktree, "ls-files", "--others", "--exclude-standard", "-z")
        files, old = listing.result(), before.result()
        entries = raw.result().split("\0")
        modes = {path: meta.split(" ")[1] for meta, path in zip(entries[0::2], entries[1::2])}
        modes.update({path: "100644" for path in untracked.result().split("\0") if path})
    stamps: dict[str, list[int]] = {}
    to_hash = []
    for path, mode in modes.items():
        file = worktree / path
        files.pop(path, None)
        try:
            st = file.lstat()
        except OSError:
            continue
        stamps[path] = [st.st_size, st.st_mtime_ns]
        if file.is_symlink():
            files[path] = f"120000 {os.readlink(file)}"
        elif file.is_dir():
            files[path] = f"{mode} folder"  # a nested repository
        else:
            to_hash.append(path)
    if to_hash:
        blobs = check_git(worktree, "hash-object", "--stdin-paths", stdin="".join(p + "\n" for p in to_hash)).split()
        files.update({path: f"{modes[path]} {blob}" for path, blob in zip(to_hash, blobs, strict=True)})
    changed = sorted(p for p in files.keys() | old.keys() if files.get(p) != old.get(p))
    return {"base": base, "mb": mb, "files": files, "stamps": stamps, "changed": changed}


def check_reads(part: str, path: str) -> bool:
    """Whether a change to [path] can change the result of [part]; when in doubt, yes."""
    if part == "guards":
        return not guards_skippable(path)
    if part == "tests":
        # Tests run in the repository root and read assets/, docs/ and src/
        return not (path.startswith(".issues/") or (path.startswith(CHECK_NOTES) and path.lower().endswith(".md")))
    import lint_local
    module = part.removeprefix("lint ")
    folder = lint_local.MODULES[module][0]
    return (lint_local.module_of(path) == module or path == f"{folder}/detekt-baseline.xml".lstrip("/")
            or path.startswith((CHECK_LINT_CONFIG, "gradle/", "buildSrc/"))
            or path.rsplit("/", 1)[-1] in CHECK_BUILD_FILES)


def check_print(part: str, files: dict[str, str], tests: list[str]) -> str:
    """The hash of all that decides [part]'s result: the files it reads, and for the tests their patterns."""
    h = hashlib.sha256(json.dumps([CHECK_VERSION, part, sorted(tests) if part == "tests" else []]).encode())
    for path in sorted(files):
        if check_reads(part, path):
            h.update(f"{path}\0{files[path]}\0".encode("utf-8", "surrogateescape"))
    return h.hexdigest()


def check_lint_modules(worktree: Path, changed: list[str]) -> list[str]:
    """The modules to lint: those with a changed Kotlin source or baseline; all but :android when detekt's own
    configuration changed."""
    import lint_local
    whole = any(p.startswith(CHECK_LINT_CONFIG) for p in changed)
    touched = {lint_local.module_of(p) for p in changed}
    return [m for m, (folder, _) in lint_local.MODULES.items() if (worktree / folder).is_dir() and
            (m in touched or f"{folder}/detekt-baseline.xml".lstrip("/") in changed or (whole and m != "android"))]


def landing_request(worktree: Path, tests: list[str]) -> dict:
    """land.sh's one job (TLG-187) for the commit in [worktree]: every main and test class compiles, the given tests and
    every guard run. A plain request, not a planned check, so a builder that runs older code than landing's client takes
    it too. Gradle works on several projects at once: 167 s instead of 308 s, measured on an engine-runtime change."""
    classes = check_classes(check_listing(worktree, "HEAD"))
    tests = [*tests, GUARDS_PATTERN]
    routes = route_tests(worktree, tests, listed=lambda p: classes(worktree, p))
    req = build_request("compile", worktree)
    return {**req, "tasks": [*req["tasks"], *(f"{p}:test" for p in routes)], "tests": tests, "rerun": True,
            "task_tests": {f"{p}:test": patterns for p, patterns in routes.items()},
            "env": {"GRADLE_OPTS": "-Dorg.gradle.parallel=true"}}


def check_store(root: Path, worktree: str) -> Path:
    return root / "checks" / f"{Path(worktree).name}-{hashlib.sha1(str(worktree).encode()).hexdigest()[:8]}.json"


def check_parts(root: Path, worktree: Path, snap: dict, tests: list[str], rerun: bool) -> tuple[list[dict], str]:
    """(the check's parts for the tree [snap], what guards --changed says about it). A part whose hash passed before
    carries that pass in "reused", unless [rerun]."""
    guards, why = guards_decision(snap["base"], snap["mb"], snap["changed"])
    names = (["tests"] if tests else []) + (["guards"] if guards else [])
    names += [f"lint {m}" for m in check_lint_modules(worktree, snap["changed"])]
    passed = (read_json(check_store(root, str(worktree))) or {}).get("parts", {})
    parts = []
    for name in names:
        part = {"name": name, "print": check_print(name, snap["files"], tests)}
        hit = next((p for p in passed.get(name, []) if p["print"] == part["print"]), None)
        if hit and not rerun:
            part["reused"] = {"job": hit["job"], "at": hit["at"]}
        parts.append(part)
    return parts, why


def check_classes(files: dict[str, str]):
    """test_classes for the tree [files]: {project: its classes}, without listing the folders on the disk again."""
    def listed(worktree: Path, project: str) -> list[tuple[str, Path]]:
        src = dict(TEST_PROJECTS + PATTERN_PROJECTS)[project]
        found = [(re.fullmatch(re.escape(src) + r"/(?:kotlin|java)/(.+)\.(?:kt|java)", p), p) for p in files
                 if p.startswith(src + "/")]
        return [(m.group(1).replace("/", "."), worktree / p) for m, p in found if m]
    return listed


def check_start(root: Path, job: dict) -> tuple[dict, dict]:
    """(the snapshot of the tree a check job starts on, its plan): "parts" as check_parts gives them, "tasks" the Gradle
    tasks of the parts to run, "of" {task: {part: its --tests patterns}}, "rerun" the test tasks to run again even when
    up to date."""
    worktree = Path(job["worktree"])
    snap = check_snapshot(worktree)
    parts, why = check_parts(root, worktree, snap, job["tests"], job["rerun"])
    todo = [p["name"] for p in parts if not p.get("reused")]
    classes = check_classes(snap["files"])
    of: dict[str, dict[str, list[str]]] = {}
    for name, patterns in (("tests", job["tests"]), ("guards", [GUARDS_PATTERN])):
        if name in todo:
            for project, pats in route_tests(worktree, patterns, listed=lambda p: classes(worktree, p)).items():
                of.setdefault(f"{project}:test", {})[name] = pats
    for name in todo:
        if name.startswith("lint "):
            module = name.removeprefix("lint ")
            prefix = ":android" if module == "android" else MODULES["" if module == "root" else module]
            of[f"{prefix}:detekt"] = {name: []}
    rerun = [t for t, owners in of.items() if "guards" in owners or (job["rerun"] and "tests" in owners)]
    return snap, {"mb": snap["mb"], "base": snap["base"], "guards": why, "parts": parts, "tasks": list(of), "of": of,
                  "rerun": rerun}


def check_args(req: dict, options: list[str], tasks: list[str]) -> list[str]:
    """The Gradle arguments of a planned check: --continue, so one failure hides no other, then each task with its own
    --tests and --rerun (Gradle applies them to the task right before them). [tasks] may start with clean tasks."""
    plan = req["check_plan"]
    args = options + ([] if "--continue" in options else ["--continue"])
    for task in tasks:
        args.append(task)
        for pattern in dict.fromkeys(p for pats in plan["of"].get(task, {}).values() for p in pats):
            args += ["--tests", pattern]
        if task in plan["rerun"]:
            args.append("--rerun")
    return args


def check_task_failures(log_text: str) -> tuple[set[str], dict[str, str]] | None:
    """(the tasks Gradle reported, {failed task: the reason's first line}) of a run that failed; None when the log does
    not account for every failure it counts, or never got to its end."""
    seen = set(re.findall(r"^> Task (:\S+)", log_text, re.M))
    failed = {t: "" for t in re.findall(r"^> Task (:\S+) FAILED", log_text, re.M)}
    reasons = re.findall(r"Execution failed for task '(:[^']+)'[^\n]*\n> ([^\n]*)", log_text)
    failed.update({t: reason.strip() for t, reason in reasons})
    count = re.search(r"^FAILURE: Build completed with (\d+) failures", log_text, re.M)
    if not re.search(r"^BUILD FAILED", log_text, re.M) or len(failed) != (int(count.group(1)) if count else 1):
        return None
    return seen, failed


def check_cases(worktree: str, task: str, since: float) -> list[tuple[str, str, bool]]:
    """(class, test, failed) of each test [task] reported after [since]."""
    project = task.rsplit(":", 1)[0]
    folder = "services/online" if project == ":online" else project.strip(":").replace(":", "/")
    cases = []
    for f in (Path(worktree) / folder / "build/test-results/test").glob("*.xml"):
        try:
            if f.stat().st_mtime >= since:
                for case in ET.parse(f).getroot().iter("testcase"):
                    bad = case.find("failure") is not None or case.find("error") is not None
                    cases.append((case.get("classname", ""), case.get("name", ""), bad))
        except (OSError, ET.ParseError):
            continue
    return cases


def check_case_matches(pattern: str, cls: str, name: str) -> bool:
    """Whether --tests [pattern] selects this reported test, by its class (or an outer one) or its method. A
    parameterized test reported only as `[1] ...` counts for any method of its class."""
    wanted = re.compile(".*".join(re.escape(part) for part in pattern.replace("$", ".").split("*")))
    methods = {name, name.removesuffix("()"), name.split("(", 1)[0]}
    outer = cls.split("$")
    if pattern[:1].isupper():
        outer[0] = outer[0].rsplit(".", 1)[-1]  # Gradle matches such a pattern on the simple class name
    for i in range(1, len(outer) + 1):
        target = ".".join(outer[:i])
        if wanted.fullmatch(target) or any(wanted.fullmatch(f"{target}.{m}") for m in methods):
            return True
    return name.startswith("[") and "." in pattern and check_case_matches(pattern.rsplit(".", 1)[0], cls, "")


def is_guard_case(cls: str) -> bool:
    return cls.startswith(GUARDS_PATTERN.rstrip("*"))


def check_verdicts(job: dict, status: str, log_text: str, since: float) -> dict[str, tuple[str, str]]:
    """{part that ran: ("passed" | "failed" | "unknown", why)}. A part passes only when each of its tasks ended without
    failing and, where tests and guards shared a task, its own tests ran and passed there: a pattern that matches
    nothing fails a test job of its own, and the other part's tests must not hide that."""
    plan = job["check_plan"]
    todo = [p["name"] for p in plan["parts"] if not p.get("reused")]
    if status not in ("passed", "failed"):
        return {name: ("unknown", "the job did not finish") for name in todo}
    ended = (set(plan["tasks"]), {}) if status == "passed" else check_task_failures(log_text)
    if ended is None:
        return {name: ("failed", "the build failed outside a task or its log is incomplete") for name in todo}
    seen, failed = ended
    verdicts = {name: ("passed", "") for name in todo}
    for task, owners in plan["of"].items():
        cases = check_cases(job["worktree"], task, since) if len(owners) > 1 else []
        for name, patterns in owners.items():
            mine = [c for c in cases if any(check_case_matches(p, c[0], c[1]) for p in patterns)]
            bad = [c for c in cases if c[2]]
            if task not in seen:
                verdicts[name] = ("failed", f"{task} did not run")
            elif task in failed and not (failed[task].startswith("There were failing tests") and bad and mine
                                         and not any(c[2] for c in mine)
                                         and all(is_guard_case(c[0]) != (name == "guards") for c in bad)):
                verdicts[name] = ("failed", f"{task} failed")
            elif len(owners) > 1 and not mine:
                verdicts[name] = ("failed", f"no test ran in {task} for {', '.join(patterns)}")
    return verdicts


def check_finish(root: Path, job: dict, result: dict, failed: list[dict], log_text: str, start: dict | None,
                 since: float) -> None:
    """Adds a check's parts to its [result], fails it when a part did not pass, and stores the parts that passed on a
    tree that stayed the same during the run."""
    plan = job.get("check_plan")
    if not plan or start is None:
        result["check"] = {"parts": []}  # it ended before it was planned
        return
    verdicts = check_verdicts(job, result["status"], log_text, since)
    if result["status"] == "passed" and any(v != "passed" for v, _ in verdicts.values()):
        result.update(status="failed", exit=EXIT_FAILED)
    drift: list[str] | None = []
    if any(v != "unknown" for v, _ in verdicts.values()):
        try:
            end = check_snapshot(Path(job["worktree"]), start["base"])
            drift = [p for p in start["files"].keys() | end["files"].keys() | start["stamps"].keys()
                     if start["files"].get(p) != end["files"].get(p) or
                     (p in start["stamps"] and p in end["stamps"] and start["stamps"][p] != end["stamps"][p])]
        except (OSError, ValueError):
            drift = None  # nothing is known about the tree now: store nothing
    result["check_prints"] = [p["print"] for p in plan["parts"]]
    path = check_store(root, job["worktree"])
    store = (read_json(path) or {}).get("parts", {})
    unrun = [t for t in reused_tasks(log_text) if "tests" in plan["of"].get(t, {})]
    if len(unrun) == sum("tests" in owners for owners in plan["of"].values()):
        unrun = ["all"]
    parts = []
    for part in plan["parts"]:
        name = part["name"]
        if part.get("reused"):
            parts.append({"name": name, "status": "reused", **part["reused"]})
            continue
        status, why = verdicts[name]
        moved = drift is None or any(check_reads(name, p) for p in drift)
        result["tree_changed"] = result["tree_changed"] or moved
        parts.append({"name": name, "status": status, "why": why,
                      **({"unrun": unrun} if name == "tests" and status == "passed" and unrun else {})})
        kept = [p for p in store.get(name, []) if p["print"] != part["print"]]
        if status == "passed" and not moved:
            kept.insert(0, {"print": part["print"], "job": job["id"], "at": time.time()})
        elif status != "failed":
            continue
        store[name] = kept[:CHECK_KEEP]
    if verdicts:
        path.parent.mkdir(parents=True, exist_ok=True)
        write_json(path, {"worktree": job["worktree"], "parts": store})
    split = any(p["name"] == "guards" and p["status"] != "reused" for p in parts)
    guard = [f for f in failed if split and is_guard_case(f["test"])]
    result["failed"] = [f for f in failed if f not in guard][:50]
    result["guard_failures"] = guard[:50]
    result["check"] = {"mb": plan["mb"], "base": plan["base"], "guards": plan["guards"], "parts": parts}


def check_statuses(result: dict) -> dict[str, str]:
    """{part: "passed" | "failed" | "unknown" | "reused"} of a check's result; empty when it ended before its plan."""
    return {p["name"]: p["status"] for p in (result.get("check") or {}).get("parts", [])}


def check_tree(result: dict) -> str:
    """The tree of a finished check in the history: the hash of all its parts read. Empty when it ran no part, which
    repeats nothing."""
    if all(status == "reused" for status in check_statuses(result).values()):
        return ""
    return hashlib.sha1("".join(result["check_prints"]).encode()).hexdigest()[:16]


def check_stage(job: dict) -> str:
    """What `status` says about a running check: the parts it runs, once it is planned."""
    plan = job.get("check_plan")
    return ", ".join(p["name"] for p in plan["parts"] if not p.get("reused")) if plan else "planning"


def check_summary(entries: list[dict]) -> list[str]:
    """`summary`: what the day's checks ran and what they did not have to run again."""
    checks = [e["parts"] for e in entries if "parts" in e]
    if not checks:
        return []
    counts: dict[str, list[int]] = {}
    for parts in checks:
        for name, status in parts.items():
            c = counts.setdefault("lint" if name.startswith("lint ") else name, [0, 0, 0])
            c[0] += status != "reused"
            c[1] += status == "failed"
            c[2] += status == "reused"
    return [f"  checks: {len(checks)} jobs" + "".join(
        f"; {name} {counts[name][0]} run, {counts[name][1]} failed, {counts[name][2]} not run again"
        for name in ("tests", "guards", "lint") if name in counts)]


def check_part_line(part: dict) -> str:
    if part["status"] == "reused":
        at = time.strftime("%H:%M", time.localtime(part["at"]))
        return f"  {part['name']}: passed in job {part['job']} at {at}; not run again, no file it reads changed since"
    if part.get("unrun") == ["all"]:
        return f"  {part['name']}: result reused, no test ran: Gradle found the code and test environment unchanged"
    if part.get("unrun"):
        return f"  {part['name']}: passed (Gradle reused the result of {', '.join(part['unrun'])})"
    text = {"passed": "passed", "failed": "FAILED"}.get(part["status"], part["status"])
    return f"  {part['name']}: {text}" + (f" ({part['why']})" if part.get("why") else "")


def check_done_line(check: dict, tests: list[str], job_id: str) -> str:
    """What a green check puts in the agent's DONE line."""
    lint = [p["name"].removeprefix("lint ") for p in check["parts"] if p["name"].startswith("lint ")]
    guards = any(p["name"] == "guards" for p in check["parts"])
    return (f"DONE line: (tests: {' '.join(tests) or 'none given'}; "
            f"lint: {', '.join(lint) or 'n/a'}; guards: {'green' if guards else 'skipped'}; check: {job_id})")


def format_check(res: dict) -> str:
    check = res["check"]
    lines = [f"check {res['id']}: {res['status']} in {res['run_s']:.0f} s (queued {res['queued_s']:.0f} s, attempts "
             f"{res['attempts']}{', host failures retried: ' + ', '.join(res['infra']) if res['infra'] else ''})"]
    if res.get("note"):
        lines.append(f"note: {res['note']}")
    lines += [check_part_line(p) for p in check["parts"]]
    if check["parts"] and not any(p["name"] == "guards" for p in check["parts"]):
        lines.append(f"  {check['guards']}")
    t = res.get("totals") or {}
    if t.get("tests"):
        lines.append(f"tests and guards: {t['tests']} run, {t['failures']} failures, {t['errors']} errors, "
                     f"{t['skipped']} skipped")
    for title, failures in (("failed tests", res.get("failed")), ("guard failures", res.get("guard_failures"))):
        if failures:
            lines.append(f"{title} ({len(failures)}):")
            lines += [f"  FAILED {f['test']}: {f['message']}" for f in failures]
    if res.get("compile_errors"):
        lines += ["compile errors:", *res["compile_errors"]]
    lines += lint_lines(res)
    lines += deprecated_lines(res)
    if res.get("tree_changed"):
        lines.append("WARNING: the working tree changed during the run; this result describes neither tree exactly: run "
                     "the check again (only what the change reaches runs)")
    if res.get("jolt_blocked"):
        lines += jolt_lines(res)
    elif res["status"] == "infra_failed":
        lines.append("This is the build host, not your code: report BLOCKED <task>: build host failure (job id above).")
    elif res["status"] == "failed" and check["parts"]:
        lines.append("Fix them all, then run the same check again: it runs the parts that failed, and those that passed "
                     "only if the fix changed a file they read.")
    elif res["status"] == "passed" and not res.get("tree_changed"):
        lines.append(check_done_line(check, res["tests"], res["id"]))
    lines.append(f"log: {res['log']}")
    return "\n".join(lines)


def run_check(root: Path, req: dict, wait_max: float, out=print) -> int:
    """`build.sh check`: returns at once when every part passed on this tree, else lint --fix here, then the job,
    which is not queued while that lint has findings left (TLG-172)."""
    worktree = Path(req["worktree"])
    try:
        snap = check_snapshot(worktree)
        parts, why = check_parts(root, worktree, snap, req["tests"], req["rerun"])
    except ValueError as e:
        out(f"refused: {e}")
        return EXIT_USAGE
    out(f"check since {snap['base']} ({snap['mb'][:9]}), {len(snap['changed'])} path(s) changed:")
    for p in parts:
        out(check_part_line({**p, **p["reused"], "status": "reused"}) if p.get("reused") else f"  {p['name']}: to run")
    if not any(p["name"] == "guards" for p in parts):
        out(f"  {why}")
    todo = [p["name"] for p in parts if not p.get("reused")]
    if not todo:
        last = max((p["reused"] for p in parts), key=lambda r: r["at"], default={"job": "no job needed"})["job"]
        out("check passed: " + ("this tree has not changed since its last green check; no job queued" if parts else
                                "no test given, no module to lint and no guard to run"))
        out(check_done_line({"parts": parts}, req["tests"], last))
        return EXIT_OK

    def fix() -> int:
        if not any(name.startswith("lint ") for name in todo):
            return EXIT_OK
        left: list[str] = []
        code = local_lint("lint", "", [], True, False, snap["base"], False, root, out,
                          gate="the check's job lints the whole module(s)", left=left)
        if left:
            out(f"check failed: {len(left)} lint finding(s) left (above); no job queued. Fix them, then run the same "
                "check again")
            return EXIT_FAILED
        if code != EXIT_OK:
            out("check: lint --fix did not run; the job still lints")
        return EXIT_OK
    return queue_request(root, req, wait_max, out, before=fix)


# ------------------------------------------------------------------------- per-round GPU selection (TLG-128, TLG-175)
# `build.sh gpu --affected <base>` is the integrator's per-round GPU check: GPU_QUICK, the @GpuTest classes whose own
# file changed since the merge base with <base>, and GPU_PICTURES for the content they draw. A diff
# that touches only imports, comments or blank lines counts as no change. GPU_COMPARISONS (every showcase area on another
# backend, minutes each) are not part of it: `build.sh gpu --comparison` starts them, once a day at most (run_comparison).
GPU_QUICK = ("com.pafoid.skate.engine.assets.ShaderValidationTest",             # every shader compiles
             "com.pafoid.skate.engine.render.RuntimeMeshGpuTest",               # GL device, mesh draw
             "com.pafoid.skate.engine.render.capture.SceneCaptureGpuTest",      # MainScene
             "com.pafoid.skate.templates.showcase.FeatureShowcaseShelfGpuTest",  # the showcase island and its sea
             "com.pafoid.skate.editor.capture.CaptureThenHeadlessGpuTest")      # showcase shots against their baselines
GPU_COMPARISONS = ("com.pafoid.skate.engine.render.rhi.gles.GlesShowcaseParityGpuTest",
                   "com.pafoid.skate.engine.render.rhi.vulkan.FeatureShowcaseVulkanParityGpuTest")
ENGINE_SRC = "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/"
# Path patterns, where * also matches /
GPU_PICTURES = {
    "com.pafoid.skate.engine.render.renderer.SkinnedClothesGpuTest": (
        ENGINE_SRC + "render/renderer/Skin*.kt", ENGINE_SRC + "assets/data/models/MeshPart.kt", "assets/Models/james.glb",
        "assets/Models/jimbo.glb"),
}
# A test class that skips tests unless SKATE_RHI=vulkan
NEEDS_VULKAN = re.compile(r"\bassumeVulkan\b|\bRhiBackend\.VULKAN\b")
CODE_EXTS = (".kt", ".java")
TRIVIAL_LINE = re.compile(r"\s*(?:import\s|package\s|//|/\*|\*|$)")


def git_out(worktree: Path, *args: str) -> str:
    r = subprocess.run([GIT, "-C", str(worktree), *args], capture_output=True, text=True, encoding="utf-8",
                       errors="replace")
    if r.returncode != 0:
        raise ValueError(f"git {' '.join(args)}: {r.stderr.strip() or r.returncode}")
    return r.stdout


def gpu_classes(worktree: Path) -> dict[str, str]:
    """The test classes testGpu can run, {fully qualified name: repo-relative path}, in every TEST_PROJECTS source,
    untracked files included (git grep: reading 1,400 test files one by one takes half a minute on /mnt/c)."""
    srcs = [src for _, src in TEST_PROJECTS]
    r = subprocess.run([GIT, "-C", str(worktree), "grep", "--untracked", "-l", "-E", r'@(GpuTest|Tag\("gpu"\))', "--",
                        *srcs], capture_output=True, text=True, encoding="utf-8", errors="replace")
    found: dict[str, str] = {}
    for path in r.stdout.splitlines():
        m = re.fullmatch(r"(?:" + "|".join(map(re.escape, srcs)) + r")/(?:kotlin|java)/(.+)\.(?:kt|java)", path)
        if not m:
            continue
        try:
            text = (Path(worktree) / path).read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        if GPU_ANY_RE.search(text) and not re.search(r"\bannotation\s+class\b", text):
            found[m.group(1).replace("/", ".")] = path
    return dict(sorted(found.items()))


def changed_since(worktree: Path, base: str) -> tuple[str, list[str], set[str]]:
    """(merge base, changed files, the changed code files whose diff touches only imports, comments or blank lines) between the merge base of [base] and HEAD and the working tree, untracked files included. One diff: each git diff
    of the working tree stats every file, seconds on /mnt/c."""
    try:
        mb = git_out(worktree, "merge-base", base, "HEAD").strip()
    except ValueError:
        raise ValueError(f"--affected: no merge base between '{base}' and HEAD (is '{base}' a branch or commit?)")
    files: list[str] = []
    added_or_gone: set[str] = set()
    semantic: set[str] = set()
    cur, header = "", False
    for line in git_out(worktree, "diff", "--no-renames", "-U0", "--no-color", "--no-ext-diff", mb).splitlines():
        if line.startswith("diff --git "):
            cur, header = line.split(" b/", 1)[-1].strip('"'), True
            files.append(cur)
        elif header and line.startswith(("new file mode", "deleted file mode")):
            added_or_gone.add(cur)
        elif line.startswith("@@"):
            header = False
        elif not header and line[:1] in "+-" and not TRIVIAL_LINE.match(line[1:]):
            semantic.add(cur)
    # Only a modified file can be trivial: an added, deleted or untracked one is a real change
    trivial = {f for f in files if f.endswith(CODE_EXTS)} - added_or_gone - semantic
    untracked = [f for f in git_out(worktree, "ls-files", "--others", "--exclude-standard", "-z").split("\0") if f]
    return mb, list(dict.fromkeys(files + untracked)), trivial


def vulkan_classes(worktree: Path, gpu: dict[str, str]) -> set[str]:
    """The classes of [gpu] (gpu_classes) with tests that need SKATE_RHI=vulkan."""
    return {name for name, path in gpu.items()
            if NEEDS_VULKAN.search((Path(worktree) / path).read_text(encoding="utf-8", errors="replace"))}


def affected_gpu(worktree: Path, base: str) -> dict:
    """The GPU classes for a round's changes since [base] (see GPU_QUICK's comment): {"classes": {name: [reasons]}, ...}."""
    mb, files, trivial = changed_since(worktree, base)
    gpu = gpu_classes(worktree)
    changed = [f for f in files if f not in trivial]

    def touched(patterns) -> list[str]:
        return [f for f in changed if any(fnmatch.fnmatchcase(f, p) for p in patterns)]

    def named(paths: list[str]) -> str:
        return ", ".join(f.rsplit("/", 1)[-1] for f in paths)
    classes: dict[str, list[str]] = {}
    for name, path in gpu.items():
        drawn = touched(GPU_PICTURES.get(name, ()))
        why = [*(["quick set"] if name in GPU_QUICK else []), *(["changed"] if path in changed else []),
               *([f"draws {named(drawn)}"] if drawn else [])]
        if why:
            classes[name] = why
    return {"base": base, "merge_base": mb, "changed": len(changed), "trivial": len(trivial), "total": len(gpu),
            "classes": classes, "vulkan": vulkan_classes(worktree, gpu)}


def format_affected(sel: dict) -> list[str]:
    lines = [f"affected: {len(sel['classes'])} of {sel['total']} GPU classes for {sel['changed']} changed files since "
             f"{sel['base']} (merge base {sel['merge_base'][:9]}; {sel['trivial']} more changed only imports or comments)"]
    for name, why in sel["classes"].items():
        reason = "; ".join([*(["on Vulkan"] if name in sel["vulkan"] else []), *why])
        lines.append(f"  {name}: {reason if len(reason) <= 160 else reason[:157] + '...'}")
    return lines


def run_comparison(root: Path, worktree: Path, out=print) -> int:
    """`build.sh gpu --comparison`: starts GPU_COMPARISONS and returns without waiting. The day counts as used once they
    are queued, whatever they find; jobs that the build host failed, that were cancelled or that nothing is known of
    do not count."""
    if requester_for(worktree) != WIDE_GPU_OK:
        out(f"refused: the full comparison is {WIDE_GPU_OK}'s, once a day on landing. Run the GPU class that covers your change")
        return EXIT_USAGE
    record, today = root / "comparison.json", time.strftime("%Y-%m-%d")
    last = read_json(record) or {}
    if last.get("day") == today:
        states = {}
        for job_id in last["jobs"]:
            phase = job_phase(root, job_id)
            states[job_id] = (read_json(root / "jobs" / job_id / "result.json") or {}).get("status", "unknown") if phase == "done" else phase
        if not any(s in ("infra_failed", "cancelled", "refused", "unknown") for s in states.values()):
            out("the full comparison was started today already, and runs once a day at most:")
            for job_id, state in states.items():
                out(f"  {job_id}: {state}")
            return EXIT_OK
    try:
        same = git_out(worktree, "rev-parse", "HEAD^{tree}") == git_out(worktree, "rev-parse", "landing^{tree}")
    except ValueError:
        same = False
    if not same or git_out(worktree, "status", "--porcelain", "--untracked-files=no").strip():
        out("refused: the full comparison runs on landing: git merge landing in your own worktree (not the landing or the "
            "integration one), with nothing uncommitted, then run it again")
        return EXIT_USAGE
    vulkan = vulkan_classes(worktree, {c: p for c, p in gpu_classes(worktree).items() if c in GPU_COMPARISONS})
    # rerun: on an unchanged tree Gradle would skip them as up to date
    reqs = [{**build_request("gpu", worktree, tests=[c], rerun=True, rhi="vulkan" if c in vulkan else ""), "priority": "low"}
            for c in GPU_COMPARISONS]

    def started(ids: list[str]) -> None:
        write_json(record, {"day": today, "jobs": ids})
        out("started in the background, behind the other jobs. Nothing waits for it; do not change this worktree until it "
            "ends. Read each result later: " + "; ".join(f"build.sh wait {i}" for i in ids))
        out("A failure is a task for the owner of what it shows (NEEDS <PREFIX>). It stops no landing and no batch")
    return queue_request(root, reqs[0], 0, out, more=reqs[1:], started=started)


def android_request(worktree: Path, sub: str, module: str, tests: list[str], rerun: bool, test_env: bool,
                    serial: str = "", scenario: str = "") -> dict:
    """`build.sh android <sub>` (AND-1): the :android module's tasks on the android, apk or device lane."""
    if sub not in ANDROID_VERBS:
        raise ValueError(f"unknown android command '{sub}' (allowed: {', '.join(ANDROID_VERBS)})")
    if module:
        raise ValueError("android runs the :android module; it takes no --module")
    if test_env:
        raise ValueError("--rhi, --ci and --profile do not apply to android")
    if tests and sub not in ("test", "device"):
        raise ValueError("--tests only applies to android test and android device")
    for t in tests:
        # Instrumented tests filter by class or class#method (the runner has no wildcards); JVM tests take Gradle's.
        pattern = r"[A-Za-z0-9_.$#]+" if sub == "device" else r"[A-Za-z0-9_.*$ -]+"
        if not re.fullmatch(pattern, t):
            raise ValueError(f"bad --tests pattern '{t}'" + (" (device: a class or class#method)" if sub == "device" else ""))
    if serial and (sub != "device" or not re.fullmatch(r"[A-Za-z0-9._:-]+", serial)):
        raise ValueError("--serial takes one adb serial and applies to android device only")
    spec = {}
    if scenario:
        # TLG-144 (AND-30): the file goes to the device and DeviceScenarioTest plays it
        if tests:
            raise ValueError(f"--scenario runs {DEVICE_SCENARIO_TEST} alone; it takes no --tests")
        path = Path(scenario)
        if not path.is_absolute():
            path = Path.cwd() / scenario if (Path.cwd() / scenario).is_file() else worktree / scenario
        spec = device_scenario_spec(path.resolve())
        tests = [DEVICE_SCENARIO_TEST]
    lane, tasks = ANDROID_VERBS[sub]
    who = requester_for(worktree)
    req = {"v": PROTOCOL, "requester": who, "worktree": str(worktree), "lane": lane, "tasks": list(tasks),
           "tests": tests, "rerun": rerun and sub == "test", "env": {"ANDROID_SERIAL": serial} if serial else {},
           "profile": False,
           "priority": priority_of(who)}
    if spec:
        req["device_scenario"] = spec
    return req


def create_spec(worktree: Path, spec: dict) -> dict:
    """`build.sh project <template> [<folder>]` (TLG-193): what skate create gets. The folder is the project's own, by
    default build/projects/<template> of the worktree; it must not hold anything yet."""
    template = spec.get("template", "")
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]*", template):
        raise ValueError(f"bad template '{template}' (an id such as skate-game; skate help lists them)")
    folder = worktree / (spec.get("dir") or f"build/projects/{template}")  # an absolute one stays as it is
    if WINDOWS_PATH.match(spec.get("dir") or ""):
        raise ValueError(f"{spec['dir']} is a Windows path: give the WSL path, or one relative to the worktree")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]*", folder.name):
        raise ValueError(f"bad project folder '{folder.name}': its name is the project's (letters, digits, '_', '.', '-')")
    if folder.exists() and (not folder.is_dir() or any(folder.iterdir())):
        raise ValueError(f"{folder} exists already: remove it, or name another folder")
    return {"template": template, "name": folder.name, "parent": str(folder.parent.resolve())}


def run_request(worktree: Path, spec: dict) -> dict:
    """`build.sh run editor|game` (TLG-89): one window session of the editor or an exported game on the run lane."""
    target = spec.get("target", "")
    if target not in RUN_TARGETS:
        raise ValueError(f"run takes a target: {' or '.join(RUN_TARGETS)}")
    seconds = spec.get("seconds", RUN_SECONDS)
    if not isinstance(seconds, (int, float)) or not 1 <= seconds <= RUN_MAX_SECONDS:
        raise ValueError(f"--seconds must be between 1 and {RUN_MAX_SECONDS}")
    shots = spec.get("shots") or [seconds]  # default: one screenshot at the end of the session
    if len(shots) > RUN_MAX_SHOTS or any(not isinstance(t, (int, float)) or not 0 <= t <= seconds for t in shots):
        raise ValueError(f"--shot takes up to {RUN_MAX_SHOTS} times between 0 and --seconds ({seconds:g})")
    bin_path = spec.get("bin", "")
    if target == "game":
        if not bin_path:
            raise ValueError("run game needs --bin <game.bin> (File > Export Project writes <project>/builds/game.bin)")
        pack = Path(bin_path) if Path(bin_path).is_absolute() else worktree / bin_path
        if not pack.is_file():
            raise ValueError(f"no game.bin at {pack}")
        bin_path = str(pack.resolve())
    elif bin_path:
        raise ValueError("--bin applies to run game only")
    run = {"target": target, "bin": bin_path, "seconds": seconds, "shots": sorted(set(shots)),
           "video": bool(spec.get("video"))}
    run.update(editor_launch(worktree, target, spec))
    run.update(run_automation(worktree, target, spec))
    who = requester_for(worktree)
    return {"v": PROTOCOL, "requester": who, "worktree": str(worktree), "lane": "run", "tasks": [RUN_TARGETS[target]],
            "tests": [], "rerun": False, "env": {}, "profile": False, "run": run,
            "priority": priority_of(who)}


def editor_launch(worktree: Path, target: str, spec: dict) -> dict:
    """TLG-100: the project the editor opens (--project: a .skateproject file, or a folder holding exactly one), the
    scene it makes active (--scene) and whether it enters Play (--play). Only the keys that are set: a plain
    `run editor` request stays what every run-lane builder reads."""
    project, scene, play = spec.get("project", ""), spec.get("scene", ""), bool(spec.get("play"))
    if not (project or scene or play):
        return {}
    if target != "editor":
        raise ValueError("--project, --scene and --play apply to run editor only (a game.bin opens its own scenes)")
    if not project:
        raise ValueError("--scene and --play need --project <dir> (without it the editor reopens its last project)")
    if scene and not re.fullmatch(r"[A-Za-z0-9_. -]+", scene):
        raise ValueError(f"bad --scene '{scene}' (a scene name, as the Hierarchy shows it)")
    out: dict = {"project": str(project_file(worktree, project))}
    if scene:
        out["scene"] = scene
    if play:
        out["play"] = True
    return out


def project_file(worktree: Path, project: str) -> Path:
    """The .skateproject file [project] names: the file itself, or a folder holding exactly one; relative to the
    worktree. Raises ValueError otherwise."""
    if WINDOWS_PATH.match(project):
        raise ValueError(f"{project} is a Windows path: give the WSL path (/mnt/c/...), or one relative to the worktree")
    path = Path(project) if Path(project).is_absolute() else worktree / project
    if path.is_dir():
        found = sorted(path.glob("*.skateproject"))
        if len(found) != 1:
            raise ValueError(f"{path} holds {len(found)} .skateproject files: give the folder of one project or its "
                             ".skateproject file (build.sh project <template> creates one)")
        path = found[0]
    elif not (path.is_file() and path.suffix == ".skateproject"):
        raise ValueError(f"no project at {path}: give a project folder or its .skateproject file, as a WSL path or "
                         "relative to the worktree (build.sh project <template> creates one)")
    return path.resolve()


def scenario_request(worktree: Path, spec: dict) -> dict:
    """`build.sh scenario <project> [<scenario>...]` (TLG-131): `skate test` from the worktree's dist install (build.sh
    dist), no Gradle, on the scenario lane. GPU-serial ("gpu") only when a scenario renders: an `expect.images`
    capture, or a windowed (`seconds`) scenario with --windowed; the others run beside anything."""
    project = project_file(worktree, spec.get("project", "")).parent
    files = []
    for name in spec.get("files") or []:
        path = Path(name)
        if not path.is_absolute():
            path = worktree / name if (worktree / name).is_file() else project / name
        if not path.is_file():
            raise ValueError(f"no scenario file {name} (relative to the worktree or the project {project})")
        files.append(path.resolve())
    windowed = bool(spec.get("windowed"))
    chosen = files or sorted((project / SCENARIO_DIR).rglob("*" + SCENARIO_EXT))
    if not chosen:
        raise ValueError(f"{project} has no {SCENARIO_DIR}/**/*{SCENARIO_EXT} (docs/scenarios.md)")
    dest = dist_dir(worktree)
    try:
        is_cli = DIST_CLI_MAIN in dist_launcher_file(dest, "skate").read_text(errors="replace")
    except OSError:
        is_cli = False
    if not is_cli:
        raise ValueError(f"no skate CLI installed for this worktree at {dest}: run build.sh dist first (scenarios run "
                         "on the dist install, without Gradle)")
    rendering = [f for f in chosen if scenario_renders(f, windowed)]
    who = requester_for(worktree)
    return {"v": PROTOCOL, "requester": who, "worktree": str(worktree), "lane": "scenario", "tasks": [], "tests": [],
            "rerun": False, "env": {}, "profile": False,
            "scenario": {"project": str(project), "files": [str(f) for f in files], "count": len(chosen),
                         "windowed": windowed, "update_baselines": bool(spec.get("update_baselines")),
                         "gpu": bool(rendering), "rendering": [f.name for f in rendering], "dist": str(dest)},
            "priority": priority_of(who)}


def scenario_renders(path: Path, windowed: bool) -> bool:
    """Whether the scenario draws on the GPU: `expect.images` (scene.capture), or `seconds` (the real game in a window)
    when windowed ones run. A file that is not a JSON object renders nothing (skate test reports it invalid)."""
    try:
        data = json.loads(path.read_text(encoding="utf-8-sig"))
    except (OSError, ValueError):
        return False
    if not isinstance(data, dict):
        return False
    expect = data.get("expect")
    return (isinstance(expect, dict) and expect.get("images") is not None) or (windowed and "seconds" in data)


def run_automation(worktree: Path, target: str, spec: dict) -> dict:
    """TLG-132: the editor's UI script (--script, EDT-205's JSONL) and TLG-130 / TLG-135: the input timeline (--input,
    the InputTimeline format) the game, or the editor's first Play, plays. Each a file, relative to the worktree; only
    the keys that are set. The editor's timeline is its own key, editor_input, so a builder from before TLG-135 refuses
    it instead of writing a game automation file the editor never reads."""
    out: dict = {}
    for key, flag, wants in (("script", "--script", ("editor",)), ("input", "--input", ("game", "editor"))):
        value = spec.get(key, "")
        if not value:
            continue
        if target not in wants:
            raise ValueError(f"{flag} applies to run {wants[0]} only")
        if key == "input" and target == "editor" and not spec.get("project"):
            raise ValueError("run editor --input needs --project: the editor plays the timeline in the launch "
                             "project's first Play (EDT-206)")
        path = Path(value) if Path(value).is_absolute() else worktree / value
        if not path.is_file():
            raise ValueError(f"no {key} file at {path}")
        if key == "input":
            read_timeline(path)  # refuse a timeline that cannot be read now, not after the build
        else:
            check_ui_script(worktree, path)
        out["editor_input" if key == "input" and target == "editor" else key] = str(path.resolve())
    return out


def check_ui_script(worktree: Path, path: Path) -> None:
    """TLG-193: refuses a UI script the editor would not play, by the worktree's own UiScript.kt (ui_script.py). When
    that cannot be read, the script goes on unchecked, with a note (policy_notes)."""
    import ui_script
    try:
        found = ui_script.problems(ui_script.Rules(worktree), path.read_text(encoding="utf-8", errors="replace"))
    except LookupError:
        return
    if found:
        raise ValueError(f"the editor cannot play {path}:\n  " + "\n  ".join(found))


def read_timeline(path: Path) -> list:
    """An input timeline file (one JSON array of events, or one JSON object per line) as a list of events. The game
    checks the events themselves; this only refuses text that is not one of the two forms."""
    text = path.read_text(encoding="utf-8-sig")
    if text.lstrip().startswith("["):
        try:
            events = json.loads(text)
        except ValueError as e:
            raise ValueError(f"{path}: not a JSON array of input events ({e})") from None
    else:
        events = []
        for n, line in enumerate(text.splitlines(), 1):
            if not line.strip():
                continue
            try:
                events.append(json.loads(line))
            except ValueError as e:
                raise ValueError(f"{path}: line {n} is not a JSON object ({e})") from None
    if not events or not all(isinstance(e, dict) for e in events):
        raise ValueError(f"{path}: an input timeline is one or more JSON objects (one per line, or a JSON array)")
    return events


def request_key(req: dict) -> tuple:
    # A check's tasks are its server's plan, not part of what was asked (TLG-164)
    return (req["worktree"], () if req.get("check") else tuple(req["tasks"]), tuple(req["tests"]), req["rerun"],
            json.dumps(req.get("task_tests") or {}, sort_keys=True),
            tuple(sorted(req.get("env", {}).items())), bool(req.get("profile")),
            json.dumps(req.get("run") or {}, sort_keys=True), bool(req.get("dist")),
            json.dumps(req.get("create") or {}, sort_keys=True),
            json.dumps(req.get("scenario") or {}, sort_keys=True), bool(req.get("check")))


def new_id(req: dict) -> str:
    who = req["requester"].removeprefix("skate-")
    return f"{time.strftime('%Y%m%d-%H%M%S')}-{who}-{secrets.token_hex(2)}"


def gradle_args(req: dict, attempt_flags: dict) -> list[str]:
    heap = attempt_flags.get("heap", "4g")
    args = [f"-Dorg.gradle.jvmargs=-Xmx{heap} -Dfile.encoding=UTF-8"]
    if attempt_flags.get("in_process"):
        # TLG-105: Kotlin compiles in the shared Kotlin daemon (gradle.properties), which is incremental; in-process
        # Kotlin recompiles whole modules. A compile OOM or a broken compiler is retried in-process, away from it.
        args.append("-Pkotlin.compiler.execution.strategy=in-process")
    if req["lane"] != "full":
        args.append("-Pskate.testForks=2")
    else:
        args.append("--continue")  # testGpu runs (and reports) even when :test fails (TLG-76)
    if is_lint(req):
        args.append("--continue")  # every project's findings, not only the first failing project's
    elif req["lane"] != "full" and len([t for t in req["tasks"] if t.rsplit(":", 1)[-1] in TEST_TASKS]) > 1:
        # TLG-137: a job routed to several projects runs each one's tests even when an earlier project's fail, so a
        # failing root :test does not hide :engine-runtime:test (and short-count a test move's before-count)
        args.append("--continue")
    if needs_android(req):
        args.append("-Pskate.android=true")  # settings.gradle includes :android only then (AND-1)
    if attempt_flags.get("no_daemon") or req.get("profile"):
        args.append("--no-daemon")  # a profiled daemon would keep recording for every later build that reuses it
    tasks = list(req["tasks"])
    tasks = attempt_flags.get("clean_tasks", []) + tasks
    if attempt_flags.get("clean_first"):
        # An unqualified task (lint's detekt, full's test) runs in every project, so its clean does too.
        prefixes = sorted({t.rsplit(":", 1)[0] + ":" if ":" in t else "" for t in tasks})
        tasks = [f"{p}clean" for p in prefixes] + tasks
    if attempt_flags.get("rerun_tasks"):
        # TLG-143: clean alone restores stale classes that came from the build cache; --rerun-tasks loads nothing from
        # it and stores the fresh outputs over the stale entry (QA-72 'Recovery')
        args.append("--rerun-tasks")
    if req.get("check"):
        return check_args(req, args, tasks)
    args += tasks
    if req["lane"] == "run":
        pack = (req.get("run") or {}).get("bin")
        return args + ([f"-PskateBin={windows_path(pack)}"] if pack else [])
    if req["lane"] == "device":
        if req["tests"]:
            args.append("-Pandroid.testInstrumentationRunnerArguments.class=" + ",".join(req["tests"]))
        spec = req.get("device_scenario")
        if spec:
            args.append("-Pandroid.testInstrumentationRunnerArguments.scenario="
                        f"{DEVICE_SCENARIO_DIR}/{Path(spec['file']).name}")
        return args  # connected tests never count as up to date: no --rerun
    if req.get("task_tests"):
        # TLG-112: Gradle applies --tests and --rerun to the task right before them, so each test task gets its own
        routed = req["task_tests"]
        args = args[:len(args) - len(tasks)]
        for task in tasks:
            args.append(task)
            if task in routed:
                for t in routed[task]:
                    args += ["--tests", t]
                if req["rerun"]:
                    args.append("--rerun")
        return args
    for t in req["tests"]:
        args += ["--tests", t]
    if req["rerun"]:
        args.append("--rerun")
    return args


def profile_dir(req: dict) -> str:
    """Where a --profile run's JFR files go: the worktree's build/jfr/<job id>/ (Windows writes there directly)."""
    return str(Path(req["worktree"]) / PROFILE_DIR / req["id"])


def registry_query(key: str) -> str:
    """`reg.exe query` output for [key] on the Windows host; empty when the key or reg.exe is missing."""
    try:
        return subprocess.run(["reg.exe", "query", key], capture_output=True, text=True, timeout=20).stdout
    except (OSError, subprocess.SubprocessError):
        return ""


def vk_validation_layer_installed(env: dict | None = None, query=registry_query) -> bool:
    """Whether the Vulkan loader on the build host can find VK_LAYER_KHRONOS_validation (TLG-49).

    SKATE_BUILDER_VK_LAYER=1/0 decides; else a layer path variable (VK_ADD_LAYER_PATH, VK_LAYER_PATH) counts as
    installed; else the layer's manifest must be registered under one of [VK_LAYER_KEYS]."""
    env = os.environ if env is None else env
    forced = env.get("SKATE_BUILDER_VK_LAYER", "").strip()
    if forced in ("0", "1"):
        return forced == "1"
    if env.get("VK_ADD_LAYER_PATH") or env.get("VK_LAYER_PATH"):
        return True
    return any(VK_VALIDATION_MANIFEST in query(key).lower() for key in VK_LAYER_KEYS)


def vk_validation_env(req: dict, installed=vk_validation_layer_installed) -> dict:
    """SKATE_VK_VALIDATION=0 for a Vulkan job when the validation layer is missing (else nothing): the Vulkan GPU
    tests then run without validation instead of failing. A job that already sets the variable keeps its value."""
    env = req.get("env", {})
    if env.get("SKATE_RHI") != "vulkan" or "SKATE_VK_VALIDATION" in env or installed():
        return {}
    return {"SKATE_VK_VALIDATION": "0"}


def job_env(req: dict, base: dict | None = None) -> dict:
    """The Gradle process environment of one job: the request's variables, exported to Windows through WSLENV."""
    env = dict(os.environ if base is None else base)
    extra = dict(req.get("env", {}))
    if req.get("profile"):
        out = profile_dir(req)
        Path(out).mkdir(parents=True, exist_ok=True)
        # A directory target (trailing separator): every JVM (wrapper, single-use daemon, test executors) writes its own
        # file named after its pid.
        extra["JAVA_TOOL_OPTIONS"] = (f"-XX:StartFlightRecording=filename={windows_path(out).rstrip(chr(92))}{chr(92)},"
                                      "dumponexit=true,settings=profile")
    if not extra:
        return env
    env.update(extra)
    shared = [e for e in env.get("WSLENV", "").split(":") if e and e.split("/")[0] not in extra]
    # Bare names: on this host's WSL a '/u' flag drops the variable (checked with cmd.exe /c set, 2026-12-05).
    env["WSLENV"] = ":".join(shared + sorted(extra))
    return env


def android_sdk() -> str:
    """Windows path of the Android SDK: SKATE_BUILDER_ANDROID_SDK, else %LOCALAPPDATA%\\Android\\Sdk; empty if unknown."""
    forced = os.environ.get("SKATE_BUILDER_ANDROID_SDK", "").strip()
    if forced:
        return forced
    local = local_app_data()
    return local + "\\Android\\Sdk" if local else ""


def local_app_data() -> str:
    """The Windows user's %LOCALAPPDATA% (a Windows path); empty when cmd.exe cannot tell."""
    try:
        local = subprocess.run(["cmd.exe", "/c", "echo %LOCALAPPDATA%"], capture_output=True, text=True,
                               timeout=20).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return ""
    return local if local and "%" not in local else ""


def needs_android(req: dict) -> bool:
    """Whether the job runs :android's tasks: the android lanes, and a check that lints it."""
    return req.get("lane") in ANDROID_LANES or any(t.startswith(":android:") for t in req.get("tasks") or [])


def android_env(req: dict, sdk=android_sdk) -> dict:
    """ANDROID_HOME for an Android job (AGP finds the SDK through it); nothing for the others."""
    if not needs_android(req) or "ANDROID_HOME" in req.get("env", {}):
        return {}
    path = sdk()
    return {"ANDROID_HOME": path} if path else {}


def classify(log: str) -> str | None:
    for name, pattern in INFRA_SIGNATURES:
        if pattern.search(log) and (name != COMPILER_CRASH or crashed_modules(log)):
            return name
    return None


def jolt_blocked(res: dict, log: str) -> list[str]:
    """TLG-205: the test classes that failed only because Windows blocked joltjni.dll, when nothing else went wrong in a
    check or a landing's job; else empty. Every failed test of every attempt must carry the block as its own message, and
    the log must account for them all: a task that did not run or failed in another way, or a count that differs, is no
    block. It runs in the client, so it needs no new builder."""
    if res["status"] != "infra_failed" or set(res["infra"]) != {"smart_app_control"} or res["lane"] != "unit" or \
            not (res.get("check") or res["requester"] == "skate-landing") or res["tree_changed"] or res["compile_errors"]:
        return []
    listed = res["failed"] + (res.get("guard_failures") or [])
    if not listed or not all(JOLT_BLOCK.search(f["message"]) for f in listed):
        return []
    attempts = re.split(r"^=== attempt ", log.replace("\r", ""), flags=re.M)[1:]
    if len(attempts) != res["attempts"]:
        return []
    names: set[str] = set()
    for text in attempts:
        ended = check_task_failures(text)
        if ended is None or not ended[1] or not set(res["tasks"]) <= ended[0]:
            return []
        if not all(task.rsplit(":", 1)[-1] == "test" and why.startswith("There were failing tests")
                   for task, why in ended[1].items()):
            return []
        cases = re.findall(r"^(?!> Task )(\S.*?) > .* FAILED\n(.*)", text, re.M)
        counted = sum(map(int, re.findall(r"^\d+ tests? completed, (\d+) failed", text, re.M)))
        if len(cases) != counted or not all(JOLT_BLOCK.search(message) for _, message in cases):
            return []
        names |= {cls for cls, _ in cases}
    if counted != res["totals"]["failures"] + res["totals"]["errors"]:
        return []
    full = {f["test"].split(" > ")[0] for f in listed}
    return sorted(full | (names - {c.rsplit(".", 1)[-1] for c in full}))


def crashed_modules(log: str) -> list[str]:
    """The Gradle projects ("" is the root) with a task that failed on an internal compiler error."""
    return sorted({task.rsplit(":", 1)[0] for task in INTERNAL_COMPILER_ERROR.findall(log)})


def crash_note(flags: dict) -> str:
    """What the result says about a clean after a compiler crash (TLG-171); empty without one."""
    cleaned = flags.get("clean_tasks")
    return (f"the incremental Kotlin compiler crashed (Exception during IR lowering): the builder ran "
            f"{' '.join(cleaned)} and retried once") if cleaned else ""


# Paths that cannot change a build: editing them during a run does not make the result stale.
def gpu_bound(job: dict) -> bool:
    """Whether the job uses the host GPU or screen: the GPU-serial lanes, and a scenario job that renders (TLG-131)."""
    if job.get("lane") == "scenario":
        return bool((job.get("scenario") or {}).get("gpu"))
    return job.get("lane") in GPU_LANES


def full_device_run(job: dict) -> bool:
    """A device job that runs every connected test: no --tests and no --scenario (TLG-144)."""
    return job.get("lane") == "device" and not job.get("tests") and not job.get("device_scenario")


def runs_alone(job: dict) -> bool:
    """Jobs that run with nothing beside them, and that nothing overtakes in the queue: the full suite and a full device
    run (TLG-144: under host load a full device run outlived its limit and its frame-wait tests failed)."""
    return job.get("lane") == "full" or full_device_run(job)


# ------------------------------------------------------------------------------------------------- GPU gate (TLG-165)

def gated(job: dict) -> bool:
    """Whether the job compiles first and asks for the GPU slot afterwards. A full device run runs alone: no gate."""
    return job.get("lane") in GPU_LANES and not runs_alone(job) and os.environ.get("SKATE_BUILDER_GATE") != "0"


def gate_file(prefix: Path | str, what: str) -> Path:
    return Path(f"{prefix}.{what}")


def gate_args(prefix: Path) -> list[str]:
    """Gradle arguments that stop the task using the GPU at the gate; a fake Gradle (tests) gets WSL paths."""
    win = str if os.environ.get("SKATE_BUILDER_GRADLE") else windows_path
    return ["-I", win(str(Path(__file__).resolve().with_name(GATE_SCRIPT))), f"-Pskate.gate={win(str(prefix))}"]


def device_prepare_args(job: dict, flags: dict) -> list[str]:
    """What a gated device job builds before it takes the device: both APKs, with the attempt's clean or rebuild."""
    return gradle_args({**job, "tasks": list(DEVICE_PREPARE_TASKS), "tests": [], "device_scenario": None}, flags)


def await_grant(prefix: str, proc: subprocess.Popen | None = None, ready_by: float = float("inf")) -> bool:
    """Waits until the builder grants this job the GPU. False when the job was stopped, its builder is gone, [proc]
    (its Gradle) ended first, or Gradle did not reach the gate by [ready_by]."""
    parent = os.getppid()
    while not gate_file(prefix, "grant").exists():
        if gate_file(prefix, "cancelled").exists() or os.getppid() != parent or (proc and proc.poll() is not None):
            return False
        if time.time() > ready_by and not gate_file(prefix, "ready").exists():
            return False
        time.sleep(env_float("SKATE_BUILDER_GATE_POLL", 0.25))
    return True


# ------------------------------------------------------------------------------------ GPU jobs run together (TLG-165)

def test_filters(req: dict) -> dict[str, list[str]]:
    """The --tests patterns of each of the request's tasks; [] runs the whole task."""
    routed = req.get("task_tests") or {}
    return {t: list(routed.get(t, []) if routed else req.get("tests") or []) for t in req["tasks"]}


def can_join(job: dict, other: dict) -> bool:
    """Whether [other] can run in [job]'s Gradle invocation: GPU tests of the same worktree in the same environment."""
    return (job["id"] != other["id"] and job.get("lane") == other.get("lane") == "gpu"
            and job["worktree"] == other["worktree"] and job.get("env", {}) == other.get("env", {})
            and not job.get("profile") and not other.get("profile")
            and other.get("v") == PROTOCOL and not unknown_fields(other, REQUEST_FIELDS))


def joined_request(reqs: list[dict]) -> dict:
    """One request running the tests of all [reqs]; a task any of them runs whole runs whole."""
    if len(reqs) == 1:
        return reqs[0]
    merged: dict[str, list[str]] = {}
    for req in reqs:
        for task, patterns in test_filters(req).items():
            both = patterns if task not in merged else merged[task] + patterns if merged[task] and patterns else []
            merged[task] = list(dict.fromkeys(both))
    return {**reqs[0], "tasks": list(merged), "task_tests": merged, "rerun": any(r["rerun"] for r in reqs),
            "tests": list(dict.fromkeys(p for patterns in merged.values() for p in patterns))}


def case_of(job: dict, fqcn: str) -> bool:
    """Whether the job's own --tests patterns match the test class [fqcn]."""
    return any(pattern_matches(p, fqcn.split("$")[0]) for ps in test_filters(job).values() for p in ps or ["*"])


def only_tests_failed(log_text: str) -> bool:
    """Whether every failed Gradle task failed because of failing tests (not a compile error or a dead test JVM)."""
    failed = re.findall(r"^Execution failed for task .*\n> (.*)", log_text.replace("\r", ""), re.M)
    return bool(failed) and all(why.startswith("There were failing tests") for why in failed)


def joined_verdict(job: dict, status: str, failed: list[dict], classes: set[str], log_text: str) \
        -> tuple[str, list[dict], str]:
    """(status, failures, note) of one job of a joined run: another job's failing tests do not fail it, and patterns
    that matched no test fail it, as they would have alone."""
    def mine(fqcn: str) -> bool:
        return case_of(job, fqcn)
    own = [f for f in failed if mine(f["test"].split(" > ")[0])]
    ran = any(mine(c) for c in classes)
    if classes and not ran and status in ("passed", "failed") and not set(reused_tasks(log_text)) & set(job["tasks"]):
        return "failed", own, f"no test matched {', '.join(job.get('tests') or [])}"
    if status == "failed" and failed and not own and ran and only_tests_failed(log_text):
        return "passed", [], "only the other jobs' tests failed"
    return status, own, ""


def queue_order(job: dict) -> tuple:
    return {"high": 0, "low": 2}.get(job.get("priority", ""), 1), job.get("submitted", 0), job["id"]


def job_limit(job: dict) -> float:
    """Wall-clock limit of a job: SKATE_BUILDER_TIMEOUT_<LANE>, or SKATE_BUILDER_TIMEOUT_DEVICE_FULL for a full device
    run (TLG-144)."""
    if full_device_run(job):
        return env_float("SKATE_BUILDER_TIMEOUT_DEVICE_FULL", DEVICE_FULL_TIMEOUT)
    return env_float(f"SKATE_BUILDER_TIMEOUT_{job['lane'].upper()}", LANE_TIMEOUTS[job["lane"]])


def gpu_tests_limit(job: dict) -> float:
    """How long the tests of a gpu job may hold the GPU; its compile and its wait in line do not count (TLG-175)."""
    if job["lane"] != "gpu" or job.get("requester") == WIDE_GPU_OK:
        return float("inf")
    return env_float("SKATE_BUILDER_TIMEOUT_GPU_TESTS", GPU_TESTS_TIMEOUT)


def build_relevant(path: str) -> bool:
    return not (path.startswith("docs/") or path.lower().endswith(".md"))


def changed_paths(status: bytes) -> list[str]:
    """The paths in `git status --porcelain -z`; a rename or copy entry is followed by its source path."""
    entries, paths, i = status.split(b"\0"), [], 0
    while i < len(entries):
        entry = entries[i]
        i += 1
        if len(entry) <= 3:
            continue
        paths.append(entry[3:].decode("utf-8", "replace"))
        if b"R" in entry[:2] or b"C" in entry[:2]:
            if i < len(entries) and entries[i]:
                paths.append(entries[i].decode("utf-8", "replace"))
            i += 1
    return paths


def tree_state(worktree: str, own_outputs: tuple[str, ...] = ()) -> str:
    def git(*a: str) -> bytes:
        done = subprocess.run([GIT, "--no-optional-locks", "-C", worktree, *a], capture_output=True)
        if done.returncode != 0:
            done = subprocess.run(["git", "--no-optional-locks", "-C", worktree, *a], capture_output=True)
        return done.stdout
    # HEAD, the changed paths, and each changed file's size and mtime: a full `git diff` stalls the loop on a big repo.
    # Docs and Markdown are left out (TLG-77): an agent writing its notes during a run does not invalidate the result.
    # Neither are the files the job itself writes ([own_outputs], path suffixes), such as detektBaseline's baselines.
    h = hashlib.sha1(git("rev-parse", "HEAD"))
    status = git("status", "--porcelain", "-z", "--untracked-files=all")
    for path in changed_paths(status):
        if not build_relevant(path) or path.endswith(own_outputs):
            continue
        try:
            st = os.stat(os.path.join(worktree, path))
            h.update(f"{path}:{st.st_size}:{st.st_mtime_ns}".encode())
        except OSError:
            h.update(f"{path}:gone".encode())
    return h.hexdigest()[:16]


def job_outputs(job: dict) -> tuple[str, ...]:
    """Tracked files the job's own tasks rewrite, which do not make its result stale."""
    return ("detekt-baseline.xml",) if any(t.endswith("detektBaseline") for t in job.get("tasks") or []) else ()


def head_of(worktree: str) -> str:
    return subprocess.run(["git", "-C", worktree, "rev-parse", "--short", "HEAD"], capture_output=True,
                          text=True).stdout.strip()


def junit_results(worktree: str, since: float) -> tuple[dict, list[dict]]:
    """Totals and failures from the JUnit XML written after [since]; older files belong to earlier runs."""
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    failed: list[dict] = []
    root = Path(worktree)
    # Every project's: root, the top-level modules (engine-runtime, engine-desktop, android, ...), tools/* and the
    # included builds under services/ (TLG-140)
    files = list(root.glob("build/test-results/*/*.xml")) + list(root.glob("*/build/test-results/*/*.xml"))
    files += list(root.glob("tools/*/build/test-results/*/*.xml"))
    files += list(root.glob("services/*/build/test-results/*/*.xml"))
    files += list(root.glob("android/build/outputs/androidTest-results/connected/**/*.xml"))
    for f in sorted(files):
        try:
            if f.stat().st_mtime < since:
                continue
            suite = ET.parse(f).getroot()
        except (OSError, ET.ParseError):
            continue
        for k in totals:
            try:
                totals[k] += int(suite.get(k, 0))
            except ValueError:
                pass
        for case in suite.iter("testcase"):
            for kind in ("failure", "error"):
                el = case.find(kind)
                if el is not None:
                    msg = (el.get("message") or el.text or "").strip().splitlines()
                    failed.append({"test": f"{case.get('classname', '')} > {case.get('name', '')}",
                                   "message": msg[0][:300] if msg else ""})
    return totals, failed


def history_entry(result: dict, job: dict, tree: str) -> dict:
    """A finished job's line in the history. A joined job (TLG-165) ran in another one's time: only its wait counts."""
    alone = not result.get("joined_to")
    key = hashlib.sha1(json.dumps(request_key(job), sort_keys=True).encode()).hexdigest()[:16]
    return {"id": result["id"], "requester": result["requester"], "lane": result["lane"], "status": result["status"],
            "queued_s": result["queued_s"], "gate_wait_s": result["gate_wait_s"] if alone else 0,
            "run_s": result["run_s"] if alone else 0, "gpu_s": result["gpu_s"] if alone else 0,
            "finished": round(time.time()), "request": key, "joined_to": result.get("joined_to", ""),
            "tree": "" if result["tree_changed"] else tree,
            **({"parts": check_statuses(result)} if result.get("check") else {})}


def junit_classes(worktree: str, since: float) -> set[str]:
    """The test classes that ran in testGpu after [since], from the same files as junit_results()."""
    names: set[str] = set()
    root = Path(worktree)
    for f in [*root.glob("build/test-results/testGpu/*.xml"), *root.glob("*/build/test-results/testGpu/*.xml")]:
        try:
            if f.stat().st_mtime >= since:
                names.update(c.get("classname", "") for c in ET.parse(f).getroot().iter("testcase"))
        except (OSError, ET.ParseError):
            continue
    return names


def gpu_progress(prefix: Path) -> tuple[list[dict], list[dict], str]:
    """(the test classes that finished, their failures, the class that was running) of a gpu job's attempt, from the file
    GATE_SCRIPT appends to while the tests run: Gradle writes its own result files only when the whole task ends."""
    done: list[dict] = []
    failed: list[dict] = []
    running = ""
    try:
        lines = gate_file(prefix, "classes").read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError:
        return done, failed, running
    for line in lines:
        kind, *rest = line.split("\t")
        if kind == "start" and rest:
            running = rest[0]
        elif kind == "failed" and len(rest) == 2:
            failed.append({"test": rest[0], "message": rest[1][:300]})
        elif kind == "class" and len(rest) == 5 and all(n.isdigit() for n in rest[1:]):
            tests, failures, skipped, ms = map(int, rest[1:])
            done.append({"class": rest[0], "tests": tests, "failures": failures, "skipped": skipped, "s": ms / 1000})
            running = ""
    return done, failed, running


def skipped_classes(job: dict, done: list[dict]) -> list[str]:
    """The classes the job's --tests name in which every test skipped itself: the run says nothing about them."""
    named = [t for t in job.get("tests") or [] if TEST_CLASS_NAMED.search(t)]
    return [c["class"] for c in done if c["tests"] and c["skipped"] == c["tests"]
            and any(pattern_matches(t, c["class"].split("$")[0]) for t in named)]


def fail_skipped(result: dict, job: dict) -> None:
    """Turns a passed gpu [result] into a failed one when skipped_classes() finds any."""
    skipped = skipped_classes(job, result.get("gpu_classes") or []) if result["status"] == "passed" else []
    if skipped:
        note = f"nothing ran in {', '.join(skipped)}: every test skipped itself (Vulkan tests need --rhi vulkan)"
        result.update(status="failed", exit=STATUS_EXIT["failed"], note="; ".join(n for n in (result["note"], note) if n))


def reused_tasks(log_text: str) -> list[str]:
    """The test tasks Gradle reported as done without running them in any attempt of the job (TLG-180)."""
    lines = [(task, state) for task, state in re.findall(r"^> Task (:\S+)[ \t]*(\S*)", log_text.replace("\r", ""), re.M)
             if task.rsplit(":", 1)[-1] in ALL_TEST_TASKS]
    kept = {task for task, state in lines if state in ("UP-TO-DATE", "FROM-CACHE")}
    return sorted(kept - {task for task, state in lines if not state or state.startswith("FAILED")})


def settle_unrun(result: dict, job: dict, reused: list[str], ran: int, skipped: int = 0) -> None:
    """A passed [result] of a test job says "passed" only when a test executed (TLG-180): [ran] is how many tests of
    the job have a result, [skipped] how many of those skipped themselves. Checks report their parts themselves."""
    if result["status"] != "passed" or job.get("check") or \
            not any(t.rsplit(":", 1)[-1] in ALL_TEST_TASKS for t in job["tasks"]):
        return
    status = "passed"
    if ran > skipped:
        note = f"not run now, Gradle reused their last result: {', '.join(reused)}" if reused else ""
    elif ran:
        status, note = "failed", "no test ran: every test skipped itself"
    elif reused:
        status, note = "reused", (
            f"NO TEST RAN: Gradle reused the last green result of {', '.join(reused)}, since the code and the test "
            "environment are the same. It does not compare files the tests read from disk (assets/, docs/): --rerun runs "
            "the tests")
    else:
        status, note = "failed", "no test ran: the job wrote no test result"
    result.update(status=status, exit=STATUS_EXIT[status], note="; ".join(n for n in (result["note"], note) if n))


def windows_path(p: str) -> str:
    try:
        out = subprocess.run(["wslpath", "-w", p], capture_output=True, text=True, timeout=10).stdout.strip()
        if out:
            return out
    except (OSError, subprocess.SubprocessError):
        pass
    m = re.match(r"/mnt/([a-z])/(.*)", p)
    return f"{m.group(1).upper()}:\\{m.group(2).replace('/', chr(92))}" if m else p


def kill_windows_gradle(worktree: str) -> None:
    """Stops the Gradle client and test executors of one worktree; killing the WSL side alone leaves them running."""
    custom = os.environ.get("SKATE_BUILDER_KILL")
    if custom:
        subprocess.run([*shlex.split(custom), worktree], capture_output=True)
        return
    if os.environ.get("SKATE_BUILDER_GRADLE"):
        return
    win = windows_path(worktree).rstrip("\\") + "\\"
    like = win.replace("'", "''")
    ps = ("Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | ? { ($_.CommandLine -like '*Gradle Test Executor*'"
          " -or $_.CommandLine -like '*GradleWrapperMain*') -and $_.CommandLine -like '*" + like + "*' } |"
          " % { Stop-Process -Id $_.ProcessId -Force }")
    subprocess.run(["powershell.exe", "-NoProfile", "-Command", ps], capture_output=True)


# -------------------------------------------------------------------------------------------------------------- server

@dataclass
class Running:
    job: dict
    proc: subprocess.Popen | None = None
    started: float = 0.0
    attempt_started: float = 0.0
    not_before: float = 0.0
    flags: dict = field(default_factory=dict)
    tree_start: str = ""
    tree_future: Future | None = None  # the start snapshot, taken off the scheduling loop (TLG-105)
    check: dict | None = None  # a check job's check_snapshot at its start; its plan is in job["check_plan"] (TLG-164)
    gate: str = ""  # a gated job's stage (TLG-165): "" (not launched), "prep", "ready", "hold", "released"
    gate_since: float = 0.0  # when it became ready, or took the GPU
    joined: list[dict] = field(default_factory=list)  # GPU jobs of the worktree that run in this one's Gradle

    @property
    def id(self) -> str:
        return self.job["id"]

    def holds_gpu(self) -> bool:
        return self.gate == "hold" if gated(self.job) else gpu_bound(self.job)

    def gate_wait(self, now: float) -> float:
        """Seconds spent compiled, waiting for the GPU: neither run time nor time against the lane's limit."""
        return self.job.get("gate_wait_s", 0) + (now - self.gate_since if self.gate == "ready" else 0)


class Server:
    def __init__(self, root: Path, log=None):
        self.root = root
        self.slots = max(1, int(env_float("SKATE_BUILDER_SLOTS", 4)))
        self.running: dict[str, Running] = {}
        self.log = log or (lambda msg: print(time.strftime("%H:%M:%S"), msg, flush=True))
        self.lock_fd = None
        self.last_gc = 0.0
        # TLG-38: tick() can block for many seconds (git status on /mnt/c, PowerShell kills), so the heartbeat in
        # state.json is refreshed by its own thread from the last snapshot tick() wrote.
        self.state_lock = threading.Lock()
        self.state: dict = {}
        # TLG-78: the code this server runs, read once at start; the client compares it with master's builder.py.
        self.code_sha = code_sha256()
        self.started = time.time()
        # TLG-105: tree_state() (git status on /mnt/c) takes 3-12 s. Run in the loop, each job's two snapshots stalled
        # every other job's start and result; workers take them, and [finishing] holds the results being written.
        self.workers = ThreadPoolExecutor(max_workers=4, thread_name_prefix="tree")
        self.finishing: dict[str, tuple[str, Future]] = {}
        # TLG-126: `builder.sh restart` drops a RESTART_MARKER; the server then admits nothing new, lets the running
        # jobs end and re-execs on the builder.py now on disk, keeping the queue.
        self.restart_due = False
        self.restarted = take_restart_record()
        self.emulator_used = time.time()
        self.emulator_checked = 0.0
        self.emulator_stop: Future | None = None
        ensure_dirs(root)

    # ---- lifecycle
    def acquire_lock(self) -> bool:
        self.lock_fd = open(self.root / "server.lock", "w")
        try:
            fcntl.flock(self.lock_fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            return False
        (self.root / "server.pid").write_text(str(os.getpid()))
        return True

    def recover(self) -> None:
        """Jobs left in running/ by a crashed builder: stop their processes, then retry once or give up."""
        for f in sorted((self.root / "running").glob("*.json")):
            job = read_json(f)
            if not job:
                f.unlink(missing_ok=True)
                continue
            if job.pop("joined_to", ""):  # it ran inside another job's Gradle: back in the queue, nothing to stop
                write_json(self.root / "queue" / f.name, job)
                f.unlink(missing_ok=True)
                continue
            for ready in self.job_dir(job["id"]).glob("gate-*.ready"):
                ready.with_suffix(".cancelled").touch()
            kill_windows_gradle(job["worktree"])
            if job.get("lane") == "run":
                stop_run_app(self.job_dir(job["id"]))
            if job.get("lane") == "scenario":
                kill_windows_java(job["scenario"]["dist"])
            # launch() already counted the interrupted run in attempts; restarts count on their own (TLG-98).
            job.setdefault("infra", []).append("builder_restarted")
            if job["infra"].count("builder_restarted") >= MAX_ATTEMPTS:
                self.finish_record(job, "infra_failed", started=time.time(), note="the builder restarted mid-run twice")
                f.unlink(missing_ok=True)
            else:
                write_json(self.root / "queue" / f.name, job)
                f.unlink(missing_ok=True)
                self.log(f"recovered {job['id']}: re-queued after a builder restart")

    def serve(self) -> int:
        if not self.acquire_lock():
            print("skate-builder: another builder is already running on this spool", file=sys.stderr)
            return 1
        stop = {"flag": False}
        for sig in (signal.SIGINT, signal.SIGTERM):
            signal.signal(sig, lambda *_: stop.update(flag=True))
        # A marker left from before this start is spent: this start is the restart it asked for.
        (self.root / RESTART_MARKER).unlink(missing_ok=True)
        self.start_heartbeat(stop)  # before recover(): its Windows kills can take a while
        self.recover()
        self.log(f"skate-builder serving {self.root} with {self.slots} slots")
        poll = env_float("SKATE_BUILDER_POLL", 1.0)
        while not stop["flag"]:
            self.tick()
            if self.restart_due:
                self.reexec()  # returns only when the exec failed: then it keeps serving on the old code
                continue
            time.sleep(poll)
        self.log("skate-builder stopping: running jobs are left for the next builder to recover")
        return 0

    def draining(self) -> bool:
        return (self.root / RESTART_MARKER).exists()

    def reexec(self) -> None:
        """Replaces this process with `builder.py serve` read from disk again (TLG-126). Same pid; the queue stays
        on disk; the lock is released by the exec (Python opens files non-inheritable) and taken by the new code."""
        path = Path(__file__).resolve()
        new_sha = code_sha256()
        self.log(f"skate-builder restarting on {path} (sha256 {new_sha[:12]}); queue kept")
        record = {"at": time.time(), "from": self.code_sha, "to": new_sha,
                  "count": int((self.restarted or {}).get("count", 0)) + 1}
        try:
            with open(self.root / RESTART_LOG, "a") as f:
                f.write(f"{time.strftime('%Y-%m-%d %H:%M:%S', time.localtime(record['at']))} pid {os.getpid()} "
                        f"re-exec #{record['count']} {self.code_sha[:12]} -> {new_sha[:12]}\n")
        except OSError:
            pass  # the history is a convenience; the restart itself must not fail on it
        os.environ[RESTART_ENV] = json.dumps(record)
        self.workers.shutdown(wait=True)
        if self.lock_fd:
            self.lock_fd.close()
            self.lock_fd = None
        try:
            os.execv(sys.executable, [sys.executable, str(path), "serve"])
        except OSError as e:
            self.log(f"ALERT  restart failed ({e!r}): still serving on the old code")
            os.environ.pop(RESTART_ENV, None)
            self.restart_due = False
            self.workers = ThreadPoolExecutor(max_workers=4, thread_name_prefix="tree")
            if not self.acquire_lock():
                raise SystemExit("skate-builder: lost the spool lock during a failed restart") from e

    # ---- one scheduling step
    def tick(self) -> None:
        now = time.time()
        self.reap_finished()
        self.handle_cancels()
        for r in list(self.running.values()):
            self.step_running(r, now)
        self.step_gates(now)
        self.step_emulator(now)
        if self.restart_due:
            pass  # drained, the exec is next: nothing new starts in between (TLG-134)
        elif not self.draining():
            self.admit(now)
        elif not self.running and not self.finishing:
            (self.root / RESTART_MARKER).unlink(missing_ok=True)
            self.restart_due = True
        self.write_state(now)
        if now - self.last_gc > 600:
            self.gc(now)
            self.last_gc = now

    def step_emulator(self, now: float) -> None:
        """Stops the builder's emulator once no device job has run or waited for a while. A worker does it; can_start()
        holds device jobs back until it is done."""
        if self.emulator_stop is not None:
            if not self.emulator_stop.done():
                return
            done, self.emulator_stop = self.emulator_stop, None
            message = f"ALERT  idle emulator: {done.exception()!r}" if done.exception() else done.result()
            if message:
                self.log(message)
        lanes = [r.job["lane"] for r in self.running.values()] + [j["lane"] for j in self.state.get("queue", [])]
        if "device" in lanes:
            self.emulator_used = now
            return
        idle = env_float("SKATE_BUILDER_EMULATOR_IDLE_S", EMULATOR_IDLE_S)
        if idle <= 0 or now - self.emulator_used < idle \
                or now - self.emulator_checked < env_float("SKATE_BUILDER_EMULATOR_CHECK_S", EMULATOR_CHECK_S):
            return
        self.emulator_checked = now
        self.emulator_stop = self.workers.submit(stop_idle_emulator, round(now - self.emulator_used))

    def queued(self) -> list[dict]:
        jobs = []
        for f in (self.root / "queue").glob("*.json"):
            job = read_json(f)
            if isinstance(job, dict):
                job["id"] = f.stem
                jobs.append(job)
        return sorted(jobs, key=queue_order)

    def can_start(self, job: dict) -> bool:
        running = list(self.running.values())
        if any(runs_alone(r.job) for r in running):
            return False
        if runs_alone(job):
            return not running
        # TLG-131: scenario jobs run no Gradle: they have their own slots and leave the Gradle slots alone
        scenario = job["lane"] == "scenario"
        cap = int(env_float("SKATE_BUILDER_SCENARIO_SLOTS", SCENARIO_SLOTS)) if scenario else self.slots
        # TLG-165: a gated job waiting compiled for the GPU runs nothing and takes no slot
        if sum((r.job["lane"] == "scenario") == scenario and r.gate != "ready" for r in running) >= max(1, cap):
            return False
        if any(r.job["requester"] == job["requester"] or r.job["worktree"] == job["worktree"] for r in running):
            return False
        if any(wt == job["worktree"] for wt, _ in self.finishing.values()):
            return False  # the last job's end snapshot of this worktree is still being taken
        if job["lane"] == "device" and self.emulator_stop is not None:
            return False
        lanes = {r.job["lane"] for r in running}
        # The GPU tests, the emulator, a window session and a rendering scenario job share the host GPU and screen:
        # one of them at a time (AND-1, TLG-89, TLG-131). A gated job only compiles until step_gates() grants it the GPU.
        if gated(job):
            ahead = sum(gated(r.job) and r.gate not in ("hold", "released") for r in running)
            if ahead >= max(1, int(env_float("SKATE_BUILDER_GPU_AHEAD", GPU_AHEAD))):
                return False
        elif gpu_bound(job) and any(r.holds_gpu() for r in running):
            return False
        if job["lane"] == "apk" and "apk" in lanes:
            return False
        return True

    # ---- GPU gate (TLG-165)
    def gate_prefix(self, r: Running) -> Path:
        """One set of files per attempt, so a process left from an earlier one never sees this attempt's grant."""
        return self.job_dir(r.id) / f"gate-{r.job['attempts']}"

    def step_gates(self, now: float) -> None:
        """Grants the free GPU slot to the first job, in queue order, that is compiled and waits for it."""
        for r in self.running.values():
            if r.gate == "prep" and gate_file(self.gate_prefix(r), "ready").exists():
                r.gate, r.gate_since = "ready", now
            elif r.gate == "hold" and gate_file(self.gate_prefix(r), "released").exists():
                self.leave_gate(r, now)
        ready = sorted((r for r in self.running.values() if r.gate == "ready"), key=lambda r: queue_order(r.job))
        if not ready or any(r.holds_gpu() for r in self.running.values()):
            return
        first = ready[0]
        if not self.draining():
            for job in self.queued():
                if runs_alone(job) or queue_order(job) > queue_order(first.job):
                    break
                if gpu_bound(job) and not gated(job) and self.can_start(job):
                    return  # a rendering scenario job came first: admit() starts it now
        first.job["gate_wait_s"] = round(first.gate_wait(now), 1)
        first.gate, first.gate_since = "hold", now
        gate_file(self.gate_prefix(first), "grant").touch()
        if first.job["lane"] == "gpu":
            gate_file(self.gate_prefix(first), "go").touch()  # nothing between the grant and the tests
        self.log(f"gpu    {first.id}: takes the GPU after {first.job['gate_wait_s']:.0f} s in line")

    def leave_gate(self, r: Running, now: float) -> None:
        """The job no longer waits for the GPU or holds it: it ended, was stopped, or is about to be retried."""
        if r.gate == "ready":
            r.job["gate_wait_s"] = round(r.gate_wait(now), 1)
        elif r.gate == "hold":
            r.job["gpu_s"] = round(r.job.get("gpu_s", 0) + now - r.gate_since, 1)
        if r.gate:
            r.gate = "released"

    def admit(self, now: float) -> None:
        for job in self.queued():
            if job.get("v") != PROTOCOL or job.get("lane") not in LANES:
                note = (f"protocol v{job.get('v')} is not v{PROTOCOL}: merge master into your branch"
                        if job.get("v") != PROTOCOL else
                        f"lane '{job.get('lane')}' is unknown to this builder, which runs older code: report it to "
                        "skate-lead, who restarts the builder")
                self.finish_record(job, "refused", started=now, note=note)  # the result first: see job_phase()
                (self.root / "queue" / f"{job['id']}.json").unlink(missing_ok=True)
                continue
            unknown = unknown_fields(job, REQUEST_FIELDS)
            if unknown:
                self.finish_record(job, "refused", started=now, note=stale_server_note(unknown))
                (self.root / "queue" / f"{job['id']}.json").unlink(missing_ok=True)
                continue
            if self.can_start(job):
                self.start(job, now)
            elif runs_alone(job):
                break  # nothing overtakes a waiting full suite or full device run, or it would starve

    def start(self, job: dict, now: float) -> None:
        src = self.root / "queue" / f"{job['id']}.json"
        dst = self.root / "running" / f"{job['id']}.json"
        try:
            os.replace(src, dst)
        except FileNotFoundError:
            return
        job.setdefault("attempts", 0)
        job.setdefault("infra", [])
        job["queued_s"] = round(now - job.get("submitted", now), 1)
        job["gate_wait_s"] = job["gpu_s"] = 0
        r = Running(job=job, started=now, flags=dict(job.get("flags", {})))
        self.running[job["id"]] = r
        if job["lane"] == "gpu":
            self.join_queued(r, now)
        self.step_running(r, now)

    def join_queued(self, r: Running, now: float) -> None:
        """Takes the worktree's other queued GPU jobs into this run. Each moves to running/ (the new file first: see
        job_phase()), so its client sees it running; recover() puts it back in the queue on its own."""
        for other in self.queued():
            if not can_join(r.job, other):
                continue
            other["queued_s"] = round(now - other.get("submitted", now), 1)
            write_json(self.root / "running" / f"{other['id']}.json", {**other, "joined_to": r.id})
            (self.root / "queue" / f"{other['id']}.json").unlink(missing_ok=True)
            r.joined.append(other)
            self.log(f"join   {other['id']} runs with {r.id}")

    def requeue(self, job: dict) -> None:
        write_json(self.root / "queue" / f"{job['id']}.json", job)
        (self.root / "running" / f"{job['id']}.json").unlink(missing_ok=True)

    def job_dir(self, job_id: str) -> Path:
        d = self.root / "jobs" / job_id
        d.mkdir(parents=True, exist_ok=True)
        return d

    def launch(self, r: Running, now: float) -> None:
        job = r.job
        job["attempts"] += 1
        if job["attempts"] == 1:
            # Checked once per job on the host that runs it; kept in the job env, so a retry and the result show it.
            vk = vk_validation_env(job)
            if vk:
                job["env"] = {**job.get("env", {}), **vk}
                self.log(f"vulkan {job['id']}: no Khronos validation layer on this host, SKATE_VK_VALIDATION=0")
            sdk = android_env(job, sdk=android_sdk)  # looked up now, so tests can replace it
            if sdk:
                job["env"] = {**job.get("env", {}), **sdk}
            elif needs_android(job) and "ANDROID_HOME" not in job.get("env", {}):
                write_json(self.root / "running" / f"{job['id']}.json", {**job, "flags": r.flags})
                self.complete(r, "infra_failed", note="no Android SDK found on the build host (set "
                              "SKATE_BUILDER_ANDROID_SDK, or install it under %LOCALAPPDATA%\\Android\\Sdk)")
                return
        write_json(self.root / "running" / f"{job['id']}.json", {**job, "flags": r.flags})
        if not Path(job["worktree"]).is_dir():
            self.complete(r, "refused", note=f"worktree {job['worktree']} does not exist")
            return
        gate = gated(job)
        flags = r.flags
        if gate and job["lane"] == "device":
            flags = {k: v for k, v in flags.items() if k not in ("clean_first", "clean_tasks", "rerun_tasks")}  # its first build does
        cmd = gradle_cmd() + gradle_args(joined_request([job, *r.joined]), flags) if job["lane"] != "scenario" else []
        gate_opt: list[str] = []
        if gate:
            r.gate = "prep"
            gate_opt = ["--gate", str(self.gate_prefix(r))]
            if job["lane"] != "device":
                cmd = cmd[:len(gradle_cmd())] + gate_args(self.gate_prefix(r)) + cmd[len(gradle_cmd()):]
        if job["lane"] == "scenario":
            # TLG-131: no Gradle at all, the worktree's dist install runs skate test
            cmd = [sys.executable, str(Path(__file__).resolve()), "scenario-run", str(self.job_dir(job["id"])),
                   json.dumps(job["scenario"])]
        elif job["lane"] == "device":
            spec = ["--scenario", json.dumps(job["device_scenario"])] if job.get("device_scenario") else []
            if gate:
                spec += [*gate_opt, "--prepare", json.dumps(gradle_cmd() + device_prepare_args(job, r.flags))]
            cmd = [sys.executable, str(Path(__file__).resolve()), "device-run", str(self.job_dir(job["id"])), *spec,
                   "--", *cmd]
        elif job["lane"] == "run":
            cmd = [sys.executable, str(Path(__file__).resolve()), "run-session", str(self.job_dir(job["id"])),
                   json.dumps(job["run"]), *gate_opt, "--", *cmd]
        elif job.get("dist"):
            cmd = [sys.executable, str(Path(__file__).resolve()), "dist-install", str(self.job_dir(job["id"])),
                   *(["--create", json.dumps(job["create"])] if job.get("create") else []), "--", *cmd]
        log_path = self.job_dir(job["id"]) / "log.txt"
        with open(log_path, "ab") as logf:
            logf.write(f"=== attempt {job['attempts']}: {shlex.join(cmd)}\n".encode())
            logf.flush()
            r.proc = subprocess.Popen(cmd, cwd=job["worktree"], stdout=logf, stderr=subprocess.STDOUT,
                                      stdin=subprocess.DEVNULL, start_new_session=True, env=job_env(job))
        r.attempt_started = now
        extras = " ".join([f"{k}={v}" for k, v in sorted(job.get("env", {}).items())]
                          + (["profile"] if job.get("profile") else []))
        self.log(f"start  {job['id']} ({job['requester']}, {job['lane']}, attempt {job['attempts']}): "
                 f"{' '.join(job['tasks'])} {' '.join(job['tests'])} {extras}".rstrip())

    def step_running(self, r: Running, now: float) -> None:
        if r.proc is None:
            # TLG-133: a guards job starts Gradle beside its start snapshot instead of after it (git status on /mnt/c
            # takes 5-13 s, a third of a warm guards run); Gradle reads no source before its configuration ends.
            # TLG-131: a scenario job runs the dist install, not the tree: no snapshot.
            if r.job.get("check") and not self.check_ready(r):
                return
            ready = (r.job["lane"] == "scenario" or r.job.get("check") or self.tree_snapshot_ready(r)
                     or is_guards(r.job))
            if now >= r.not_before and ready:
                self.launch(r, now)
            return
        limit = job_limit(r.job)
        code = r.proc.poll()
        if code is None:
            if now - r.started - r.gate_wait(now) > limit:
                # TLG-144: the test the device was running tells a hang from slowness; read before the kill
                running_test = device_running_test(self.job_dir(r.id), r.job) if r.job["lane"] == "device" else ""
                self.kill(r)
                self.complete(r, "timed_out", note=f"no result after {int(limit)} s; the builder stopped the run"
                              + (f"; {running_test}" if running_test else ""))
                return
            # Jobs that run together have the time they would have had one after the other
            tests_limit = gpu_tests_limit(r.job) * (1 + len(r.joined))
            if r.gate == "hold" and now - r.gate_since > tests_limit:
                self.kill(r)
                self.complete(r, "timed_out", note=f"the tests held the GPU for {int(tests_limit)} s, the limit of an "
                              "agent's job; the builder stopped the run")
            return
        r.proc = None
        self.leave_gate(r, now)
        if code == 0:
            self.complete(r, "passed")
            return
        log_text = self.read_log(r.id, since_attempt=True)
        # TLG-131: the host failures classify() knows are Gradle's; a scenario job's failure is the scenario's
        infra = classify(log_text) if r.job["lane"] != "scenario" else None
        last = r.job["attempts"] >= MAX_ATTEMPTS
        if infra == "stale_classes" and (last or "stale_classes" in r.job["infra"]):
            infra = None  # a clean rebuild failed the same way: the code's own failure
        if infra == COMPILER_CRASH and infra in r.job["infra"]:
            self.complete(r, "failed", note="it crashed again after the clean: look at the file the log names under "
                                            "'File being compiled'")
            return
        if infra is None:
            self.complete(r, "failed")
            return
        r.job["infra"].append(infra)
        if infra == "smart_app_control":
            r.job["blocked_native_loads"] = r.job.get("blocked_native_loads", 0) + len(SMART_APP_CONTROL.findall(log_text))
        if last:
            note = f"build host failure ({infra}) on every attempt"
            if r.job.get("blocked_native_loads"):
                note += (f"; Smart App Control blocked {r.job['blocked_native_loads']} native library loads"
                         " (docs/bugs.md, PHY-42)")
            self.complete(r, "infra_failed", note=note)
            return
        if infra == "compile_oom":
            r.flags["heap"] = "6g"
            r.flags["in_process"] = True
        elif infra == "compiler_broken":
            r.flags["no_daemon"] = True
            r.flags["in_process"] = True
        elif infra == "stale_classes":
            r.flags["clean_first"] = True
            r.flags["rerun_tasks"] = True
        elif infra == COMPILER_CRASH:
            r.flags["clean_tasks"] = [f"{module}:clean" for module in crashed_modules(log_text)]
        elif infra == "locked_results":
            kill_windows_gradle(r.job["worktree"])
        if infra in ("daemon_unreachable", "smart_app_control"):  # give the reputation check time to answer
            r.not_before = now + env_float("SKATE_BUILDER_RETRY_DELAY", 30)
        if infra == "stop_command_received":
            self.log(f"ALERT  {r.id}: a foreign 'gradlew --stop' killed the run; retrying (agents must never --stop)")
        self.log(f"retry  {r.id}: {infra} {' '.join(r.flags.get('clean_tasks', []))}".rstrip())
        if r.not_before <= now:
            self.launch(r, now)

    def tree_snapshot_ready(self, r: Running) -> bool:
        """Whether the job's start snapshot is taken; the first call starts it on a worker. Gradle starts only after
        it, so an edit made once the job started is still flagged (tree_changed)."""
        if r.tree_start:
            return True
        if r.tree_future is None:
            r.tree_future = self.workers.submit(tree_state, r.job["worktree"], job_outputs(r.job))
        if not r.tree_future.done():
            return False
        try:
            r.tree_start = r.tree_future.result()
        except Exception as e:  # noqa: BLE001 - a failed snapshot must not stop the job
            self.log(f"tree   {r.id}: start snapshot failed ({e}); tree changes go unchecked")
            r.tree_start = "unchecked"
        return True

    def check_ready(self, r: Running) -> bool:
        """TLG-164: whether a check job is planned and has something to run. The first call starts the plan on a worker;
        a job with no part left to run ends here, passed, without Gradle."""
        if r.check is not None:
            return True
        if r.tree_future is None:
            r.tree_future = self.workers.submit(check_start, self.root, r.job)
        if not r.tree_future.done():
            return False
        future, r.tree_future = r.tree_future, None
        try:
            r.check, plan = future.result()
        except Exception as e:  # noqa: BLE001 - whatever stopped the plan, the job must end with a result
            self.complete(r, "refused", note=f"check could not plan the job: {e}")
            return False
        r.job["check_plan"], r.job["tasks"] = plan, plan["tasks"]
        if not plan["tasks"]:
            r.job["attempts"] = r.job.get("attempts", 0)
            self.complete(r, "passed", note="nothing left to run")
            return False
        return True

    def read_log(self, job_id: str, since_attempt: bool = False) -> str:
        try:
            text = (self.root / "jobs" / job_id / "log.txt").read_bytes().decode("utf-8", "replace")
        except OSError:
            return ""
        if since_attempt:
            i = text.rfind("=== attempt ")
            text = text[i:] if i >= 0 else text
        return text

    def kill(self, r: Running) -> None:
        if r.gate:
            gate_file(self.gate_prefix(r), "cancelled").touch()  # ends a Gradle daemon still waiting at the gate
        if r.proc is not None and r.proc.poll() is None:
            for sig in (signal.SIGTERM, signal.SIGKILL):
                try:
                    os.killpg(r.proc.pid, sig)
                except ProcessLookupError:
                    break
                try:
                    r.proc.wait(timeout=5)
                    break
                except subprocess.TimeoutExpired:
                    continue
        r.proc = None
        if r.job["lane"] == "scenario":
            kill_windows_java(r.job["scenario"]["dist"])  # the skate JVM outlives cmd.exe
            return
        kill_windows_gradle(r.job["worktree"])
        if r.job["lane"] == "run":
            stop_run_app(self.job_dir(r.id))

    def complete(self, r: Running, status: str, note: str = "") -> None:
        """Frees the slot now; the result (with the end snapshot) is written by a worker. The running/ file goes only
        after the result exists, so clients see the job running until then, and recover() re-queues it on a crash."""
        self.leave_gate(r, time.time())
        self.running.pop(r.id, None)
        note = "; ".join(n for n in (crash_note(r.flags), note) if n)
        # a guards job's snapshot may still run (TLG-133); a check's future is its plan, not a snapshot
        pending = r.tree_future if not r.tree_start and not r.job.get("check") else None

        def finish() -> None:
            tree_start = "" if r.tree_start == "unchecked" else r.tree_start
            if pending is not None:
                try:
                    tree_start = pending.result()
                except Exception:  # noqa: BLE001 - as in tree_snapshot_ready: tree changes go unchecked
                    tree_start = ""
            try:
                self.finish_record(r.job, status, started=r.started, note=note, tree_start=tree_start, joined=r.joined,
                                   check=r.check)
            finally:
                for job in (r.job, *r.joined):
                    (self.root / "running" / f"{job['id']}.json").unlink(missing_ok=True)
        self.finishing[r.id] = (r.job["worktree"], self.workers.submit(finish))

    def reap_finished(self) -> None:
        for job_id, (_, fut) in list(self.finishing.items()):
            if fut.done():
                del self.finishing[job_id]
                if fut.exception():
                    self.log(f"ALERT  {job_id}: writing the result failed: {fut.exception()!r}")

    def finish_record(self, job: dict, status: str, started: float, note: str = "", tree_start: str = "",
                      joined: list[dict] | tuple = (), check: dict | None = None) -> None:
        wt = job.get("worktree", "")
        exists = bool(wt) and Path(wt).is_dir()
        totals, failed = junit_results(wt, started) if exists else ({}, [])
        log_text = self.read_log(job["id"])
        attempt_log = self.read_log(job["id"], since_attempt=True)
        findings = lint_findings(job, log_text)
        if exists:
            findings = mark_revived(wt, findings)
        tree_end = tree_state(wt, job_outputs(job)) if exists and tree_start else ""
        result = {
            "v": PROTOCOL, "id": job["id"], "status": status, "exit": STATUS_EXIT[status],
            "requester": job.get("requester"), "lane": job.get("lane"), "tasks": job.get("tasks"),
            "tests": job.get("tests"), "env": job.get("env", {}), "attempts": job.get("attempts", 0),
            "infra": job.get("infra", []), "blocked_native_loads": job.get("blocked_native_loads", 0),
            "queued_s": job.get("queued_s", 0), "gate_wait_s": job.get("gate_wait_s", 0), "gpu_s": job.get("gpu_s", 0),
            "run_s": round(max(0.0, time.time() - started - job.get("gate_wait_s", 0)), 1),
            "head": head_of(wt) if exists else "", "tree_changed": bool(tree_start and tree_end != tree_start),
            "totals": totals, "failed": failed[:50],
            "compile_errors": [ln for ln in attempt_log.splitlines() if ln.startswith("e: ")][:30],
            "gradle_deprecated": GRADLE_DEPRECATED in attempt_log,
            "lint_findings": findings[:LINT_FINDINGS_MAX], "lint_count": len(findings),
            "note": note, "log": str(self.job_dir(job["id"]) / "log.txt"),
        }
        if job.get("lane") == "gpu":
            done, gpu_failed, current = gpu_progress(self.job_dir(job["id"]) / f"gate-{job.get('attempts', 0)}")
            result["gpu_classes"] = done
            if status in ("timed_out", "cancelled"):  # Gradle was stopped before it wrote its result files
                failed = gpu_failed
                result.update(failed=failed[:50], gpu_running=current, totals={
                    "tests": sum(c["tests"] for c in done), "failures": sum(c["failures"] for c in done), "errors": 0,
                    "skipped": sum(c["skipped"] for c in done)})
        if job.get("profile") and wt:
            result["profile"] = profile_dir(job)
        if job.get("lane") in ANDROID_LANES:
            result.update(android_outputs(job, self.job_dir(job["id"]), started if exists else None))
        if job.get("lane") == "run":
            result.update(run_outputs(self.job_dir(job["id"])))
        if job.get("dist"):
            dist = read_json(self.job_dir(job["id"]) / "dist.json")
            if dist:
                result["dist"] = dist
        if job.get("lane") == "scenario":
            report = read_json(self.job_dir(job["id"]) / "scenario.json")
            if report:
                result["scenario"] = report
        if job.get("check"):
            check_finish(self.root, job, result, failed, attempt_log, check, started)
            status = result["status"]
        if joined:
            self.finish_joined(result, [job, *joined], failed, junit_classes(wt, started) if exists else set(), log_text,
                               tree_start)
            return
        fail_skipped(result, job)
        settle_unrun(result, job, reused_tasks(log_text), result["totals"].get("tests", 0),
                     result["totals"].get("skipped", 0))
        status, note = result["status"], result["note"]
        write_json(self.job_dir(job["id"]) / "result.json", result)
        self.keep_history(result, job, check_tree(result) if job.get("check") else tree_start)
        self.log(f"done   {job['id']}: {status}" + (f" ({note})" if note else ""))

    def keep_history(self, result: dict, job: dict, tree: str) -> None:
        """Adds the job to its day's history; one append per line, so the worker threads' lines never mix."""
        try:
            day = self.root / HISTORY_DIR / f"{time.strftime('%Y-%m-%d')}.jsonl"
            day.parent.mkdir(exist_ok=True)
            with open(day, "ab", buffering=0) as f:
                f.write((json.dumps(history_entry(result, job, tree)) + "\n").encode())
        except (OSError, KeyError, TypeError) as e:
            self.log(f"history {result.get('id')}: not kept ({e!r})")  # the result matters more

    def finish_joined(self, result: dict, jobs: list[dict], failed: list[dict], classes: set[str], log_text: str,
                      tree: str) -> None:
        """One result per job of a joined run: its own tests decide it; times, totals and log are the whole run's."""
        for job in jobs:
            status, own, why = joined_verdict(job, result["status"], failed, classes, log_text)
            others = ", ".join(j["id"] for j in jobs if j is not job)
            note = "; ".join(n for n in (result["note"], why, f"ran in one Gradle job with {others} (times, totals and "
                                                              "log cover all of them)") if n)
            res = {
                **result, "id": job["id"], "tasks": job["tasks"], "tests": job["tests"], "status": status,
                "exit": STATUS_EXIT[status], "queued_s": job.get("queued_s", 0), "failed": own[:50], "note": note,
                "joined_to": "" if job is jobs[0] else jobs[0]["id"],
                "gpu_classes": [c for c in result["gpu_classes"] if any(
                    pattern_matches(p, c["class"].split("$")[0]) for ps in test_filters(job).values() for p in ps or ["*"])]}
            fail_skipped(res, job)
            mine = [t for t in reused_tasks(log_text) if t in job["tasks"]]
            settle_unrun(res, job, mine, sum(case_of(job, c) for c in classes))
            write_json(self.job_dir(job["id"]) / "result.json", res)
            self.keep_history(res, job, tree)
            self.log(f"done   {job['id']}: {res['status']} ({res['note']})")

    def handle_cancels(self) -> None:
        for marker in (self.root / "cancel").glob("*"):
            job_id = marker.name
            marker.unlink(missing_ok=True)
            if job_id in self.running:
                r = self.running[job_id]
                self.kill(r)
                for other in r.joined:
                    self.requeue(other)
                r.joined = []
                self.complete(r, "cancelled", note="cancelled by request")
                continue
            host = next((r for r in self.running.values() if any(j["id"] == job_id for j in r.joined)), None)
            if host:
                other = next(j for j in host.joined if j["id"] == job_id)
                host.joined.remove(other)
                self.finish_record(other, "cancelled", started=time.time(),
                                   note=f"cancelled by request; {host.id} still runs its tests")
                (self.root / "running" / f"{job_id}.json").unlink(missing_ok=True)
                continue
            q = self.root / "queue" / f"{job_id}.json"
            job = read_json(q)
            if job:
                q.unlink(missing_ok=True)
                self.finish_record(job, "cancelled", started=time.time(), note="cancelled before it started")

    def write_state(self, now: float) -> None:
        state = {
            # The write time, not tick()'s start: a tick that blocked would otherwise stamp a stale heartbeat
            # over the heartbeat thread's fresh one.
            "v": PROTOCOL, "pid": os.getpid(), "heartbeat": time.time(), "slots": self.slots,
            "code_sha256": self.code_sha, "started": self.started, "fields": sorted(REQUEST_FIELDS),
            "code_path": str(Path(__file__).resolve()), "draining": self.draining() or self.restart_due,
            "restarted": self.restarted,
            "running": [{"id": r.id, "requester": r.job["requester"], "lane": r.job["lane"],
                         "attempt": r.job["attempts"], "running_s": round(now - r.started),
                         "gate": r.gate or ("hold" if r.holds_gpu() else ""),
                         "check": check_stage(r.job) if r.job.get("check") else ""}
                        for r in self.running.values()],
            "queue": [{"id": j["id"], "requester": j["requester"], "lane": j["lane"],
                       "submitted": j.get("submitted", now), "check": bool(j.get("check"))} for j in self.queued()],
        }
        with self.state_lock:
            self.state = state
            write_json(self.root / "state.json", state)

    def beat(self) -> None:
        """Refreshes only the heartbeat of the last snapshot; safe to call while tick() is busy."""
        with self.state_lock:
            if self.state:
                self.state = {**self.state, "heartbeat": time.time()}
                write_json(self.root / "state.json", self.state)

    def start_heartbeat(self, stop: dict) -> threading.Thread:
        self.write_state(time.time())
        period = env_float("SKATE_BUILDER_HEARTBEAT", HEARTBEAT_PERIOD_S)

        def run() -> None:
            while not stop["flag"]:
                time.sleep(period)
                try:
                    self.beat()
                except OSError:
                    pass  # a full disk or a vanished spool must not kill the thread; the next beat retries

        t = threading.Thread(target=run, name="heartbeat", daemon=True)
        t.start()
        return t

    def gc(self, now: float) -> None:
        for d in (self.root / "jobs").iterdir():
            res = d / "result.json"
            try:
                if res.exists() and now - res.stat().st_mtime > RESULT_TTL_S:
                    for f in d.iterdir():
                        f.unlink()
                    d.rmdir()
            except OSError:
                pass


# -------------------------------------------------------------------------------------------------------------- client

def pid_alive(pid) -> bool:
    try:
        os.kill(int(pid), 0)
    except PermissionError:
        return True  # exists, owned by someone else
    except (OSError, ValueError, TypeError):
        return False
    return True


def server_health(root: Path) -> str:
    """'alive', 'busy' (pid alive, heartbeat stale but under HEARTBEAT_DEAD_S) or 'down'.

    A stale heartbeat alone is not death (TLG-38): a busy builder is still holding the queue."""
    state = read_json(root / "state.json")
    if not state:
        return "down"
    age = time.time() - state.get("heartbeat", 0)
    if not pid_alive(state.get("pid")) or age > env_float("SKATE_BUILDER_DEAD_S", HEARTBEAT_DEAD_S):
        return "down"
    return "alive" if age <= HEARTBEAT_STALE_S else "busy"


def server_alive(root: Path) -> bool:
    return server_health(root) != "down"


# A builder older than TLG-78 publishes no "fields": it reads these (the set when TLG-78 landed). Never extend it.
LEGACY_REQUEST_FIELDS = frozenset({"v", "id", "submitted", "requester", "worktree", "lane", "tasks", "tests", "rerun",
                                   "env", "profile", "priority"})
RESTART_HINT = ("skate-lead restarts it with tools/herdr/builder.sh restart (drains, keeps the queue), or with "
                "tools/herdr/builder.sh serve in the builder tab when it predates TLG-126")


def stale_server_note(unknown: list[str]) -> str:
    return (f"the running skate-builder is older than this request and would drop {', '.join(unknown)}: report "
            f"BLOCKED <task>: builder runs old code ({RESTART_HINT}); nothing was queued")


def master_code_sha(worktree: Path) -> str:
    """sha256 of master's tools/herdr/builder.py as the worktree's git sees it; empty when there is no master."""
    try:
        r = subprocess.run(["git", "-C", str(worktree), "show", "master:tools/herdr/builder.py"], capture_output=True,
                           timeout=20)
    except (OSError, subprocess.SubprocessError):
        return ""
    return code_sha256(r.stdout) if r.returncode == 0 else ""


def server_drift(state: dict, master_sha: str) -> str:
    """A warning when the builder runs another builder.py than master's (TLG-78); empty when they match or master is
    unknown. The job still runs: only a request field the builder cannot apply is refused."""
    if not master_sha:
        return ""
    running = state.get("code_sha256")
    if running == master_sha:
        return ""
    what = f"builder.py {running[:12]}" if running else "a builder.py older than TLG-78"
    return (f"warning: skate-builder runs {what}, not master's ({master_sha[:12]}): it was started before master "
            f"changed, so newer builder fixes are missing; {RESTART_HINT}")


def server_refusal(state: dict, req: dict) -> str:
    """Why the running builder cannot take this request (a field it would silently drop), or empty."""
    known = state.get("fields")
    unknown = unknown_fields(req, set(known) if isinstance(known, list) else LEGACY_REQUEST_FIELDS)
    return stale_server_note(unknown) if unknown else ""


def submit(root: Path, req: dict) -> str:
    for f in (root / "queue").glob("*.json"):
        job = read_json(f)
        if job and request_key(job) == request_key(req):
            return job["id"]  # an identical request is already waiting: share its result
    job = {**req, "id": new_id(req), "submitted": time.time()}
    write_json(root / "queue" / f"{job['id']}.json", job)
    return job["id"]


def job_phase(root: Path, job_id: str, looks: int = 3, settle: float = 0.05) -> str:
    """Where [job_id] is. Checked in lifecycle order (queue, running, done) because the server creates a job's next
    file before it removes the last one: a job that moves on between two checks is found by the later one. A job
    re-queued by recover() moves backwards, so "unknown" is only said after [looks] looks."""
    for look in range(looks):
        if (root / "queue" / f"{job_id}.json").exists():
            return "queued"
        if (root / "running" / f"{job_id}.json").exists():
            return "running"
        if (root / "jobs" / job_id / "result.json").exists():
            return "done"
        if look + 1 < looks:
            time.sleep(settle)
    return "unknown"


def queue_position(root: Path, job_id: str) -> int:
    state = read_json(root / "state.json") or {}
    ids = [j["id"] for j in state.get("queue", [])]
    return ids.index(job_id) + 1 if job_id in ids else 0


def is_lint(req: dict) -> bool:
    return any(t.rsplit(":", 1)[-1].startswith("detekt") for t in req.get("tasks") or [])


def lint_findings(job: dict, log_text: str) -> list[str]:
    """The detekt findings a lint job printed, so the result names them without the log."""
    if not is_lint(job):
        return []
    found = [ln.strip() for ln in log_text.splitlines() if LINT_FINDING.match(ln.rstrip())]
    return list(dict.fromkeys(found))


def mark_revived(worktree: str, findings: list[str]) -> list[str]:
    """[findings] with lint_local.REVIVED_MARK on the old ones the branch's edits brought back (TLG-159). It only
    explains: a failure here (no merge base with master, a file gone since) leaves the findings as they are."""
    if not findings:
        return findings
    try:
        import lint_local
        wt = Path(worktree)
        roots = [windows_path(worktree).rstrip("\\") + "\\", worktree.rstrip("/") + "/"]
        parts = []
        for f in findings:
            p = lint_local.finding_parts(f)
            root = next((r for r in roots if p and p[0].lower().startswith(r.lower())), None)
            parts.append((p[0][len(root):].replace("\\", "/"), p[1], p[2]) if root else None)
        marks = lint_local.revived(wt, lint_local.merge_base(wt, "master"), parts)
        return [f + (lint_local.REVIVED_MARK if old else "") for f, old in zip(findings, marks)]
    except Exception:  # noqa: BLE001 - the result must be written whatever happens to the marks
        return findings


def lint_lines(res: dict) -> list[str]:
    """The result's detekt findings, under a line that counts them."""
    findings = res.get("lint_findings") or []
    if not findings:
        return []
    count = res.get("lint_count", len(findings))
    listed = f", the first {len(findings)} listed" if count > len(findings) else ""
    lines = [f"lint findings ({count}{listed}; full reports in each module's build/reports/detekt):"]
    lines += [f"  {f}" for f in findings]
    import lint_local
    if any(f.endswith(lint_local.REVIVED_MARK) for f in findings):
        lines.append(lint_local.REVIVED_NOTE)
    return lines


def gate_times(res: dict) -> str:
    """The GPU part of a gated job's times (TLG-165): run_s leaves out the wait in line."""
    if not res.get("gpu_s") and not res.get("gate_wait_s"):
        return ""
    return f"compiled, then waited {res.get('gate_wait_s', 0):.0f} s for the GPU and held it {res.get('gpu_s', 0):.0f} s, "


def stopped_gpu_lines(res: dict) -> list[str]:
    """What a GPU run the builder stopped had finished, and what is left to run."""
    if res["status"] not in ("timed_out", "cancelled") or "gpu_classes" not in res:
        return []
    done = res["gpu_classes"]
    lines = [f"finished before the stop: {len(done)} test classes"]
    for c in done:
        verdict = f"{c['failures']} of {c['tests']} tests FAILED" if c["failures"] else f"passed ({c['tests']} tests)"
        lines.append(f"  {c['class']}: {verdict}, {c['s']:.0f} s")
    if res.get("gpu_running"):
        lines.append(f"  stopped in {res['gpu_running']}")
    left = [t for t in res.get("tests") or [] if not any(pattern_matches(t, c["class"].split("$")[0]) for c in done)]
    if left:
        lines.append(f"not finished: {', '.join(left)}")
    return lines


def deprecated_lines(res: dict) -> list[str]:
    return [f"WARNING: the log says '{GRADLE_DEPRECATED}': CI fails on it (--warning-mode=fail), even with every test "
            "green. Look for the cause in the build files you changed"] if res.get("gradle_deprecated") else []


def jolt_lines(res: dict) -> list[str]:
    """land.py reads the first line."""
    return [f"Jolt untested: {', '.join(res['jolt_blocked'])}",
            "JOLT BLOCKED, not green: Windows blocked joltjni.dll (docs/bugs.md, BUG-022) in every failed test; nothing else "
            "failed. A landing leaves these classes to CI. Name them as untested in your DONE line."]


def format_result(res: dict) -> str:
    if res.get("check"):
        return format_check(res)
    lines = [f"job {res['id']}: {res['status']} in {res['run_s']:.0f} s (queued {res['queued_s']:.0f} s, "
             f"{gate_times(res)}attempts {res['attempts']}{', host failures retried: ' + ', '.join(res['infra']) if res['infra'] else ''})"]
    if res.get("note"):
        lines.append(f"note: {res['note']}")
    t = res.get("totals") or {}
    if t.get("tests"):
        lines.append(f"tests: {t['tests']} run, {t['failures']} failures, {t['errors']} errors, {t['skipped']} skipped")
    lines += stopped_gpu_lines(res)
    for f in res.get("failed", []):
        lines.append(f"FAILED {f['test']}: {f['message']}")
    lines += res.get("compile_errors", [])
    lines += lint_lines(res)
    if res.get("env"):
        lines.append("test environment: " + " ".join(f"{k}={v}" for k, v in sorted(res["env"].items())))
    if res.get("profile"):
        jfr = sorted(Path(res["profile"]).glob("*.jfr")) if Path(res["profile"]).is_dir() else []
        lines.append(f"JFR recordings ({len(jfr)}): {res['profile']}  (open the one whose stacks hold your test class:"
                     " jfr.exe print --stack-depth 60 --events jdk.ExecutionSample,jdk.NativeMethodSample <file>)")
    dev = res.get("device")
    if dev:
        lines.append("android device: " + (dev.get("error") or describe_device(dev)))
    if "device_scenario" in res:
        lines += res["device_scenario"] or [f"{DEVICE_SCENARIO_TAG} no report in logcat (see the logcat file)"]
    for apk in res.get("apks", []):
        lines.append(f"apk: {apk}")
    for name in ("logcat", "screenshot"):
        if res.get(name):
            lines.append(f"{name}: {res[name]}")
    win = res.get("window")
    if win:
        lines.append("app window: " + (win.get("error") or describe_window(win)))
    script = (win or {}).get("script")
    if script:
        lines.append(f"script: {script['status']}" + ("" if script["status"].startswith("done") else "; the job fails"))
        lines += [f"  {ln}" for ln in script.get("lines", [])]
    if (win or {}).get("files"):
        lines.append(f"files of the script ({RUN_FILES_MARK}): {win['files']}  (kept for a day)")
    timeline = (win or {}).get("input_timeline")
    if timeline:
        lines.append(f"input timeline: {timeline['status']}" +
                     ("" if timeline["status"].startswith("playing") else "; the job fails"))
        lines += [f"  {ln}" for ln in timeline.get("lines", [])]
    if (win or {}).get("input"):
        lines.append(f"input: {win['input']['events']} events played from the first frame (automation file "
                     f"{win['input']['automation']}, the game's log {win['input']['log']})")
    black = set(res.get("black_screenshots") or [])
    for shot in res.get("screenshots", []):
        lines.append(f"screenshot: {shot}" + ("  (ALL BLACK)" if shot in black else ""))
    if black:
        every = len(black) == len(res.get("screenshots", []))
        lines.append("WARNING: " + ("every screenshot is" if every else f"{len(black)} screenshot(s) are") +
                     " all black: the app's back buffer held a black frame (TLG-96)" +
                     ("; the job fails" if every else ""))
    missing = (win or {}).get("missing") or []
    if missing:
        lines.append(f"WARNING: the app wrote no screenshot at {', '.join(f'{t:g}' for t in missing)} s (its "
                     "[run-capture] lines are in the log)" + ("; the job fails" if not res.get("screenshots") else ""))
    if res.get("video"):
        lines.append(f"video: {res['video']}")
    if res.get("dist"):
        lines += format_dist(res["dist"])
    if res.get("scenario"):
        lines += format_scenario(res["scenario"])
    lines += deprecated_lines(res)
    if res.get("tree_changed"):
        lines.append("WARNING: the working tree changed during the run; this result describes neither tree exactly")
    if res.get("jolt_blocked"):
        lines += jolt_lines(res)
    elif res["status"] == "infra_failed":
        lines.append("This is the build host, not your code: report BLOCKED <task>: build host failure (job id above).")
    lines.append(f"log: {res['log']}")
    return "\n".join(lines)


def format_dist(dist: dict) -> list[str]:
    """build.sh dist (TLG-109): where the install is, how to start it, its version and the AI kit it carries."""
    if dist.get("error"):
        return [f"dist: {dist['error']}"]
    lines = [f"dist: {dist['dir']} (Windows {dist['dir_windows']}), replaced by this job",
             f"skate: {dist['skate']}  (WSL: {dist['skate_wsl']})",
             f"skate-mcp: {dist['skate_mcp']}  (WSL: {dist['skate_mcp_wsl']})"]
    if dist.get("version"):
        lines.append(f"skate --version: {dist['version']}")
    elif dist.get("starts"):
        lines.append("WARNING: this CLI has no 'skate --version' (it exits with an error); 'skate help' ran")
    if not dist.get("starts"):
        lines.append(f"WARNING: the installed skate did not start: {dist.get('start_error', '')}; the job fails")
    project = dist.get("project")
    if project:
        lines.append(f"project: {project.get('file') or project['error'] + '; the job fails'}")
        if project.get("file"):
            folder = Path(project["file"]).parent
            lines.append(f"open it: build.sh run editor --project {folder}; test it: build.sh scenario {folder}")
        return lines
    lines.append("test projects: build.sh project <template> creates one with this worktree's build; skate on the PATH is "
                 "another install")
    kit = dist.get("kit") or []
    if kit:
        lines.append(f"AI kit ({len(kit)} files, rendered by skate create / skate ai update):")
        lines += [f"  {f}" for f in kit]
    else:
        lines.append(f"WARNING: no AI kit in the install's jars ({DIST_KIT}): skate create writes no AI files")
    return lines


def android_outputs(job: dict, job_dir: Path, since: float | None) -> dict:
    """What an Android job leaves for the agent: fresh APKs, and the device-run report, logcat and screenshot."""
    out: dict = {}
    if since is not None and job.get("lane") == "apk":
        apks = sorted(Path(job["worktree"]).glob("android/build/outputs/apk/*/*.apk"))
        apks += sorted(Path(job["worktree"]).glob("build/libs/skate-player.apk"))  # the Android export template
        out["apks"] = [str(a) for a in apks if a.stat().st_mtime >= since]
    dev = read_json(job_dir / "device.json")
    if dev:
        out["device"] = dev
    report = job_dir / "device-scenario.txt"
    if job.get("device_scenario") and report.is_file():
        out["device_scenario"] = report.read_text(encoding="utf-8", errors="replace").splitlines()
    for name, file in (("logcat", "logcat.txt"), ("screenshot", "screenshot.png")):
        if (job_dir / file).is_file():
            out[name] = str(job_dir / file)
    return out


def describe_device(dev: dict) -> str:
    gles = dev.get("gles") or "unknown"
    who = dev.get("serial", "?") + (f" ({dev['model']})" if dev.get("model") else "")
    parts = [who, f"API {dev.get('sdk', '?')}", dev.get("abi", "?"), f"GL ES {gles}"]
    text = ", ".join(parts)
    if dev.get("gles_renderer"):
        text += f" ({dev['gles_renderer']})"
    if dev.get("booted"):
        text += "; booted by this job"
    return text


def lost_message(job_id: str, phase: str) -> str:
    return (f"job {job_id} lost: skate-builder is not running (the job was {phase}). Report BLOCKED <task>: builder "
            f"down (skate-lead restarts it with herd.sh); after the restart, tools/herdr/build.sh wait {job_id} picks it "
            "up (the builder re-queues an interrupted job once) or resubmit.")


def wait_for(root: Path, job_id: str, wait_max: float, out=print) -> int:
    poll = env_float("SKATE_BUILDER_CLIENT_POLL", 1.0)
    deadline = time.time() + wait_max
    announced = ""
    while True:
        phase = job_phase(root, job_id)
        if phase == "done":
            res = read_json(root / "jobs" / job_id / "result.json")
            if res:
                log = root / "jobs" / job_id / "log.txt"
                blocked = jolt_blocked(res, log.read_text(encoding="utf-8", errors="replace")) if log.exists() else []
                out(format_result({**res, "jolt_blocked": blocked}))
                return EXIT_JOLT if blocked else res["exit"]
        elif phase == "unknown":
            out(f"unknown job {job_id}")
            return EXIT_USAGE
        elif phase != announced:
            pos = queue_position(root, job_id) if phase == "queued" else 0
            out(f"job {job_id} {phase}" + (f" (position {pos})" if pos else ""))
            announced = phase
        if not server_alive(root):
            out(lost_message(job_id, phase))
            return EXIT_DOWN
        if time.time() >= deadline:
            out(f"still {phase}: run  tools/herdr/build.sh wait {job_id}")
            return EXIT_RUNNING
        time.sleep(poll)


GATE_STAGE = {"prep": " (compiling, no GPU yet)", "ready": " (compiled, in line for the GPU)", "hold": " (has the GPU)"}


def print_status(root: Path, job_id: str | None, out=print, master_sha: str = "") -> int:
    if job_id:
        phase = job_phase(root, job_id)
        if phase in ("queued", "running") and not server_alive(root):
            out(f"{job_id}: lost (was {phase}; skate-builder is not running)")
            return EXIT_DOWN
        out(f"{job_id}: {phase}")
        return EXIT_OK if phase != "unknown" else EXIT_USAGE
    state = read_json(root / "state.json")
    health = server_health(root)
    if not state or health == "down":
        out("skate-builder is not running")
        return EXIT_DOWN
    busy = f" (busy: heartbeat {time.time() - state['heartbeat']:.0f} s old)" if health == "busy" else ""
    out(f"skate-builder pid {state['pid']}, {len(state['running'])}/{state['slots']} slots busy{busy}")
    out(f"  {serving_line(state)}")
    if state.get("draining"):
        out("  restarting: no new job starts until the running ones end; the queue is kept (TLG-126)")
    for r in state["running"]:
        out(f"  running {r['id']} {r['requester']} {r['lane']} attempt {r['attempt']} {r['running_s']} s"
            + GATE_STAGE.get(r.get("gate") or "", "") + (f" (check: {r['check']})" if r.get("check") else ""))
    for i, j in enumerate(state["queue"], 1):
        out(f"  queued  #{i} {j['id']} {j['requester']} {j['lane']}" + (" (check)" if j.get("check") else ""))
    for line in lane_lines(state, read_history(root, time.strftime("%Y-%m-%d")), time.time()):
        out(line)
    drift = server_drift(state, master_sha)
    if drift:
        out(drift)
    return EXIT_OK


def span(seconds: float) -> str:
    return f"{seconds:.0f} s" if seconds < 90 else f"{seconds / 60:.0f} min" if seconds < 5400 else f"{seconds / 3600:.1f} h"


def read_history(root: Path, day: str) -> list[dict]:
    """The jobs that finished on [day] (YYYY-MM-DD), from the history."""
    jobs: dict[str, dict] = {}
    try:
        lines = (root / HISTORY_DIR / f"{day}.jsonl").read_text().splitlines()
    except OSError:
        lines = []
    for line in lines:
        try:
            entry = json.loads(line)
            jobs[entry["id"]] = entry
        except (ValueError, KeyError, TypeError):
            continue
    return list(jobs.values())


def older_results(root: Path, day: str, known: set[str]) -> list[dict]:
    """The [day]'s results still on disk that the history does not hold; their tree and request are unknown."""
    found = []
    for f in (root / "jobs").glob("*/result.json"):
        try:
            finished = f.stat().st_mtime
        except OSError:
            continue
        if f.parent.name in known or time.strftime("%Y-%m-%d", time.localtime(finished)) != day:
            continue
        res = read_json(f)
        if res:
            found.append({"gate_wait_s": 0, "gpu_s": 0, **{k: res[k] for k in ("id", "requester", "lane", "status", "queued_s",
                                                                           "run_s", "gate_wait_s", "gpu_s") if k in res},
                          "finished": finished, "tree": "", "request": "", "joined_to": res.get("joined_to", ""),
                          **({"parts": check_statuses(res)} if res.get("check") else {})})
    return found


def job_wait(entry: dict) -> float:
    return entry.get("queued_s", 0) + entry.get("gate_wait_s", 0)


def repeats(entries: list[dict]) -> list[dict]:
    """The runs of a request on the tree an earlier run of the same request already gave a verdict for."""
    seen, again = set(), []
    for e in sorted(entries, key=lambda e: e["finished"]):
        if not e.get("tree") or e.get("joined_to") or e["status"] not in ("passed", "failed"):
            continue
        key = (e["request"], e["tree"])
        if key in seen:
            again.append(e)
        seen.add(key)
    return again


def lane_lines(state: dict, history: list[dict], now: float) -> list[str]:
    """`status`: per lane, what waits now and how long, and today's average and longest wait."""
    lines = []
    for lane in LANES:
        queue = [now - j.get("submitted", now) for j in state["queue"] if j["lane"] == lane]  # an older builder: no time
        running = [r for r in state["running"] if r["lane"] == lane]
        done = [job_wait(e) for e in history if e["lane"] == lane]
        if not (queue or running or done):
            continue
        inline = sum(r.get("gate") == "ready" for r in running)
        lines.append(f"  lane {lane}: {len(running)} running" + (f" ({inline} in line for the GPU)" if inline else "")
                     + f", {len(queue)} queued" + (f" (longest {span(max(queue))})" if queue else "")
                     + (f"; today {len(done)} jobs, waited {span(sum(done) / len(done))} on average, "
                        f"{span(max(done))} at most" if done else ""))
    return lines


def print_summary(root: Path, day: str, out=print) -> int:
    """`build.sh summary [day]` (TLG-165): jobs, run and wait time per lane, and repeats on an unchanged tree."""
    entries = read_history(root, day)
    older = older_results(root, day, {e["id"] for e in entries})
    entries += older
    if not entries:
        out(f"no finished jobs on {day}")
        return EXIT_OK
    again = repeats(entries)
    out(f"skate-builder {day}: {len(entries)} jobs")
    out(f"  {'lane':<9}{'jobs':>5}{'passed':>8}{'failed':>8}{'run':>10}{'wait':>10}{'avg wait':>10}{'longest':>10}"
        f"{'GPU held':>10}{'repeats':>9}")
    for lane in [*[ln for ln in LANES if any(e["lane"] == ln for e in entries)], "total"]:
        mine = [e for e in entries if lane in (e["lane"], "total")]
        waits = [job_wait(e) for e in mine]
        out(f"  {lane:<9}{len(mine):>5}{sum(e['status'] == 'passed' for e in mine):>8}"
            f"{sum(e['status'] == 'failed' for e in mine):>8}{span(sum(e['run_s'] for e in mine)):>10}"
            f"{span(sum(waits)):>10}{span(sum(waits) / len(mine)):>10}{span(max(waits)):>10}"
            f"{span(sum(e.get('gpu_s', 0) for e in mine)):>10}{sum(lane in (e['lane'], 'total') for e in again):>9}")
    who: dict[str, list[float]] = {}
    for e in again:
        who.setdefault(e["requester"], []).append(e["run_s"])
    if who:
        out(f"  repeats on an unchanged tree: {len(again)} jobs, {span(sum(e['run_s'] for e in again))}: " + ", ".join(
            f"{w.removeprefix('skate-')} {len(t)} ({span(sum(t))})" for w, t in sorted(who.items(), key=lambda i: -sum(i[1]))))
    for line in check_summary(entries):
        out(line)
    joined = sum(bool(e.get("joined_to")) for e in entries)
    if joined:
        out(f"  {joined} GPU job(s) ran inside another one's Gradle job")
    if older:
        out(f"  {len(older)} of these jobs ended before the builder kept a history: their repeats and GPU time are unknown")
    return EXIT_OK


def print_log(root: Path, job_id: str, failed_only: bool, out=print) -> int:
    p = root / "jobs" / job_id / "log.txt"
    host = (read_json(p.with_name("result.json")) or read_json(root / "running" / f"{job_id}.json") or {}).get("joined_to")
    if host:
        p = root / "jobs" / host / "log.txt"  # it ran in that job's Gradle (TLG-165)
    if not p.exists():
        out(f"no log for {job_id}")
        return EXIT_USAGE
    lines = p.read_bytes().decode("utf-8", "replace").splitlines()
    if not failed_only:
        out("\n".join(lines))
        return EXIT_OK
    keep: set[int] = set()
    for i, ln in enumerate(lines):
        if re.search(r"FAILED|^e: |Exception|Error:|=== attempt", ln):
            keep.update(range(max(0, i - 2), min(len(lines), i + 12)))
    out("\n".join(lines[i] for i in sorted(keep)))
    return EXIT_OK


# ------------------------------------------------------------------------------------------------------ android device

def wsl_path(win: str) -> str:
    """WSL path of a Windows path (the reverse of windows_path)."""
    try:
        out = subprocess.run(["wslpath", "-u", win], capture_output=True, text=True, timeout=10).stdout.strip()
        if out:
            return out
    except (OSError, subprocess.SubprocessError):
        pass
    m = re.match(r"([A-Za-z]):\\(.*)", win)
    return f"/mnt/{m.group(1).lower()}/{m.group(2).replace(chr(92), '/')}" if m else win


def adb_cmd(sdk: str) -> list[str]:
    raw = os.environ.get("SKATE_BUILDER_ADB")
    return shlex.split(raw) if raw else [wsl_path(sdk + "\\platform-tools\\adb.exe")]


def start_emulator(sdk: str, avd: str) -> None:
    """Starts the emulator detached from this job: it outlives the run and the next device job reuses it."""
    raw = os.environ.get("SKATE_BUILDER_EMULATOR")
    if raw:
        subprocess.run([*shlex.split(raw), avd], capture_output=True, timeout=60)
        return
    gpu = os.environ.get("SKATE_BUILDER_EMULATOR_GPU", "host")
    exe = (sdk + "\\emulator\\emulator.exe").replace("'", "''")
    args = ",".join(f"'{a}'" for a in ("-avd", avd, "-no-window", "-no-audio", "-no-boot-anim", "-no-snapshot-save",
                                        "-gpu", gpu))
    ps = f"Start-Process -WindowStyle Hidden -FilePath '{exe}' -ArgumentList {args}"
    subprocess.run(["powershell.exe", "-NoProfile", "-Command", ps], capture_output=True, timeout=60)


def gles_version(prop: str) -> str:
    """ro.opengles.version (major << 16 | minor, e.g. 196610) as "3.2"; empty when unset or not a number."""
    try:
        v = int(prop.strip())
    except ValueError:
        return ""
    return f"{v >> 16}.{v & 0xFFFF}" if v > 0 else ""


def gles_line(dumpsys: str) -> str:
    """SurfaceFlinger's "GLES: vendor, renderer, OpenGL ES x.y ..." line, without its prefix."""
    for ln in dumpsys.splitlines():
        if ln.strip().startswith("GLES:"):
            return ln.strip()[5:].strip()
    return ""


class Adb:
    def __init__(self, cmd: list[str]):
        self.cmd = cmd

    def run(self, *args: str, serial: str = "", timeout: float = 60) -> subprocess.CompletedProcess:
        full = self.cmd + (["-s", serial] if serial else []) + list(args)
        return subprocess.run(full, capture_output=True, timeout=timeout, stdin=subprocess.DEVNULL)

    def text(self, *args: str, serial: str = "", timeout: float = 60) -> str:
        return self.run(*args, serial=serial, timeout=timeout).stdout.decode("utf-8", "replace").replace("\r", "")

    def online(self) -> list[str]:
        """Serials adb sees as online ("device" state; unauthorized or offline ones are left out)."""
        return [ln.split()[0] for ln in self.text("devices").splitlines()[1:]
                if len(ln.split()) > 1 and ln.split()[1] == "device"]

    def emulators(self) -> list[str]:
        return [s for s in self.online() if s.startswith("emulator-")]

    def phones(self) -> list[str]:
        """Physical devices (USB or Wi-Fi adb): every online serial that is not an emulator."""
        return sorted(s for s in self.online() if not s.startswith("emulator-"))

    def booted(self, serial: str) -> bool:
        return self.text("shell", "getprop", "sys.boot_completed", serial=serial).strip() == "1"

    def package_service_down(self, serial: str) -> bool:
        """Android's package manager is gone: nothing installs or starts any more, though the device looks booted."""
        return "not found" in self.text("shell", "service", "check", "package", serial=serial)

    def serial_of(self, avd: str) -> str:
        """The emulator running [avd], in whatever state adb sees it; "" when there is none."""
        serials = [ln.split()[0] for ln in self.text("devices").splitlines()[1:] if ln.startswith("emulator-")]
        return next((s for s in serials if self.text("emu", "avd", "name", serial=s).split("\n")[0].strip() == avd), "")


def headless_emulator_running(avd: str) -> bool:
    """Whether [avd] runs without a window, as start_emulator() starts it. One opened from Android Studio or by hand
    has another process name and is the human's."""
    raw = os.environ.get("SKATE_BUILDER_EMULATOR_PS")
    cmd = shlex.split(raw) if raw else [
        "powershell.exe", "-NoProfile", "-Command",
        "Get-CimInstance Win32_Process -Filter \"Name='qemu-system-x86_64-headless.exe'\" | "
        "ForEach-Object { $_.CommandLine }"]
    out = subprocess.run(cmd, capture_output=True, text=True, errors="replace", timeout=60, stdin=subprocess.DEVNULL).stdout
    return any(re.search(rf"-avd\s+{re.escape(avd)}(\s|$)", ln) and "-no-window" in ln for ln in out.splitlines())


def stop_emulator(adb: Adb, avd: str) -> bool:
    """Asks the builder's own emulator to shut down; True once it is gone, False when it is not ours or stays."""
    if not headless_emulator_running(avd):
        return False
    serial = adb.serial_of(avd)
    if not serial:
        return False
    adb.run("emu", "kill", serial=serial)
    deadline = time.time() + EMULATOR_STOP_S
    while time.time() < deadline:
        if not headless_emulator_running(avd):
            return True
        time.sleep(env_float("SKATE_BUILDER_DEVICE_POLL", 2.0))
    return False


def stop_idle_emulator(idle_s: int) -> str:
    """The log line for what was done, "" when no emulator of the builder's runs."""
    avd = os.environ.get("SKATE_BUILDER_AVD", DEFAULT_AVD)
    if not headless_emulator_running(avd):
        return ""
    if stop_emulator(Adb(adb_cmd(android_sdk())), avd):
        return f"emulator {avd} stopped: no device job for {idle_s} s"
    return f"ALERT  emulator {avd} has been idle for {idle_s} s and does not stop"


def ensure_emulator(adb: Adb, sdk: str, avd: str, say) -> tuple[str, bool]:
    """Serial of a booted emulator, booting [avd] when none is up; ("", booted) after the boot timeout."""
    serials = [s for s in adb.emulators() if adb.booted(s)]
    healthy = [s for s in serials if not adb.package_service_down(s)]
    if healthy:
        return healthy[0], False
    restart = bool(serials)
    if restart:
        say(f"the package service of {serials[0]} is down: restarting {avd}")
        if not stop_emulator(adb, avd):
            say(f"{serials[0]} is not the builder's headless {avd}, or it does not stop: left running")
            return "", False
    if restart or not adb.emulators():
        say(f"no emulator running: booting {avd} headless")
        start_emulator(sdk, avd)
    deadline = time.time() + env_float("SKATE_BUILDER_EMULATOR_BOOT_S", 300)
    poll = env_float("SKATE_BUILDER_DEVICE_POLL", 2.0)
    while time.time() < deadline:
        for serial in adb.emulators():
            if adb.booted(serial) and not adb.package_service_down(serial):
                return serial, True
        time.sleep(poll)
    return "", True


def choose_target(adb: Adb, sdk: str, avd: str, wanted: str, say) -> tuple[str, bool, str]:
    """(serial, booted by this job, error) of the device lane's target: [wanted] (ANDROID_SERIAL, e.g. a USB phone)
    when set, else a booted emulator, booting [avd] when none is up. A connected phone is never picked unasked (the
    human, 2026-12-09: the emulator is the default target)."""
    if wanted:
        if wanted in adb.online():
            return wanted, False, ""
        if wanted.startswith("emulator-") and not adb.emulators():
            serial, booted = ensure_emulator(adb, sdk, avd, say)
            if serial == wanted:
                return serial, booted, ""
            return "", booted, f"emulator did not boot as {wanted} ({avd})" if not serial else \
                f"the emulator came up as {serial}, not {wanted}"
        return "", False, f"device {wanted} is not connected (online: {', '.join(adb.online()) or 'none'})"
    serial, booted = ensure_emulator(adb, sdk, avd, say)
    return serial, booted, "" if serial else f"emulator did not boot ({avd}) within the boot timeout"


def probe_device(adb: Adb, serial: str) -> dict:
    """The device facts a report needs: API level, ABI and GL ES version (the property and the driver's own line)."""
    prop = lambda name: adb.text("shell", "getprop", name, serial=serial).strip()
    line = gles_line(adb.text("shell", "dumpsys", "SurfaceFlinger", serial=serial, timeout=120))
    m = re.search(r"OpenGL ES (\d+\.\d+)", line)
    dev = {"serial": serial, "kind": "emulator" if serial.startswith("emulator-") else "phone",
           "model": prop("ro.product.model"), "sdk": prop("ro.build.version.sdk"), "abi": prop("ro.product.cpu.abi"),
           "gles_prop": gles_version(prop("ro.opengles.version")), "gles_driver": m.group(1) if m else "",
           "gles_renderer": line}
    dev["gles"] = dev["gles_driver"] or dev["gles_prop"]
    return dev


TEST_RUNNER_LINE = re.compile(r"TestRunner\s*:\s*(started|finished): (\S+)\(([^()]+)\)")


def running_test(logcat: str) -> tuple[str, int]:
    """(Class#method the instrumentation started last and did not finish, or "", tests finished) from TestRunner's
    logcat lines (TLG-144)."""
    started, finished = "", 0
    for m in TEST_RUNNER_LINE.finditer(logcat):
        name = f"{m.group(3)}#{m.group(2)}"
        if m.group(1) == "started":
            started = name
        else:
            finished += 1
            if name == started:
                started = ""
    return started, finished


def device_running_test(job_dir: Path, job: dict) -> str:
    """What the device was doing when a device job hit its limit (TLG-144): the test running and the tests finished, from
    the device's logcat; "" when the device or adb cannot tell. A test that stays the running one across limits hangs;
    a run that finished many tests is slow."""
    serial = (read_json(job_dir / "device.json") or {}).get("serial")
    if not serial:
        return ""
    sdk = (job.get("env") or {}).get("ANDROID_HOME") or android_sdk()
    try:
        text = Adb(adb_cmd(sdk)).text("logcat", "-d", "-s", "TestRunner:I", serial=serial, timeout=30)
    except (OSError, subprocess.SubprocessError):
        return ""
    test, finished = running_test(text)
    if test:
        return f"test running at the limit: {test} ({finished} tests finished before it)"
    return f"no test running at the limit ({finished} tests finished)" if finished else ""


def device_scenario_spec(path: Path) -> dict:
    """The --scenario file and the input timeline file it names (`"input": "<name>.jsonl"`, read next to it) for
    build.sh android device --scenario (TLG-144, AND-30). Raises ValueError when one is missing."""
    if not path.is_file():
        raise ValueError(f"no scenario file {path}")
    try:
        data = json.loads(path.read_text(encoding="utf-8-sig"))
    except (OSError, ValueError) as e:
        raise ValueError(f"{path.name} is not a JSON scenario file: {e}") from e
    spec = {"file": str(path), "input": ""}
    named = data.get("input") if isinstance(data, dict) else None
    if isinstance(named, str):
        if "/" in named or "\\" in named:
            raise ValueError(f"{path.name}: 'input' names a file next to the scenario, not a path ('{named}')")
        sibling = path.parent / named
        if not sibling.is_file():
            raise ValueError(f"{path.name}: no input timeline {named} next to it")
        spec["input"] = str(sibling)
    return spec


def push_scenario(adb: Adb, serial: str, spec: dict) -> str:
    """Pushes the scenario (and its input timeline) to DEVICE_SCENARIO_DIR, emptied first; "" or the error."""
    adb.run("shell", "rm", "-rf", DEVICE_SCENARIO_DIR, serial=serial)
    adb.run("shell", "mkdir", "-p", DEVICE_SCENARIO_DIR, serial=serial)
    for f in (spec.get("file"), spec.get("input")):
        if not f:
            continue
        r = adb.run("push", windows_path(f), f"{DEVICE_SCENARIO_DIR}/{Path(f).name}", serial=serial, timeout=120)
        if r.returncode != 0:
            return f"adb push {Path(f).name} failed: " + (r.stderr or r.stdout).decode("utf-8", "replace").strip()[:300]
    return ""


def scenario_lines(logcat: str) -> list[str]:
    """DeviceScenarioTest's report: each logcat line holding [device-scenario], from the tag on (AND-30)."""
    return [ln[ln.index(DEVICE_SCENARIO_TAG):].rstrip() for ln in logcat.replace("\r", "").splitlines()
            if DEVICE_SCENARIO_TAG in ln]


def device_run(job_dir: Path, gradle: list[str], say=None, scenario: dict | None = None, gate: str = "",
               prepare: list[str] | None = None) -> int:
    """Device lane step (AND-1): a target (choose_target), its GL ES report, the --scenario file pushed (TLG-144), the
    connected tests, then logcat, the scenario report and a screenshot. With a [gate] (TLG-165), [prepare] builds the
    APKs first and the device is untouched until the builder grants it."""
    say = say or (lambda m: print(f"{DEVICE_TAG} {m}", flush=True))
    sdk = os.environ.get("ANDROID_HOME") or android_sdk()
    avd = os.environ.get("SKATE_BUILDER_AVD", DEFAULT_AVD)
    adb = Adb(adb_cmd(sdk))
    if gate:
        wanted = os.environ.get("ANDROID_SERIAL", "").strip()
        try:
            missing = bool(wanted) and not wanted.startswith("emulator-") and wanted not in adb.online()
        except (OSError, subprocess.SubprocessError):
            missing = True  # choose_target reports it below, without a build first
        if not missing:
            code = subprocess.run(prepare or gradle, stdin=subprocess.DEVNULL).returncode
            if code != 0:
                return code
            gate_file(gate, "ready").touch()
            if not await_grant(gate):
                say("stopped before its turn on the device")
                return EXIT_FAILED
    try:
        serial, booted, error = choose_target(adb, sdk, avd, os.environ.get("ANDROID_SERIAL", "").strip(), say)
    except (OSError, subprocess.SubprocessError) as e:
        say(f"adb failed: {e}")
        write_json(job_dir / "device.json", {"error": f"adb failed: {e}"})
        return EXIT_FAILED
    if not serial:
        say(error)  # "emulator did not boot" is a host failure (INFRA_SIGNATURES); a missing phone is not
        write_json(job_dir / "device.json", {"error": error, "booted": booted})
        return EXIT_FAILED
    dev = {**probe_device(adb, serial), "booted": booted}
    if dev["kind"] == "emulator":
        dev["avd"] = avd
    write_json(job_dir / "device.json", dev)
    say(describe_device(dev))
    adb.run("logcat", "-c", serial=serial)
    if scenario:
        try:
            error = push_scenario(adb, serial, scenario)
        except (OSError, subprocess.SubprocessError) as e:
            error = f"adb push failed: {e}"
        if error:
            say(error)
            return EXIT_FAILED
        say(f"scenario {Path(scenario['file']).name} pushed to {DEVICE_SCENARIO_DIR}")
    env = dict(os.environ, ANDROID_SERIAL=serial)
    env["WSLENV"] = ":".join([e for e in env.get("WSLENV", "").split(":") if e and e.split("/")[0] != "ANDROID_SERIAL"]
                             + ["ANDROID_SERIAL"])
    code = subprocess.run(gradle, env=env, stdin=subprocess.DEVNULL).returncode
    try:
        logcat = adb.run("logcat", "-d", serial=serial, timeout=120).stdout
        (job_dir / "logcat.txt").write_bytes(logcat)
        if scenario:
            lines = scenario_lines(logcat.decode("utf-8", "replace"))
            (job_dir / "device-scenario.txt").write_text("".join(ln + "\n" for ln in lines), encoding="utf-8")
            for ln in lines:
                print(ln, flush=True)
        png = adb.run("exec-out", "screencap", "-p", serial=serial, timeout=60).stdout
        if png.startswith(b"\x89PNG"):
            (job_dir / "screenshot.png").write_bytes(png)
    except (OSError, subprocess.SubprocessError) as e:
        say(f"could not collect logcat or the screenshot: {e}")
    return code


# --------------------------------------------------------------------------------------------------- run lane (TLG-89)

def run_host_cmd() -> list[str]:
    """The Windows window helper: SKATE_BUILDER_RUN_HOST (tests), else PowerShell running run-host.ps1."""
    raw = os.environ.get("SKATE_BUILDER_RUN_HOST")
    if raw:
        return shlex.split(raw)
    script = windows_path(str(Path(__file__).resolve().with_name("run-host.ps1")))
    return ["powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script]


def run_host(*args: str, timeout: float = 60) -> str:
    """Runs one helper verb and returns its stdout; raises RuntimeError when it fails."""
    try:
        r = subprocess.run(run_host_cmd() + list(args), capture_output=True, timeout=timeout, stdin=subprocess.DEVNULL)
    except (OSError, subprocess.SubprocessError) as e:
        raise RuntimeError(str(e)) from e
    if r.returncode != 0:
        raise RuntimeError(r.stderr.decode("utf-8", "replace").strip()[:500] or f"exit {r.returncode}")
    return r.stdout.decode("utf-8", "replace")


def run_job_args(job_id: str) -> list[str]:
    """Gradle arguments that put the job's mark on the command line of the app it starts (RUN_SCRIPT_MARK)."""
    script = str(Path(__file__).resolve().with_name(RUN_SCRIPT_MARK))
    return ["-I", script if os.environ.get("SKATE_BUILDER_GRADLE") else windows_path(script),
            f"-Pskate.run.job={job_id}"]


def job_processes(processes: list[dict], job_id: str) -> set[int]:
    """The pids of the app that carries the mark of job [job_id], and of everything it started. [processes]: what
    run-host.ps1 lists. Windows keeps a dead parent's pid on its children and gives that pid out again, so a parent
    younger than its child is another process."""
    known = {p["pid"]: p for p in processes}

    def owned(proc: dict) -> bool:
        seen = set()
        while proc["pid"] not in seen:
            if proc.get("job") == job_id:
                return True
            seen.add(proc["pid"])
            parent = known.get(proc["parent"])
            if not parent or parent["started"] > proc["started"]:
                return False
            proc = parent
        return False
    return {p["pid"] for p in processes if owned(p)}


def app_windows(job_id: str) -> list[dict]:
    """The visible GLFW windows of the job's own app: [{hwnd, pid, title}]. Another session's are never in it."""
    host = json.loads(run_host("list"))
    own = job_processes(host["processes"], job_id)
    return [w for w in host["windows"] if w["pid"] in own]


def stop_run_app(job_dir: Path) -> None:
    """Stops the app a run session started (a cancelled, timed-out or recovered job), its window open or not."""
    try:
        own = job_processes(json.loads(run_host("list"))["processes"], job_dir.name)
        if own:
            run_host("kill", ",".join(str(pid) for pid in sorted(own)))
    except (RuntimeError, ValueError, KeyError):
        pass


def write_mjpeg_avi(path: Path, frames: list[tuple[bytes, int, int]], fps: float) -> None:
    """An MJPEG AVI (RIFF, one video stream, idx1 index) from JPEG frames [(data, width, height)]: no encoder needed on
    the host, and Windows' own players open it."""
    import struct
    w, h = frames[0][1], frames[0][2]
    rate = max(1, round(fps))
    biggest = max(len(f[0]) for f in frames)

    def chunk(fourcc: bytes, data: bytes) -> bytes:
        return fourcc + struct.pack("<I", len(data)) + data + (b"\0" if len(data) % 2 else b"")

    def lst(kind: bytes, data: bytes) -> bytes:
        return b"LIST" + struct.pack("<I", len(data) + 4) + kind + data

    avih = struct.pack("<10I4I", 1_000_000 // rate, biggest * rate, 0, 0x10, len(frames), 0, 1, biggest, w, h, 0, 0, 0, 0)
    strh = b"vids" + b"MJPG" + struct.pack("<IHHIIIIIIiI4h", 0, 0, 0, 0, 1, rate, 0, len(frames), biggest, -1, 0,
                                           0, 0, w, h)
    strf = struct.pack("<IiiHH4sIiiII", 40, w, h, 1, 24, b"MJPG", w * h * 3, 0, 0, 0, 0)
    hdrl = lst(b"hdrl", chunk(b"avih", avih) + lst(b"strl", chunk(b"strh", strh) + chunk(b"strf", strf)))
    movi, index, offset = [], [], 4  # idx1 offsets count from the 'movi' fourcc
    for data, _, _ in frames:
        c = chunk(b"00dc", data)
        index.append(b"00dc" + struct.pack("<III", 0x10, offset, len(data)))
        movi.append(c)
        offset += len(c)
    body = b"AVI " + hdrl + lst(b"movi", b"".join(movi)) + chunk(b"idx1", b"".join(index))
    path.write_bytes(b"RIFF" + struct.pack("<I", len(body)) + body)


def _png_filter(kind: int, cur: bytes, prev: bytes, bpp: int) -> bytes:
    """One scanline encoded with PNG filter [kind] (0 none, 1 sub, 2 up, 3 average, 4 Paeth)."""
    out = bytearray(len(cur))
    for i, x in enumerate(cur):
        a = cur[i - bpp] if i >= bpp else 0
        b = prev[i]
        c = prev[i - bpp] if i >= bpp else 0
        if kind == 1:
            x -= a
        elif kind == 2:
            x -= b
        elif kind == 3:
            x -= (a + b) // 2
        elif kind == 4:
            p = a + b - c
            pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
            x -= a if pa <= pb and pa <= pc else b if pb <= pc else c
        out[i] = x & 0xFF
    return bytes(out)


def png_is_black(data: bytes) -> bool | None:
    """Whether a PNG shows nothing: every pixel's RGB is 0 (TLG-96: a GDI capture of an OpenGL window, or of a
    desktop whose display is off, is all black). None when it is not an 8-bit, non-interlaced RGB/RGBA PNG.

    Each filtered row is compared with the encodings of a black row (opaque or transparent) given the row above,
    so a black capture costs bytes comparisons, not a pixel-by-pixel decode."""
    import struct
    import zlib
    if not data.startswith(b"\x89PNG\r\n\x1a\n"):
        return None
    pos, idat, ihdr = 8, [], None
    try:
        while pos + 8 <= len(data):
            n, kind = struct.unpack(">I4s", data[pos:pos + 8])
            body = data[pos + 8:pos + 8 + n]
            if kind == b"IHDR":
                ihdr = struct.unpack(">IIBBBBB", body)
            elif kind == b"IDAT":
                idat.append(body)
            elif kind == b"IEND":
                break
            pos += 12 + n
        if not ihdr:
            return None
        width, height, depth, color, _, _, interlace = ihdr
        if depth != 8 or interlace or color not in (2, 6):
            return None
        raw = zlib.decompress(b"".join(idat))
    except (struct.error, zlib.error):
        return None
    bpp = 3 if color == 2 else 4
    stride = width * bpp
    if len(raw) < height * (stride + 1):
        return None
    blacks = [bytes(stride)] if bpp == 3 else [bytes(stride), b"\0\0\0\xff" * width]
    encoded: dict = {}  # (row above, row) -> {filter: encoded bytes}
    prevs = [bytes(stride)]  # the black rows the row above may be (the first row's 'above' is all zero)
    for y in range(height):
        start = y * (stride + 1)
        kind, line = raw[start], raw[start + 1:start + 1 + stride]
        if kind > 4:
            return None
        nxt = []
        for prev in prevs:
            for cur in blacks:
                enc = encoded.setdefault((prev, cur), {})
                if kind not in enc:
                    enc[kind] = _png_filter(kind, cur, prev, bpp)
                if line == enc[kind] and cur not in nxt:
                    nxt.append(cur)
        if not nxt:
            return False
        prevs = nxt
    return True


def black_shots(job_dir: Path, shots: list) -> list[str]:
    """The screenshot files of a run report that are all black."""
    out = []
    for s in shots:
        f = job_dir / s.get("file", "")
        if f.is_file() and png_is_black(f.read_bytes()):
            out.append(s["file"])
    return out


def describe_window(win: dict) -> str:
    size = f"{win['width']}x{win['height']}, " if win.get("width") else ""
    text = f"'{win.get('title', '')}' ({size}pid {win.get('pid', '?')})"
    if win.get("gone_at") is not None:
        return text + f"; it closed by itself after {win['gone_at']} s, before the session ended"
    how = {"wm_close": "closed", "killed": "did not close within 15 s and was killed"}.get(win.get("closed"), "closed")
    return text + f", {win.get('seconds', 0)} s, {how}"


def run_outputs(job_dir: Path) -> dict:
    """What a run job leaves for the agent: the window report, the screenshots and the video."""
    win = read_json(job_dir / "run.json")
    if not win:
        return {}
    out: dict = {"window": {k: v for k, v in win.items() if k != "shots"}}
    out["screenshots"] = [str(job_dir / s["file"]) for s in win.get("shots", []) if (job_dir / s["file"]).is_file()]
    out["black_screenshots"] = [str(job_dir / f) for f in win.get("black") or []]
    if (job_dir / "video.avi").is_file():
        out["video"] = str(job_dir / "video.avi")
    return out


def run_session(job_dir: Path, spec: dict, gradle: list[str], say=None, gate: str = "") -> int:
    """Run lane step (TLG-89): starts the app through Gradle, waits for the GLFW window of its own process, captures it
    for spec["seconds"], closes it and waits for Gradle. 0 when the window stayed up for the whole session. With a
    [gate] (TLG-165) Gradle builds everything, then waits; the app starts once the builder grants the screen."""
    say = say or (lambda m: print(f"{RUN_TAG} {m}", flush=True))
    job_id = job_dir.name
    try:
        app_windows(job_id)
    except (RuntimeError, ValueError, KeyError) as e:
        say(f"window helper failed: {e}")
        return EXIT_FAILED
    prepare_run_user_data(job_dir, spec)
    try:
        prepare_run_automation(job_dir, spec)
    except (OSError, ValueError) as e:
        say(f"cannot prepare the script or input: {e}")
        write_json(job_dir / "run.json", {"error": f"cannot prepare the script or input: {e}"})
        return EXIT_FAILED
    proc = subprocess.Popen(gradle + run_job_args(job_id), stdin=subprocess.DEVNULL, env=run_capture_env(job_dir, spec))
    deadline = time.time() + env_float("SKATE_BUILDER_RUN_STARTUP_S", 900)
    poll = env_float("SKATE_BUILDER_RUN_POLL", 2.0)
    if gate and await_grant(gate, proc, ready_by=deadline):
        deadline = time.time() + env_float("SKATE_BUILDER_RUN_STARTUP_S", 900)
        gate_file(gate, "go").touch()
    elif gate and proc.poll() is None:
        gate_file(gate, "cancelled").touch()
        say("no turn on the screen: Gradle did not finish building within the startup limit, or the job was stopped")
        write_json(job_dir / "run.json", {"error": "the app never started (see the log)"})
        return finish_gradle(proc, EXIT_FAILED)
    win = None
    while win is None:
        if proc.poll() is not None:
            say(f"the app exited (code {proc.returncode}) before its window opened")
            write_json(job_dir / "run.json", {"error": f"no window: the app exited with code {proc.returncode} "
                                                       "before it opened one (see the log)"})
            return proc.returncode or EXIT_FAILED
        if time.time() > deadline:
            say("no window within the startup limit")
            write_json(job_dir / "run.json", {"error": "no window within SKATE_BUILDER_RUN_STARTUP_S"})
            stop_run_app(job_dir)
            return finish_gradle(proc, EXIT_FAILED)
        try:
            new = app_windows(job_id)
        except (RuntimeError, ValueError, KeyError) as e:
            say(f"window helper failed: {e}")
            stop_run_app(job_dir)
            return finish_gradle(proc, EXIT_FAILED)
        if new:
            win = new[0]
        else:
            time.sleep(poll)
    write_json(job_dir / "app.json", win)
    say(f"window '{win.get('title', '')}' (pid {win.get('pid')}) is up: running for {spec['seconds']} s")
    try:
        report = window_session(job_dir, spec, win, poll, say)
    except (RuntimeError, ValueError) as e:
        say(f"window helper failed: {e}")
        stop_run_app(job_dir)
        return finish_gradle(proc, EXIT_FAILED)
    finish_gradle(proc, EXIT_OK)  # the app writes its last shot as it closes: wait for it before reading the files
    if gate:
        gate_file(gate, "released").touch()  # the window is gone: the next job need not wait for the checks below
    report.update(collect_run_capture(job_dir, spec))
    report["target"] = spec.get("target")
    shots = report["shots"]
    report["black"] = black_shots(job_dir, shots)
    if spec.get("script"):
        report["script"] = script_report(read_text(job_dir / "log.txt"))
    files = read_json(job_dir / RUN_FILES_INFO)
    if files:
        report["files"] = files["dir"]
    if spec.get("input"):
        report["input"] = read_json(job_dir / RUN_INPUT_INFO) or {}
    if spec.get("editor_input"):
        report["input_timeline"] = input_timeline_report(read_text(job_dir / "log.txt"))
    write_json(job_dir / "run.json", report)
    say(describe_window(report))
    if report.get("script"):
        say(f"script: {report['script']['status']}")
    if report.get("input_timeline"):
        say(f"input timeline: {report['input_timeline']['status']}")
    if report["missing"]:
        say(f"the app wrote no screenshot at {', '.join(f'{t:g}' for t in report['missing'])} s "
            "(see the [run-capture] lines in the log)")
    if report["black"]:
        say(f"all-black screenshots: {', '.join(report['black'])}")
    # No screenshot, or only black ones: the run proves nothing.
    blank = not shots or len(report["black"]) == len(shots)
    script_ok = not report.get("script") or report["script"]["status"].startswith("done")
    input_ok = not report.get("input_timeline") or report["input_timeline"]["status"].startswith("playing")
    return EXIT_OK if report.get("gone_at") is None and not blank and script_ok and input_ok else EXIT_FAILED


def window_session(job_dir: Path, spec: dict, win: dict, poll: float, say) -> dict:
    """Keeps the window [win] for spec["seconds"], closes it and returns the helper's report. A UI script that failed, or
    that the editor could not read, ends the session SKATE_BUILDER_RUN_FAILED_S (3) s later: nothing more will happen in
    that window, and others wait for the screen (TLG-193)."""
    hwnd, pid = str(win["hwnd"]), str(win["pid"])
    with ThreadPoolExecutor(1) as pool:
        session = pool.submit(run_host, "session", hwnd, f"{spec['seconds']:g}", pid, timeout=spec["seconds"] + 120)
        early: dict = {}
        while spec.get("script") and not wait_futures([session], timeout=poll).done:
            status = script_report(read_text(job_dir / "log.txt"))["status"]
            if not status.startswith(("failed", "not run")):
                continue
            if not wait_futures([session], timeout=env_float("SKATE_BUILDER_RUN_FAILED_S", 3)).done:
                say(f"script: {status}: closing the window before its {spec['seconds']:g} s are over")
                early = json.loads(run_host("session", hwnd, "0", pid))
            break
        report = json.loads(session.result())
    if early:  # the first helper saw the window go, by the second one's hand
        report.update(gone_at=None, closed=early["closed"])
    return report


RUN_SCRIPT = "script.jsonl"
RUN_FILES_MARK = "{job}"  # EditorScript.JOB: the job's folder for files, in a script's typed text
RUN_AUTOMATION = "automation.json"
RUN_INPUT_INFO = "input.json"
RUN_FILES_INFO = "files.json"
RUN_EDITOR_INPUT = "input.jsonl"
LAUNCH_TAG = "[editor-launch]"  # EditorLaunch.LOG_TAG (EDT-206)
SCRIPT_TAG = "[editor-script]"  # UiScriptRunner.LOG_TAG (EDT-205)
SCRIPT_LINES_MAX = 60


def run_files_root() -> Path | None:
    """Where the {job} folders are: SKATE_BUILDER_RUN_FILES, else %LOCALAPPDATA%\\skate-builder\\run, on the Windows disk
    the editor runs from. None without either: the job's own folder then."""
    forced = os.environ.get("SKATE_BUILDER_RUN_FILES", "").strip()
    if forced:
        return Path(forced)
    local = "" if os.environ.get("SKATE_BUILDER_RUN_HOST") else local_app_data()
    return Path(wsl_path(local + "\\skate-builder\\run")) if local else None


def run_files_dir(job_dir: Path) -> Path:
    """What {job} stands for in a UI script: a folder of the job for the projects and exports it creates. The job's own
    folder is on the WSL share, where that takes minutes (TLG-193). Folders of jobs older than a day go."""
    root = run_files_root()
    if not root:
        return job_dir
    for old in root.iterdir() if root.is_dir() else ():
        try:
            if time.time() - old.stat().st_mtime > RESULT_TTL_S:
                shutil.rmtree(old, ignore_errors=True)
        except OSError:
            pass
    return root / job_dir.name


def prepare_run_automation(job_dir: Path, spec: dict) -> None:
    """Copies --script into the job (the run plays the copy, whatever happens to the worktree's file), with the job's
    folder for files (run_files_dir) in the place of {job}, and writes the
    game's automation file for --input: project.play's format (GameAutomationConfig), version 1."""
    job_dir.mkdir(parents=True, exist_ok=True)
    if spec.get("script"):
        text = Path(spec["script"]).read_bytes().decode("utf-8", "surrogateescape")
        if RUN_FILES_MARK in text:
            files = run_files_dir(job_dir)
            files.mkdir(parents=True, exist_ok=True)
            write_json(job_dir / RUN_FILES_INFO, {"dir": str(files)})
            typed = str(files) if os.environ.get("SKATE_BUILDER_RUN_HOST") else windows_path(str(files))
            text = text.replace(RUN_FILES_MARK, json.dumps(typed)[1:-1])
        (job_dir / RUN_SCRIPT).write_bytes(text.encode("utf-8", "surrogateescape"))
    if spec.get("editor_input"):
        shutil.copyfile(spec["editor_input"], job_dir / RUN_EDITOR_INPUT)
    if spec.get("input"):
        events = read_timeline(Path(spec["input"]))
        fake = bool(os.environ.get("SKATE_BUILDER_RUN_HOST"))
        win = (lambda p: str(p)) if fake else (lambda p: windows_path(str(p)))
        log, frames = job_dir / "game-log.txt", job_dir / "frame-times.txt"
        # The run lane closes the window after --seconds; the game's own close is only a backstop.
        write_json(job_dir / RUN_AUTOMATION, {"version": 1, "seconds": spec.get("seconds", RUN_SECONDS) + 60,
                                              "window": "visible", "input": events,
                                              "logFile": win(log), "frameTimesFile": win(frames)})
        write_json(job_dir / RUN_INPUT_INFO, {"events": len(events), "source": spec["input"],
                                              "automation": str(job_dir / RUN_AUTOMATION), "log": str(log)})


def read_text(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return ""


def script_report(log_text: str) -> dict:
    """The editor's [editor-script] lines of the last attempt and how the script ended: `done N/M`, `failed at N/M`,
    `not run: <why>` (it could not be read), or `did not finish` (the session ended first)."""
    last = log_text.rsplit("\n=== attempt ", 1)[-1]
    lines = [ln.split(SCRIPT_TAG, 1)[1].strip() for ln in last.splitlines() if SCRIPT_TAG in ln]
    status = "did not finish before the window closed (raise --seconds?)" if lines else \
        "no [editor-script] line in the log (did the editor read SKATE_EDITOR_SCRIPT?)"
    for ln in lines:
        if re.match(r"(done|failed at) \d+/\d+", ln):
            status = ln
        elif ln.startswith("script not run"):
            status = ln.removeprefix("script ")
    if len(lines) > SCRIPT_LINES_MAX:
        lines = lines[:SCRIPT_LINES_MAX // 2] + [f"... {len(lines) - SCRIPT_LINES_MAX + 1} more ..."] + \
            lines[-(SCRIPT_LINES_MAX // 2 - 1):]
    return {"status": status, "lines": lines}


def input_timeline_report(log_text: str) -> dict:
    """The editor's [editor-launch] input timeline lines of the last attempt (EDT-206) and how the timeline ended:
    `playing (N events)` once Play started it, `not played: <why>` (it could not be read), or why it never played."""
    last = log_text.rsplit("\n=== attempt ", 1)[-1]
    lines = [ln.split(LAUNCH_TAG, 1)[1].strip() for ln in last.splitlines() if LAUNCH_TAG in ln]
    lines = [ln for ln in lines if "input timeline" in ln]
    status = "no [editor-launch] input timeline line in the log (did the editor read SKATE_EDITOR_INPUT?)"
    for ln in lines:
        if ln.startswith("input timeline playing"):
            status = ln.removeprefix("input timeline ")
        elif ln.startswith("input timeline not played"):
            status = ln.removeprefix("input timeline ")
        elif ln.startswith("input timeline:") and not status.startswith(("playing", "not played")):
            status = "read, but Play never started before the window closed (add --play, or raise --seconds)"
    return {"status": status, "lines": lines}


RUN_USER_DATA = "userdata"
# What a run editor session takes from the human's user-data folder: the settings (last project, preferences), never
# the layout (imgui.*): a layout saved while only the project wizard was open hides every panel (TLG-100).
RUN_USER_DATA_COPY = ("editor.config",)


def editor_user_data() -> Path | None:
    """The human's editor user-data folder (EditorPaths: %APPDATA%\\Skate), a WSL path: SKATE_BUILDER_EDITOR_USER_DATA,
    else asked from Windows; None when unknown, and under a test's fake window helper."""
    forced = os.environ.get("SKATE_BUILDER_EDITOR_USER_DATA")
    if forced is not None:
        return Path(forced) if forced.strip() else None
    if os.environ.get("SKATE_BUILDER_RUN_HOST"):
        return None
    try:
        appdata = subprocess.run(["cmd.exe", "/c", "echo %APPDATA%"], capture_output=True, text=True,
                                 timeout=20).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        return None
    return Path(wsl_path(appdata + "\\Skate")) if appdata and "%" not in appdata else None


def prepare_run_user_data(job_dir: Path, spec: dict, source=editor_user_data) -> Path | None:
    """A run editor session's own user-data folder, <job>/userdata, holding a copy of the human's settings: the editor
    rewrites its settings and layout as it closes, and an agent's run must not change the human's (TLG-100). Without
    the human's folder the editor starts with defaults (no last project: use --project)."""
    if spec.get("target") != "editor":
        return None
    folder = job_dir / RUN_USER_DATA
    folder.mkdir(parents=True, exist_ok=True)
    src = source()
    for name in RUN_USER_DATA_COPY if src else ():
        try:
            if (src / name).is_file():
                shutil.copy2(src / name, folder / name)
        except OSError:
            pass
    return folder


def run_capture_env(job_dir: Path, spec: dict, base: dict | None = None) -> dict:
    """The app's environment for a run session: REN-103's RunCapture writes shot-<t>s.png at each --shot (seconds after
    its window shows) and, with --video, frames/frame-<ms>.jpg into the job directory, read from the back buffer
    before present. A capture from outside the app (PrintWindow, the screen) sees a black GL window on this host."""
    env = dict(os.environ if base is None else base)
    # A Windows path for the Windows app, except under a test's fake helper (the fake app runs here).
    fake = bool(os.environ.get("SKATE_BUILDER_RUN_HOST"))
    extra = {"SKATE_RUN_CAPTURE_DIR": str(job_dir) if fake else windows_path(str(job_dir)),
             "SKATE_RUN_CAPTURE_SHOTS": ",".join(f"{t:g}" for t in spec.get("shots", [])),
             "SKATE_RUN_CAPTURE_FPS": str(RUN_VIDEO_FPS if spec.get("video") else 0)}
    # TLG-100: the editor's launch project, scene and Play (EDT reads them; set only when the request has them).
    if spec.get("project"):
        extra["SKATE_EDITOR_PROJECT"] = spec["project"] if fake else windows_path(spec["project"])
    if spec.get("scene"):
        extra["SKATE_EDITOR_SCENE"] = spec["scene"]
    if spec.get("play"):
        extra["SKATE_EDITOR_PLAY"] = "1"
    # TLG-132 / TLG-130 / TLG-135: the job's copies, written by prepare_run_automation.
    if spec.get("script") and (job_dir / RUN_SCRIPT).is_file():
        extra["SKATE_EDITOR_SCRIPT"] = str(job_dir / RUN_SCRIPT) if fake else windows_path(str(job_dir / RUN_SCRIPT))
    if spec.get("input") and (job_dir / RUN_AUTOMATION).is_file():
        auto = job_dir / RUN_AUTOMATION
        extra["SKATE_PLAY_AUTOMATION"] = str(auto) if fake else windows_path(str(auto))
    if spec.get("editor_input") and (job_dir / RUN_EDITOR_INPUT).is_file():
        copy = job_dir / RUN_EDITOR_INPUT
        extra["SKATE_EDITOR_INPUT"] = str(copy) if fake else windows_path(str(copy))
    # TLG-100: the editor keeps its settings and layout in a folder of the job, not the human's (EditorPaths reads the
    # skate.userDataDir property; Gradle passes the variable on to the :run JVM).
    user_data = job_dir / RUN_USER_DATA
    if spec.get("target") == "editor" and user_data.is_dir():
        prop = f"-Dskate.userDataDir={user_data if fake else windows_path(str(user_data))}"
        extra["JAVA_TOOL_OPTIONS"] = " ".join(o for o in (env.get("JAVA_TOOL_OPTIONS", "").strip(), prop) if o)
    env.update(extra)
    shared = [e for e in env.get("WSLENV", "").split(":") if e and e.split("/")[0] not in extra]
    env["WSLENV"] = ":".join(shared + sorted(extra))
    return env


def png_size(data: bytes) -> tuple[int, int] | None:
    if data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR" or len(data) < 24:
        return None
    return int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big")


def jpeg_size(data: bytes) -> tuple[int, int] | None:
    """(width, height) from a JPEG's start-of-frame marker; None when there is none."""
    i = 2
    while i + 9 <= len(data) and data[i] == 0xFF:
        marker = data[i + 1]
        if marker in (0xD8, 0x01) or 0xD0 <= marker <= 0xD7:
            i += 2
            continue
        length = int.from_bytes(data[i + 2:i + 4], "big")
        if 0xC0 <= marker <= 0xCF and marker not in (0xC4, 0xC8, 0xCC):
            return int.from_bytes(data[i + 7:i + 9], "big"), int.from_bytes(data[i + 5:i + 7], "big")
        i += 2 + length
    return None


def collect_run_capture(job_dir: Path, spec: dict) -> dict:
    """What the app's RunCapture left in the job directory: the shots it wrote (and the ones it did not), and its JPEG
    frames packed into video.avi (the frames are deleted)."""
    shots, missing, size = [], [], None
    for t in spec.get("shots", []):
        f = job_dir / f"shot-{t:g}s.png"
        if f.is_file():
            shots.append({"file": f.name, "at": t})
            size = size or png_size(f.read_bytes())
        else:
            missing.append(t)
    timed = {f"shot-{t:g}s.png" for t in spec.get("shots", [])}
    named = [f for f in job_dir.glob("shot-*.png") if f.name not in timed]
    shots += [{"file": f.name} for f in sorted(named, key=lambda f: (f.stat().st_mtime, f.name))]
    frame_dir = job_dir / "frames"
    files = sorted(frame_dir.glob("frame-*.jpg")) if frame_dir.is_dir() else []
    data = []
    for f in files:
        b = f.read_bytes()
        wh = jpeg_size(b)
        if wh:
            data.append((b, *wh, int(f.stem.split("-")[1])))
    if data:
        data = [d for d in data if d[1:3] == data[0][1:3]]  # an AVI has one frame size: drop frames of a resized window
        span = (data[-1][3] - data[0][3]) / 1000
        write_mjpeg_avi(job_dir / "video.avi", [d[:3] for d in data], (len(data) - 1) / span if span > 0 else RUN_VIDEO_FPS)
        size = size or data[0][1:3]
    for f in files:
        f.unlink(missing_ok=True)
    try:
        frame_dir.rmdir()
    except OSError:
        pass
    w, h = size or (0, 0)
    return {"shots": shots, "missing": missing, "frames": len(data), "width": w, "height": h}


# ---------------------------------------------------------------------------------------------------------------- dist

def dist_root() -> Path:
    """Where `build.sh dist` installs (TLG-109): SKATE_BUILDER_DIST, else %LOCALAPPDATA%\\skate-builder\\dist (the
    Windows disk the engine runs from), else <spool>/dist."""
    forced = os.environ.get("SKATE_BUILDER_DIST", "").strip()
    if forced:
        return Path(forced)
    local = local_app_data()
    return Path(wsl_path(local + "\\skate-builder\\dist")) if local else spool() / "dist"


def dist_dir(worktree: Path) -> Path:
    """One folder per worktree, named after it: a run from another worktree never replaces this one's install."""
    return dist_root() / (re.sub(r"[^A-Za-z0-9._-]", "_", worktree.name) or "worktree")


def install_dist(worktree: Path, dest: Path) -> None:
    """Replaces [dest] with the worktree's fresh installDist folder plus the game jars. The install is moved (one
    rename on the same disk; installDist rebuilds it next time), copied only across disks. [dest] is swapped out only
    once the new copy is complete, and stays as it was when it cannot be moved (a running launcher holds it open)."""
    src = worktree / DIST_INSTALL
    if not (src / "bin").is_dir() or not (src / "lib").is_dir():
        raise OSError(f"installDist left no {DIST_INSTALL}/bin and lib")
    dest.parent.mkdir(parents=True, exist_ok=True)
    for leftover in dest.parent.glob(f".{dest.name}.*-*"):  # an earlier job stopped mid-swap
        shutil.rmtree(leftover, ignore_errors=True)
    staging = dest.with_name(f".{dest.name}.new-{os.getpid()}")
    old = dest.with_name(f".{dest.name}.old-{os.getpid()}")
    try:
        os.rename(src, staging)
    except OSError:
        shutil.copytree(src, staging, symlinks=True)
    for jar in sorted(worktree.glob(DIST_GAME_JARS)):
        shutil.copy2(jar, staging / "lib" / jar.name)
    if dest.exists():
        try:
            os.rename(dest, old)
        except OSError as e:
            shutil.rmtree(staging, ignore_errors=True)
            raise OSError(f"cannot replace {dest} ({e.strerror or e}): a skate or skate-mcp started from it may still "
                          "run; stop it and run build.sh dist again") from e
    os.rename(staging, dest)
    shutil.rmtree(old, ignore_errors=True)


def install_holders(dest: Path) -> list[dict]:
    """The Windows JVMs that run from the install at [dest], [{pid, started, command}]: they hold its jars open, so it
    cannot be replaced (TLG-199). Empty when Windows cannot be asked: the swap itself still refuses a held folder."""
    if os.environ.get("SKATE_BUILDER_GRADLE") or not dest.exists():
        return []
    path = (windows_path(str(dest)) + "\\").replace("'", "''")
    ps = ("[Console]::OutputEncoding = [Text.Encoding]::UTF8; "
          "$own = @(Get-CimInstance Win32_Process -Filter \"name='java.exe' or name='javaw.exe'\" | "
          "? { $_.CommandLine -and $_.CommandLine.IndexOf('" + path + "', [StringComparison]::OrdinalIgnoreCase) -ge 0 } | "
          "% { @{ pid = [int64]$_.ProcessId; started = $_.CreationDate.ToString('yyyy-MM-dd HH:mm:ss'); command = $_.CommandLine } }); "
          "ConvertTo-Json -Compress -InputObject $own")
    try:
        r = subprocess.run(["powershell.exe", "-NoProfile", "-NonInteractive", "-Command", ps], capture_output=True,
                           text=True, errors="replace", stdin=subprocess.DEVNULL, timeout=60)
        found = json.loads(r.stdout.strip() or "[]")
    except (OSError, subprocess.SubprocessError, ValueError):
        return []
    return found if isinstance(found, list) else []


def holders_text(dest: Path, holders: list[dict]) -> str:
    """Why `build.sh dist` did not build: each program that runs from [dest], without its long class path."""
    lines = [f"  PID {h['pid']}, started {h['started']}: "
             + re.sub(r'\s+-classpath\s+("[^"]*"|\S+)', "", h["command"]) for h in holders]
    return "\n".join([f"{dest} is in use, nothing was built. Still running from it:", *lines,
                      "Wait for it, or stop it by its PID if it is yours, then run build.sh dist again"])


def dist_kit(lib: Path) -> list[str]:
    """The AI kit's files (paths under templates/ai/) in the install's engine jars."""
    files: set[str] = set()
    for jar in sorted(lib.glob("skate*.jar")):
        try:
            with zipfile.ZipFile(jar) as z:
                files.update(n[len(DIST_KIT):] for n in z.namelist() if n.startswith(DIST_KIT) and not n.endswith("/"))
        except (OSError, zipfile.BadZipFile):
            continue
    return sorted(files)


def dist_launcher_file(dest: Path, name: str) -> Path:
    """The launcher dist_launcher runs: bin/<name>.bat on Windows, bin/<name> with SKATE_BUILDER_DIST_SHELL."""
    return dest / "bin" / (name if os.environ.get("SKATE_BUILDER_DIST_SHELL") else f"{name}.bat")


def dist_launcher(dest: Path, name: str) -> list[str]:
    """The command that runs an installed launcher: bin\\<name>.bat through cmd.exe (the engine is Windows-only)."""
    shell = os.environ.get("SKATE_BUILDER_DIST_SHELL")
    if shell:
        return shlex.split(shell) + [str(dist_launcher_file(dest, name))]
    return ["cmd.exe", "/c", windows_path(str(dist_launcher_file(dest, name)))]


def kill_windows_java(path: str) -> None:
    """Stops the Windows JVMs whose command line names [path]. Killing cmd.exe from WSL leaves its java.exe running,
    and a JVM started from an install holds its jars open (the next dist could not replace it)."""
    custom = os.environ.get("SKATE_BUILDER_KILL")
    if custom:
        subprocess.run([*shlex.split(custom), path], capture_output=True)
        return
    if os.environ.get("SKATE_BUILDER_GRADLE"):
        return
    like = windows_path(path).replace("'", "''")
    ps = ("Get-CimInstance Win32_Process -Filter \"name='java.exe'\" | ? { $_.CommandLine -like '*" + like + "*' } |"
          " % { Stop-Process -Id $_.ProcessId -Force }")
    subprocess.run(["powershell.exe", "-NoProfile", "-Command", ps], capture_output=True)


def run_launcher(cmd: list[str], dest: Path, limit: float = 0) -> tuple[int, str]:
    limit = limit or env_float("SKATE_BUILDER_DIST_SMOKE_S", 120)
    try:
        r = subprocess.run(cmd, cwd=dest, capture_output=True, text=True, errors="replace", stdin=subprocess.DEVNULL,
                           timeout=limit)
    except subprocess.TimeoutExpired:
        kill_windows_java(str(dest))
        return EXIT_FAILED, f"no answer within {limit:g} s (stopped)"
    except (OSError, subprocess.SubprocessError) as e:
        return EXIT_FAILED, str(e)
    return r.returncode, (r.stdout + r.stderr).strip()


def dist_smoke(dest: Path) -> dict:
    """Runs `skate --version`; a CLI without it exits with an error, so `skate help` then proves that it starts. A
    bin/skate that does not start the CLI is never run: an older distribution's bin/skate opened the editor."""
    try:
        is_cli = DIST_CLI_MAIN in dist_launcher_file(dest, "skate").read_text(errors="replace")
    except OSError:
        is_cli = False
    if not is_cli:
        return {"starts": False, "version": "",
                "start_error": f"bin/skate does not start the CLI ({DIST_CLI_MAIN}); it was not run"}
    skate = dist_launcher(dest, "skate")
    code, out = run_launcher(skate + ["--version"], dest)
    lines = [ln.strip() for ln in out.splitlines() if ln.strip()]
    if code == 0 and lines:
        return {"starts": True, "version": lines[0]}
    code, out = run_launcher(skate + ["help"], dest)
    if code == 0:
        return {"starts": True, "version": ""}
    tail = " | ".join(out.splitlines()[-3:])
    return {"starts": False, "version": "", "start_error": f"skate help failed ({code}): {tail}"}


def create_project(dest: Path, spec: dict) -> dict:
    """skate create with the install at [dest] (TLG-193): {"file": the .skateproject} or {"error": why}."""
    parent = Path(spec["parent"])
    try:
        parent.mkdir(parents=True, exist_ok=True)
        code, out = run_launcher(dist_launcher(dest, "skate") + ["create", spec["name"], "--template", spec["template"], "--dir",
                                                                 launcher_path(spec["parent"])], dest, PROJECT_CREATE_S)
        if code != 0:
            lines = out.splitlines()
            why = [ln for ln in lines if ln.startswith("skate: ")][:1] or lines[-3:]  # the usage may follow the reason
            return {"error": f"skate create failed ({code}): " + " | ".join(why)}
        return {"file": str(project_file(parent, spec["name"]))}
    except (OSError, ValueError) as e:
        return {"error": str(e)}


def dist_install(job_dir: Path, gradle: list[str], worktree: Path | None = None, say=None, create: dict | None = None) -> int:
    """The dist job's command (TLG-109): Gradle's installDist and gameJar, then the install into dist_dir, the smoke
    run and the kit listing, reported in <job dir>/dist.json (and a copy in the install). 0 when skate starts. With
    [create] the fresh install then creates that project (build.sh project)."""
    say = say or (lambda m: print(f"{DIST_TAG} {m}", flush=True))
    wt = worktree or Path.cwd()
    dest = dist_dir(wt)
    holders = install_holders(dest)
    if holders:
        say(holders_text(dest, holders))
        write_json(job_dir / "dist.json", {"error": holders_text(dest, holders)})
        return EXIT_FAILED
    code = subprocess.run(gradle, stdin=subprocess.DEVNULL).returncode
    if code != 0:
        return code
    try:
        install_dist(wt, dest)
    except OSError as e:
        say(f"install failed: {e}")
        write_json(job_dir / "dist.json", {"error": f"install into {dest} failed: {e}"})
        return EXIT_FAILED
    say(f"installed into {dest}")
    report = {"dir": str(dest), "dir_windows": windows_path(str(dest)),
              "skate": windows_path(str(dest / "bin" / "skate.bat")), "skate_wsl": str(dest / "bin" / "skate"),
              "skate_mcp": windows_path(str(dest / "bin" / "skate-mcp.bat")),
              "skate_mcp_wsl": str(dest / "bin" / "skate-mcp"),
              "head": head_of(str(wt)), "installed": time.strftime("%Y-%m-%d %H:%M:%S"),
              "kit": dist_kit(dest / "lib")}
    report.update(dist_smoke(dest))
    say(f"skate --version: {report['version']}" if report["version"] else
        ("skate starts (no --version)" if report["starts"] else f"skate does not start: {report['start_error']}"))
    say(f"AI kit: {len(report['kit'])} files")
    write_json(dest / "dist.json", report)
    if create:
        report["project"] = create_project(dest, create) if report["starts"] else {"error": "skate does not start"}
        say(f"project: {report['project'].get('file') or report['project']['error']}")
    write_json(job_dir / "dist.json", report)
    return EXIT_OK if report["starts"] and not (report.get("project") or {}).get("error") else EXIT_FAILED


# ------------------------------------------------------------------------------------------------------------ scenario

def launcher_path(path: str) -> str:
    """A path as the installed launcher reads it: Windows through cmd.exe, as it is with SKATE_BUILDER_DIST_SHELL."""
    return path if os.environ.get("SKATE_BUILDER_DIST_SHELL") else windows_path(path)


def scenario_commands(spec: dict) -> list[list[str]]:
    """`skate test <project> [<scenario>...] [--windowed] [--update-baselines]` from the dist install. The files are
    relative to the project; a list too long for one cmd.exe line makes several commands (TLG-193)."""
    project = Path(spec["project"])
    groups: list[list[str]] = [[]]
    for name in spec.get("files") or []:
        path = Path(name)
        arg = path.relative_to(project).as_posix() if path.is_relative_to(project) else launcher_path(name)
        if groups[-1] and sum(len(a) + 3 for a in [*groups[-1], arg]) > SCENARIO_ARGS_MAX:
            groups.append([])
        groups[-1].append(arg)
    head = dist_launcher(Path(spec["dist"]), "skate") + ["test", launcher_path(spec["project"])]
    flags = (["--windowed"] if spec.get("windowed") else []) + (["--update-baselines"] if spec.get("update_baselines") else [])
    return [[*head, *files, *flags] for files in groups]


def scenario_output(text: str) -> dict | None:
    """scenario.run's result in skate test's output: the last line that is a JSON object with "scenarios"."""
    for line in reversed(text.splitlines()):
        line = line.strip()
        if not line.startswith("{"):
            continue
        try:
            data = json.loads(line)
        except ValueError:
            continue
        if isinstance(data, dict) and isinstance(data.get("scenarios"), list):
            return data
    return None


def scenario_run(job_dir: Path, spec: dict, worktree: Path | None = None, say=None) -> int:
    """The scenario job's command (TLG-131): skate test from the worktree's dist install, its output in the log, its
    report in <job dir>/scenario.json with the install's commit beside the worktree's. 0 when every scenario passed."""
    say = say or (lambda m: print(f"{SCENARIO_TAG} {m}", flush=True))
    wt = worktree or Path.cwd()
    dest = Path(spec["dist"])
    installed = read_json(dest / "dist.json") or {}
    report: dict = {"project": spec["project"], "dist": str(dest), "dist_head": installed.get("head", ""),
                    "dist_installed": installed.get("installed", ""), "worktree_head": head_of(str(wt)),
                    "gpu": bool(spec.get("gpu")), "rendering": spec.get("rendering") or []}
    try:
        is_cli = DIST_CLI_MAIN in dist_launcher_file(dest, "skate").read_text(errors="replace")
    except OSError:
        is_cli = False
    if not is_cli:
        report["error"] = f"no skate CLI installed at {dest}: run build.sh dist"
        say(report["error"])
        write_json(job_dir / "scenario.json", report)
        return EXIT_FAILED
    started = time.time()
    code = EXIT_OK
    for cmd in scenario_commands(spec):
        say(f"{shlex.join(cmd)} (dist {report['dist_head'][:9] or 'of unknown commit'})")
        lines: list[str] = []
        try:
            proc = subprocess.Popen(cmd, cwd=dest, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                    errors="replace", stdin=subprocess.DEVNULL)
        except OSError as e:
            report["error"] = f"skate did not start: {e}"
            write_json(job_dir / "scenario.json", report)
            return EXIT_FAILED
        with proc.stdout:
            for line in proc.stdout:
                lines.append(line)
                sys.stdout.write(line)
                sys.stdout.flush()
        ended = proc.wait()
        code = code or ended
        data = scenario_output("".join(lines))
        if data is None:
            tail = [ln.rstrip() for ln in lines if ln.strip()][-5:]
            report["error"] = f"skate test exited with {ended} and printed no scenario results" + (
                ": " + " | ".join(tail) if tail else "")
            break
        for key, none in (("passed", 0), ("failed", 0), ("skipped", 0), ("scenarios", []), ("errors", [])):
            report[key] = (report.get(key) or none) + (data.get(key) or none)
    report["exit"] = code
    report["seconds"] = round(time.time() - started, 1)
    write_json(job_dir / "scenario.json", report)
    say(f"exit {code} in {report['seconds']:g} s")
    return EXIT_OK if code == 0 and not report.get("error") else EXIT_FAILED


def format_scenario(rep: dict) -> list[str]:
    """build.sh scenario (TLG-131): totals, one line per scenario, the failed expectations as path:line: message,
    and which commit the dist install was built from."""
    lines = []
    if rep.get("error"):
        lines.append(f"scenario: {rep['error']}")
    if rep.get("scenarios") is not None:
        lines.append(f"scenarios: {rep.get('passed', 0)} passed, {rep.get('failed', 0)} failed, "
                     f"{rep.get('skipped', 0)} skipped in {rep.get('seconds', 0):g} s ({rep['project']})")
        for sc in rep["scenarios"]:
            note = f"  ({sc['note']})" if sc.get("note") else ""
            lines.append(f"  {sc.get('status', '?'):4} {sc.get('mode', '?'):8} {sc.get('path', '?')}{note}")
        for e in rep.get("errors") or []:
            lines.append(f"FAILED {e.get('path')}:{e.get('line')}: {e.get('message')}")
    lines.append("GPU-serial: " + (", ".join(rep["rendering"]) + " render" if rep.get("gpu") else "no (nothing renders)"))
    dist_head, wt_head = rep.get("dist_head", ""), rep.get("worktree_head", "")
    lines.append(f"dist: {rep.get('dist')} (built from {dist_head[:9] or 'an unknown commit'}"
                 + (f" at {rep['dist_installed']}" if rep.get("dist_installed") else "") + ")")
    if dist_head and wt_head and not (dist_head.startswith(wt_head) or wt_head.startswith(dist_head)):
        lines.append(f"WARNING: the dist install is from {dist_head[:9]}, the worktree is at {wt_head[:9]}: run "
                     "build.sh dist to test your latest commits")
    return lines


def finish_gradle(proc: subprocess.Popen, code: int) -> int:
    """Waits for Gradle to end once the app is gone (it ends with the app), stopping it after 120 s."""
    try:
        proc.wait(timeout=env_float("SKATE_BUILDER_RUN_EXIT_S", 120))
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait()
        kill_windows_gradle(os.getcwd())
    return code


USAGE = """usage: tools/herdr/build.sh <verb> [options]
  test    [--module M] [--tests PATTERN]... [--rerun]   unit tests: test in root and each module holding tests
      (engine-runtime, engine-desktop, guards), each pattern sent to the modules whose test sources match it;
      --module M: that module only (root, engine-runtime, engine-desktop, guards, tools:cli, tools:mcp,
      services:online: the online service's included build, TLG-140)
  gpu     [--module M] [--tests PATTERN]... [--rerun]   GPU tests (testGpu, routed the same way, one job at a time)
      --tests is required and names classes (TLG-127, TLG-175): the @GpuTest classes covering your change. Only
      skate-integrator runs a package or the whole testGpu. An agent's tests hold the GPU for 10 minutes at most: then
      the run stops, and the result lists the classes that finished
  gpu     --affected BASE [--list]   (TLG-128, TLG-175) the integrator's per-round check, build.sh gpu --affected master:
      a fixed quick set and the @GpuTest classes changed since the merge base with BASE. Classes with Vulkan tests run
      in a second job with --rhi vulkan (TLG-177). Prints each class with why it was picked; --list prints the selection and runs nothing
  gpu     --comparison                (TLG-186) skate-integrator only: starts the full showcase comparisons on GL ES and
      Vulkan on landing's tree, behind every other job, and returns at once. Once a day at most; nothing waits for them
  compile [--module M]                                                   compileKotlin compileTestKotlin,
      without --module of every project with test sources (tools:cli and tools:mcp too, TLG-179; not services:online)
  clean   [--module M]                                                   clean every JVM module, or only M (after stale classes)
  gamejar [--rerun]                                                      (TLG-173) packs the Windows, Linux and macOS
      game jars and runs the tests tagged gamejar on them (:testGameJar): every service provider is in, each runs a
      .ts script. For a change to the game jar's packing or the engine's runtime dependencies; CI's assemble job runs it
  lint    [--module M] [--baseline]                                      detekt (ktlint rules included) in every
      project but :android (services/online's included build too), or in one with --module (root: the root project
      alone; android: :android on the android lane); fails on a finding its detekt-baseline.xml does not hold.
      A finding marked (revived) is an old one your edit brought back (the baseline is keyed on the code's text): it
      still fails, fix it (TLG-159).
      --baseline runs detektBaseline instead: it rewrites the baselines (a QA decision, never to make your change pass)
  lint    --local [--module M] [--base B] [--all] [FILE]...   (TLG-129) detekt CLI in your shell, outside the queue,
      on the Kotlin files changed since the merge base with B (default master; commits, working tree, untracked), or
      on FILEs, or with --all on every source file of the module(s): the same config, baselines and rules as lint,
      seconds instead of a queued job. Not the DONE gate: run the queued lint before DONE
  lint    --fix [same options]   (TLG-108) --local after an autocorrect pass (ktlint formatting rules, Indentation
      off) that keeps only the corrections on lines changed since the merge base with B; lists the files it changed
      and the corrections it dropped, then the findings left
  guards  [--changed]                                                    (TLG-133) every architecture guard
      (com.pafoid.skate.architecture.*, always rerun: the source-only ones in :guards, the 8 that load classes
      in root); --changed first lists the paths changed since the merge
      base with master (commits, working tree, untracked) and skips the run, exit 0, when all of them are Markdown
      under docs/ or .issues/ files; any other change runs every guard
  check   [--tests PATTERN]... [--rerun]                                            (TLG-164) the one check before the commit and
      DONE: lint --fix here first; findings left end the check there (exit 1, nothing queued). Then one job with the given tests (each pattern sent to the modules whose test
      sources match it, tools:cli, tools:mcp and services:online too), detekt for every module whose Kotlin changed
      since the merge base with master, and the guards when guards --changed would run them. One failure hides
      nothing: failed tests, guard failures and lint findings are listed apart. Run it again after the fix: a part that
      passed runs again only when a file it reads changed since; when none did, it returns at once without a job.
      --rerun runs every part whatever passed before
  land    [--tests PATTERN]...                                           (TLG-187) land.sh's one job for the commit in
      its worktree: compile, the given tests and every guard, on several projects at once; no lint
  full                                                                   test testGpu, runs alone
  android compile|test|assemble|template|device|clean [--tests P]... [--scenario F]  the :android module (AND-1):
      compile, test (JVM, --tests), clean; assemble = debug APK, one at a time;
      template = unsigned release APK copied to build/libs/skate-player.apk, the Android export template;
      device = runs on the emulator (booted if needed), or on --serial S (ANDROID_SERIAL, e.g. a phone); reports its GL ES version, runs the connected tests (--tests a.Class or
      a.Class#method), keeps logcat and a screenshot; one at a time, never beside gpu; with no --tests it runs alone
      (like full, limit 4800 s); --scenario FILE pushes FILE (and the .jsonl it names) and runs DeviceScenarioTest
      on it, the [device-scenario] lines in the result
  run editor|game [--bin GAME.BIN] [--seconds N] [--shot T]... [--video]   a real window session (TLG-89):
      builds and opens the editor (:run) or an exported game (:runGame, --bin required), keeps PNG screenshots at
      T s (default: one at the end) and with --video an MJPEG video in the job directory, then closes the window;
      N s after the window opens (default 15, max 120); one at a time, never beside gpu or android device
  project TEMPLATE [DIR]                                                 (TLG-193) creates a project of that template
      (skate-game, feature-showcase, ...) with this worktree's own build, for run editor and scenario: installs dist,
      then runs its skate create. DIR is the project's folder, a WSL path or relative to the worktree (default
      build/projects/TEMPLATE); it must not exist yet. The skate on the PATH may be older than your branch: a project it
      makes may not open in your editor
  run editor --project DIR [--scene NAME] [--play]                        (TLG-100) open that project (a folder
      with one .skateproject, or the file; a WSL path (/mnt/c/...) or relative to the worktree, never a Windows path)
      instead of the editor's last one, make NAME the active scene, and enter Play, on the default layout; e.g. run
      editor --project build/projects/skate-game --play --seconds 30 after project skate-game
  run editor --script FILE.jsonl                                         (TLG-132) play an EDT-205 UI script once
      the project opens (copied into the job); the result lists its [editor-script] lines and `script: done N/N`,
      and the job fails unless it finished: e.g. run editor --project P --script docs/testing/EDT-205.jsonl
      --seconds 45
      A script with an unknown operation, key or key name, or two shots of one name, is refused before queueing; after a
      failed step the window closes at once instead of at --seconds. A step {"op":"shot","name":"x"} adds shot-x.png to
      the result; {job} in a typed text is a folder of the job on the Windows disk, for projects and exports
  run game --bin GAME.BIN --input TIMELINE                               (TLG-130) the game plays the input
      timeline (JSON array or JSONL of {"t"|"frame", "action", "value"|"press"|"tap"}) from its first frame
  run editor --project DIR --play --input TIMELINE                       (TLG-135) the editor's first Play plays
      the timeline from its first frame (EDT-206); the result shows `input timeline: playing (N events)`, and the
      job fails unless it played: e.g. run editor --project P --play --input docs/testing/EDT-206-jump.jsonl
      --shot 1.5
  dist                                                                    (TLG-109) install the engine from this
      worktree (installDist, gameJar) into one stable folder outside every worktree, replaced on each run
      (%LOCALAPPDATA%\\skate-builder\\dist\\<worktree>); prints the paths of skate and skate-mcp, skate --version and
      the AI kit the install carries
  scenario PROJECT [SCENARIO]... [--windowed] [--update-baselines]       (TLG-131) skate test from this worktree's
      dist install (build.sh dist first), no Gradle: every PROJECT/Scenarios/**/*.scenario.json, or the SCENARIO
      files (relative to the worktree or the project); prints each scenario and the failed expectations as
      path:line: message. Own lane beside the Gradle jobs; GPU-serial only when a scenario renders (expect.images, or
      a windowed one with --windowed); warns when the install is older than the worktree's HEAD
  wait ID | status [ID] | log ID [--failed] | cancel ID | ping
  summary [YYYY-MM-DD]                                                   (TLG-165) the day's jobs, run and wait time
      per lane, the runs repeated on an unchanged tree, and what the checks ran (default: today)
options: --wait-max SECONDS (default 540; exit 75 = still running, call wait ID)
test environment (test, gpu, full): --rhi vulkan|gl (SKATE_RHI), --ci (CI=true)
  --profile (test, gpu): JFR recording of every test JVM into <worktree>/build/jfr/<job id>/; implies --rerun
exit: 0 passed (or "reused": Gradle was up to date and no test ran), 1 failed (your code, or no test ran), 2 refused, 69 builder down, 70 build host failure, 71 (check, landing) every failed test met
      Windows' block of joltjni.dll and nothing else failed: not green, those tests are left to CI, 75 still running"""


def client(argv: list[str], out=print) -> int:
    root = spool()
    if not argv or argv[0] in ("-h", "--help", "help"):
        out(USAGE)
        return EXIT_OK if argv else EXIT_USAGE
    verb, rest = argv[0], argv[1:]
    wait_max = 540.0
    module, tests, rerun, failed_only, positional = "", [], False, False, []
    rhi, ci, profile, serial, baseline = "", False, False, "", False
    affected, list_only, changed, comparison = "", False, False, False
    lint_local, lint_fix, lint_all, lint_base = False, False, False, ""
    run: dict = {}
    scenario: dict = {}
    device_scenario = ""
    i = 0
    while i < len(rest):
        a = rest[i]
        if a in ("--module", "--tests", "--wait-max", "--rhi", "--serial", "--bin", "--seconds", "--shot", "--project",
                 "--scene", "--script", "--input", "--affected", "--base", "--scenario") and i + 1 < len(rest):
            v = rest[i + 1]
            if a == "--scenario":
                device_scenario = v
            elif a == "--affected":
                affected = v
            elif a == "--base":
                lint_base = v
            elif a == "--bin":
                run["bin"] = v
            elif a in ("--project", "--scene", "--script", "--input"):
                run[a[2:]] = v
            elif a in ("--seconds", "--shot"):
                try:
                    t = float(v)
                except ValueError:
                    out(f"refused: {a} takes a number of seconds, not '{v}'")
                    return EXIT_USAGE
                if a == "--seconds":
                    run["seconds"] = t
                else:
                    run.setdefault("shots", []).append(t)
            elif a == "--serial":
                serial = v
            elif a == "--rhi":
                rhi = v
            elif a == "--module":
                module = "root" if v in ("root", ":") else v.lstrip(":")
            elif a == "--tests":
                tests.append(v)
            else:
                try:
                    wait_max = float(v)
                except ValueError:
                    out(f"bad --wait-max {v}")
                    return EXIT_USAGE
            i += 2
            continue
        if a == "--rerun":
            rerun = True
        elif a == "--failed":
            failed_only = True
        elif a == "--ci":
            ci = True
        elif a == "--profile":
            profile = True
        elif a == "--video":
            run["video"] = True
        elif a == "--play":
            run["play"] = True
        elif a in ("--windowed", "--update-baselines"):
            scenario[a[2:].replace("-", "_")] = True
        elif a == "--baseline":
            baseline = True
        elif a == "--list":
            list_only = True
        elif a == "--changed":
            changed = True
        elif a == "--local":
            lint_local = True
        elif a == "--fix":
            lint_fix = True
        elif a == "--comparison":
            comparison = True
        elif a == "--all":
            lint_all = True
        elif a.startswith("-"):
            out(f"refused: '{a}' is not a build.sh option. Agents never pass Gradle flags (--stop, --no-daemon, heap "
                f"settings): the builder sets them.\n{USAGE}")
            return EXIT_USAGE
        else:
            positional.append(a)
        i += 1
    ensure_dirs(root)

    if verb == "ping":
        alive = server_alive(root)
        out("skate-builder is running" if alive else "skate-builder is not running")
        return EXIT_OK if alive else EXIT_DOWN
    if verb == "status":
        job = positional[0] if positional else None
        return print_status(root, job, out, master_sha="" if job else master_code_sha(Path.cwd()))
    if verb == "summary":
        day = positional[0] if positional else time.strftime("%Y-%m-%d")
        if len(positional) > 1 or not re.fullmatch(r"\d{4}-\d\d-\d\d", day):
            out("summary takes one day, YYYY-MM-DD (default: today)")
            return EXIT_USAGE
        return print_summary(root, day, out)
    if verb in ("wait", "log", "cancel"):
        if len(positional) != 1:
            out(f"{verb} takes one job id")
            return EXIT_USAGE
        job_id = positional[0]
        if verb == "wait":
            return wait_for(root, job_id, wait_max, out)
        if verb == "log":
            return print_log(root, job_id, failed_only, out)
        if job_phase(root, job_id) in ("done", "unknown"):
            out(f"{job_id} is not queued or running")
            return EXIT_USAGE
        (root / "cancel" / job_id).touch()
        out(f"cancel requested for {job_id}")
        return EXIT_OK
    android = ""
    if verb == "android":
        if len(positional) != 1:
            out(f"refused: android takes one command ({', '.join(ANDROID_VERBS)}).\n{USAGE}")
            return EXIT_USAGE
        android = positional.pop()
    if (lint_all or lint_base) and not (lint_local or lint_fix):
        out("refused: --all and --base apply to lint --local and lint --fix")
        return EXIT_USAGE
    if lint_local or lint_fix:
        if tests or rerun or rhi or ci or profile or serial or run or affected or list_only or changed:
            out("refused: lint --local and --fix take only --module, --base, --all and file paths")
            return EXIT_USAGE
        return local_lint(verb, module, positional, lint_fix, lint_all, lint_base or "master", baseline, root, out)
    if verb == "run":
        if len(positional) != 1:
            out(f"refused: run takes one target ({' or '.join(RUN_TARGETS)}).\n{USAGE}")
            return EXIT_USAGE
        run["target"] = positional.pop()
    if verb == "scenario":
        if not positional:
            out(f"refused: scenario takes a project folder, then scenario files (default: all of them).\n{USAGE}")
            return EXIT_USAGE
        scenario["project"], scenario["files"] = positional[0], positional[1:]
        positional = []
    create: dict = {}
    if verb == "project":
        if not 1 <= len(positional) <= 2:
            out(f"refused: project takes a template and, if you like, the project's folder.\n{USAGE}")
            return EXIT_USAGE
        create, positional = dict(zip(("template", "dir"), positional)), []
    if positional:
        out(f"refused: unexpected argument '{positional[0]}'. Agents never run raw Gradle tasks: open the editor or a "
            f"game with build.sh run editor|game.\n{USAGE}")
        return EXIT_USAGE

    if (affected or list_only) and verb != "gpu":
        out("refused: --affected and --list apply to gpu only")
        return EXIT_USAGE
    if comparison and (verb != "gpu" or module or tests or rerun or rhi or ci or profile or affected or list_only):
        out("refused: --comparison applies to gpu, without other options")
        return EXIT_USAGE
    if list_only and not affected:
        out("refused: --list prints an --affected selection: build.sh gpu --affected <base> --list")
        return EXIT_USAGE
    if changed and verb != "guards":
        out("refused: --changed applies to guards only")
        return EXIT_USAGE

    top = subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True)
    if top.returncode != 0:
        out("build.sh must run inside the repo or a worktree")
        return EXIT_USAGE
    if comparison:
        return run_comparison(root, Path(top.stdout.strip()), out)
    vulkan: list[str] = []
    if affected:
        if rhi:
            out("refused: --affected picks the backend of each class itself; leave --rhi out")
            return EXIT_USAGE
        # TLG-128: the classes picked for the changes since <base> join any --tests given
        try:
            sel = affected_gpu(Path(top.stdout.strip()), affected)
        except ValueError as e:
            out(f"refused: {e}")
            return EXIT_USAGE
        for line in format_affected(sel):
            out(line)
        if list_only:
            return EXIT_OK
        tests = list(dict.fromkeys(tests + list(sel["classes"])))
        vulkan = [t for t in tests if t in sel["vulkan"]]
        tests = [t for t in tests if t not in vulkan]
    if changed:
        # TLG-133: checked before the request, so a skipped run needs no builder at all
        try:
            run_guards, why = guards_selection(Path(top.stdout.strip()))
        except ValueError as e:
            out(f"refused: {e}")
            return EXIT_USAGE
        out(why)
        if not run_guards:
            return EXIT_OK
    try:
        if verb == "land":
            return queue_request(root, landing_request(Path(top.stdout.strip()), tests), wait_max, out)
        req = build_request(verb, Path(top.stdout.strip()), module, tests, rerun, rhi, ci, profile, android, serial,
                            run, baseline, scenario, device_scenario, create)
        more = [build_request(verb, Path(top.stdout.strip()), module, vulkan, rerun, "vulkan", ci, profile)] if vulkan else []
    except ValueError as e:
        out(f"refused: {e}" + ("" if verb in ("run", "project") else ". Agents never run raw Gradle tasks: open the editor "
                               "or a game with build.sh run editor|game."))
        return EXIT_USAGE
    refusal = policy_refusal(verb, req)
    if refusal:
        out(f"refused: {refusal}")
        return EXIT_USAGE
    for note in policy_notes(verb, req):
        out(note)
    if verb == "check":
        return run_check(root, req, wait_max, out)
    return queue_request(root, req, wait_max, out, more=more)


def queue_request(root: Path, req: dict, wait_max: float, out=print, before=None, more: list[dict] | tuple = (),
                  started=None) -> int:
    """Submits [req], and [more] of the same kind, to the running builder and waits for the results: a failure of any
    of them comes first, then "still running". [before] runs once the builder is known to take
    the request, right before it is queued; when it returns another code than EXIT_OK, nothing is queued.
    With [started], called with the job ids, nothing waits."""
    if not server_alive(root):
        out("skate-builder is not running: report BLOCKED <task>: builder down (skate-lead restarts it with herd.sh)")
        return EXIT_DOWN
    state = read_json(root / "state.json") or {}
    refusal = server_refusal(state, req)
    if refusal:
        out(f"refused: {refusal}")
        return EXIT_USAGE
    drift = server_drift(state, master_code_sha(Path(req["worktree"])))
    if drift:
        out(drift)
    code = before() if before else EXIT_OK
    if code != EXIT_OK:
        return code
    deadline = time.time() + wait_max
    ids = [submit(root, r) for r in (req, *more)]
    for job_id in ids:
        out(f"job {job_id} submitted")
    if started:
        started(ids)
        return EXIT_OK
    codes = [wait_for(root, job_id, deadline - time.time(), out) for job_id in ids]
    return next((c for c in codes if c not in (EXIT_OK, EXIT_RUNNING)), max(codes))


def local_lint(verb: str, module: str, files: list[str], fix: bool, all_files: bool, base: str, baseline: bool,
               root: Path, out=print, gate: str = "", left: list[str] | None = None) -> int:
    """`build.sh lint --local|--fix` (TLG-129, TLG-108): detekt CLI on the changed files, in this shell. [gate]: what
    its last line calls the real gate, when that is not the queued lint. [left] collects the findings left."""
    import lint_local
    if verb != "lint":
        out("refused: --local and --fix apply to lint only")
        return EXIT_USAGE
    if baseline:
        out("refused: --baseline rewrites the baselines through the queue (build.sh lint --baseline); it has no "
            "--local or --fix form")
        return EXIT_USAGE
    if all_files and files:
        out("refused: --all lints every source file of the module(s); name files or --all, not both")
        return EXIT_USAGE
    if module and module not in lint_local.MODULES:
        out(f"refused: unknown module '{module}' (allowed: {', '.join(lint_local.MODULES)})")
        return EXIT_USAGE
    top = subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True)
    if top.returncode != 0:
        out("build.sh must run inside the repo or a worktree")
        return EXIT_USAGE
    worktree = Path(top.stdout.strip())
    changed: list[str] = []
    mb = ""
    scope = "(--all)" if all_files else "(named)"
    if not all_files and not files:
        try:
            mb, changed = lint_local.changed_kotlin(worktree, base)
        except ValueError as e:
            out(f"refused: {e}")
            return EXIT_USAGE
        scope = f"changed since {base} ({mb[:9]})"
    else:
        try:
            mb = lint_local.merge_base(worktree, base)
        except ValueError as e:
            if fix:
                out(f"refused: {e}; --fix corrects only the lines changed since it")
                return EXIT_USAGE
            out(f"lint --local: {e}; revived findings are not marked")
    groups, refusals = lint_local.select_files(worktree, changed, files, module, all_files)
    if refusals:
        for r in refusals:
            out(f"refused: {r}")
        return EXIT_USAGE
    return lint_local.run(worktree, root, groups, fix, scope, LINT_FINDING, out, mb, gate, left)


def take_restart_record() -> dict | None:
    """The re-exec record the previous code left in RESTART_ENV (TLG-134), removed from the environment so Gradle
    and later starts do not inherit it; None on a fresh start or a malformed value."""
    raw = os.environ.pop(RESTART_ENV, None)
    try:
        record = json.loads(raw) if raw else None
    except ValueError:
        return None
    return record if isinstance(record, dict) and isinstance(record.get("from"), str) else None


def serving_line(state: dict) -> str:
    """What `status` says about the code: exec keeps the pid, so this line is how a restart shows (TLG-134)."""
    sha = (state.get("code_sha256") or "")[:12] or "?"
    started = state.get("started")
    since = time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(started)) if started else "?"
    line = f"serving builder.py {sha} since {since}"
    r = state.get("restarted")
    if isinstance(r, dict):
        line += (f" (re-exec #{r.get('count', '?')} in pid {state.get('pid')}, from builder.py "
                 f"{str(r.get('from', ''))[:12] or '?'})")
    return line


def request_restart(root: Path, out=print) -> int:
    """`builder.sh restart` (TLG-126, lead only): asks the running builder to drain and re-exec on the builder.py now
    on disk. Returns at once; the builder restarts when its running jobs end."""
    if not server_alive(root):
        out("skate-builder is not running: start it with tools/herdr/builder.sh serve in the builder tab")
        return EXIT_DOWN
    state = read_json(root / "state.json") or {}
    if "draining" not in state:
        out(f"refused: skate-builder pid {state.get('pid')} predates TLG-126 and would ignore the request: stop it and "
            "start tools/herdr/builder.sh serve in the builder tab between jobs (once; later restarts drain)")
        return EXIT_USAGE
    (root / RESTART_MARKER).write_text(f"{time.time()}\n")
    running, queued = len(state.get("running", [])), len(state.get("queue", []))
    out(f"restart requested: skate-builder pid {state.get('pid')} starts no new job, lets {running} running job(s) "
        f"end, then re-execs on {state.get('code_path') or 'its builder.py'}; {queued} queued job(s) are kept. "
        "`tools/herdr/build.sh status` shows 'restarting' until then; the pid stays the same (exec), so check the "
        f"'serving builder.py <sha> since <time>' line of status (now: {serving_line(state)}).")
    return EXIT_OK


def internal_options(args: list[str], allowed: tuple[str, ...]) -> tuple[dict, list[str]]:
    """The `--name value` pairs of a job command up to `--`, and the Gradle command after it ([] when malformed)."""
    opts: dict = {}
    while len(args) >= 2 and args[0] in allowed:
        opts[args[0]], args = args[1], args[2:]
    return opts, args[1:] if args[:1] == ["--"] else []


def main(argv: list[str]) -> int:
    if argv and argv[0] == "serve":
        return Server(spool()).serve()
    if argv and argv[0] == "restart":
        # Lead only: builder.sh sets the variable, so `build.sh restart` from an agent is refused.
        if os.environ.get("SKATE_BUILDER_ADMIN") != "1":
            print("refused: only skate-lead restarts the builder (tools/herdr/builder.sh restart)")
            return EXIT_USAGE
        return request_restart(spool())
    if argv and argv[0] == "device-run":
        # Internal: the device lane's job command, `device-run <job dir> [--scenario <spec json>]
        # [--gate <prefix> --prepare <gradle json>] -- <gradle command>`.
        opts, gradle = internal_options(argv[2:], ("--scenario", "--gate", "--prepare"))
        if len(argv) < 4 or not gradle:
            print("usage: builder.py device-run <job dir> -- <gradle command>", file=sys.stderr)
            return EXIT_USAGE
        return device_run(Path(argv[1]), gradle, scenario=json.loads(opts.get("--scenario", "null")),
                          gate=opts.get("--gate", ""), prepare=json.loads(opts.get("--prepare", "null")))
    if argv and argv[0] == "dist-install":
        # Internal: the dist job's command, `dist-install <job dir> [--create <spec json>] -- <gradle command...>`, run in
        # the worktree.
        opts, gradle = internal_options(argv[2:], ("--create",))
        if not gradle:
            print("usage: builder.py dist-install <job dir> -- <gradle command>", file=sys.stderr)
            return EXIT_USAGE
        return dist_install(Path(argv[1]), gradle, create=json.loads(opts.get("--create", "null")))
    if argv and argv[0] == "scenario-run":
        # Internal: the scenario lane's job command, `scenario-run <job dir> <spec json>`, run in the worktree.
        if len(argv) != 3:
            print("usage: builder.py scenario-run <job dir> <spec json>", file=sys.stderr)
            return EXIT_USAGE
        return scenario_run(Path(argv[1]), json.loads(argv[2]))
    if argv and argv[0] == "run-session":
        # Internal: the run lane's job command, `run-session <job dir> <spec json> [--gate <prefix>] -- <gradle...>`.
        opts, gradle = internal_options(argv[3:], ("--gate",))
        if not gradle:
            print("usage: builder.py run-session <job dir> <spec json> -- <gradle command>", file=sys.stderr)
            return EXIT_USAGE
        return run_session(Path(argv[1]), json.loads(argv[2]), gradle, gate=opts.get("--gate", ""))
    return client(argv)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
