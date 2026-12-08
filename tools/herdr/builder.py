#!/usr/bin/env python3
"""skate-builder (TLG-33): the herd's build queue.

Every herd agent builds through `tools/herdr/build.sh <verb>` instead of running Gradle itself. Requests are JSON
files in a spool directory; one `builder.sh serve` process (a herdr pane) runs them under a concurrency cap, retries
failures caused by the shared build host, and writes a result file the client prints. Design: docs/design/TLG-33.md.

Stdlib only. Environment:
  SKATE_BUILDER_HOME      spool directory (default ~/.skate-builder)
  SKATE_BUILDER_SLOTS     concurrent unit/gpu jobs (default 3)
  SKATE_BUILDER_GRADLE    Gradle command, split on spaces (default "cmd.exe /c gradlew.bat"); tests use a fake
  SKATE_BUILDER_KILL      command run with the worktree path to kill its Windows Gradle processes (default: PowerShell
                          when the default Gradle command is used, nothing otherwise)
  SKATE_BUILDER_POLL      server loop period in seconds (default 1)
  SKATE_BUILDER_TIMEOUT_<LANE>  wall-clock limit per lane in seconds (UNIT 1800, GPU 1800, FULL 7200)
  SKATE_BUILDER_RETRY_DELAY     seconds before retrying an unreachable daemon (default 30)
  SKATE_BUILDER_REQUESTER override the requester derived from the worktree (tests)
  SKATE_BUILDER_VK_LAYER  1/0: whether the Khronos validation layer is installed on the build host (default: asks the
                          Windows registry on each Vulkan job; tests and manual overrides set it)

Per-request test environment (client options, part of the request key): --rhi vulkan|gl sets SKATE_RHI, --ci sets
CI=true, --profile sets JAVA_TOOL_OPTIONS to a JFR recording. They reach Windows Gradle through WSLENV and the test JVMs
through the daemon's per-build environment.

A Vulkan job (SKATE_RHI=vulkan) on a host without the Khronos validation layer also gets SKATE_VK_VALIDATION=0 (TLG-49):
the Vulkan GPU tests ask for validation by default and fail without the layer. With the layer installed nothing is set,
so validation stays on. The result's "test environment" line shows the variable when it was added.
"""
from __future__ import annotations

import fcntl
import hashlib
import json
import os
import re
import secrets
import shlex
import signal
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path

PROTOCOL = 1
LANES = ("unit", "gpu", "full")
MODULES = {"": "", "tools:cli": ":tools:cli", "tools:mcp": ":tools:mcp"}
RHI_VALUES = {"vulkan": "vulkan", "gl": "opengl", "opengl": "opengl"}
PROFILE_DIR = "build/jfr"
# Where the Vulkan loader finds explicit layers on Windows (LunarG SDK and driver installs register their manifests here).
VK_LAYER_KEYS = (r"HKLM\SOFTWARE\Khronos\Vulkan\ExplicitLayers", r"HKCU\SOFTWARE\Khronos\Vulkan\ExplicitLayers")
VK_VALIDATION_MANIFEST = "vklayer_khronos_validation.json"
HEARTBEAT_STALE_S = 15     # older than this: the builder may be busy; the client checks its pid
HEARTBEAT_DEAD_S = 300     # older than this, or no live pid: the builder is down
HEARTBEAT_PERIOD_S = 2     # the heartbeat thread rewrites state.json this often, whatever tick() is doing
RESULT_TTL_S = 24 * 3600
MAX_ATTEMPTS = 2

EXIT_OK, EXIT_FAILED, EXIT_USAGE, EXIT_DOWN, EXIT_INFRA, EXIT_RUNNING = 0, 1, 2, 69, 70, 75
STATUS_EXIT = {"passed": EXIT_OK, "failed": EXIT_FAILED, "timed_out": EXIT_FAILED, "cancelled": EXIT_FAILED,
               "refused": EXIT_USAGE, "infra_failed": EXIT_INFRA}

# Order matters: the first match names the failure.
INFRA_SIGNATURES = [
    ("stop_command_received", re.compile(r"Gradle build daemon has been stopped: stop command received")),
    ("compiler_broken", re.compile(r"Could not initialize class \S*FirErrors|NoClassDefFoundError: \S*org/jetbrains/kotlin|NoClassDefFoundError: Could not initialize class org\.jetbrains\.kotlin")),
    ("compile_oom", re.compile(r"OutOfMemoryError: GC overhead limit exceeded|Not enough memory to run compilation|OutOfMemoryError: Java heap space")),
    ("locked_results", re.compile(r"Unable to delete (directory|file) .*test-results|test-results.*(being used by another process|locked)")),
    ("daemon_unreachable", re.compile(r"Could not connect to the Gradle daemon|Timeout waiting to lock|Could not receive a message from the daemon")),
    ("stale_classes", re.compile(r"java\.lang\.NoSuchMethodError|java\.lang\.NoClassDefFoundError")),
]


def env_float(name: str, default: float) -> float:
    try:
        return float(os.environ.get(name, default))
    except ValueError:
        return default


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


# ---------------------------------------------------------------------------------------------------------------- jobs

def build_request(verb: str, worktree: Path, module: str = "", tests: list[str] | None = None,
                  rerun: bool = False, rhi: str = "", ci: bool = False, profile: bool = False) -> dict:
    """Maps a client verb to an allowlisted Gradle request. Raises ValueError for anything else."""
    if module not in MODULES:
        raise ValueError(f"unknown module '{module}' (allowed: root, {', '.join(m for m in MODULES if m)})")
    prefix = MODULES[module]
    tests = tests or []
    if verb == "test":
        lane, tasks = "unit", [f"{prefix}:test"]
    elif verb == "gpu":
        if module:
            raise ValueError("gpu runs the root project's testGpu only")
        lane, tasks = "gpu", [":testGpu"]
    elif verb == "compile":
        lane, tasks = "unit", [f"{prefix}:compileKotlin", f"{prefix}:compileTestKotlin"]
    elif verb == "clean":
        lane, tasks = "unit", [f"{prefix}:clean"]
    elif verb == "full":
        if module or tests:
            raise ValueError("full runs the whole suite (test testGpu); it takes no module or filters")
        lane, tasks = "full", ["test", "testGpu"]
    else:
        raise ValueError(f"unknown verb '{verb}'")
    if tests and verb not in ("test", "gpu"):
        raise ValueError("--tests only applies to test and gpu")
    for t in tests:
        if not re.fullmatch(r"[A-Za-z0-9_.*$ -]+", t):
            raise ValueError(f"bad --tests pattern '{t}'")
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
    return {"v": PROTOCOL, "requester": requester_for(worktree), "worktree": str(worktree), "lane": lane,
            "tasks": tasks, "tests": tests, "rerun": rerun, "env": env, "profile": profile,
            "priority": "high" if requester_for(worktree) in ("skate-lead", "skate-integrator") else "normal"}


def request_key(req: dict) -> tuple:
    return (req["worktree"], tuple(req["tasks"]), tuple(req["tests"]), req["rerun"],
            tuple(sorted(req.get("env", {}).items())), bool(req.get("profile")))


def new_id(req: dict) -> str:
    who = req["requester"].removeprefix("skate-")
    return f"{time.strftime('%Y%m%d-%H%M%S')}-{who}-{secrets.token_hex(2)}"


def gradle_args(req: dict, attempt_flags: dict) -> list[str]:
    heap = attempt_flags.get("heap", "4g")
    args = [f"-Dorg.gradle.jvmargs=-Xmx{heap} -Dfile.encoding=UTF-8",
            "-Pkotlin.compiler.execution.strategy=in-process"]
    if req["lane"] != "full":
        args.append("-Pskate.testForks=2")
    if attempt_flags.get("no_daemon") or req.get("profile"):
        args.append("--no-daemon")  # a profiled daemon would keep recording for every later build that reuses it
    tasks = list(req["tasks"])
    if attempt_flags.get("clean_first"):
        prefixes = sorted({t.rsplit(":", 1)[0] for t in tasks})
        tasks = [f"{p}:clean" for p in prefixes] + tasks
    args += tasks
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


def classify(log: str) -> str | None:
    for name, pattern in INFRA_SIGNATURES:
        if pattern.search(log):
            return name
    return None


def tree_state(worktree: str) -> str:
    def git(*a: str) -> bytes:
        return subprocess.run(["git", "-C", worktree, *a], capture_output=True).stdout
    # HEAD, the changed paths, and each changed file's size and mtime: a full `git diff` stalls the loop on a big repo.
    h = hashlib.sha1(git("rev-parse", "HEAD"))
    status = git("status", "--porcelain", "-z", "--untracked-files=all")
    h.update(status)
    for entry in status.split(b"\0"):
        if len(entry) > 3:
            path = entry[3:].decode("utf-8", "replace")
            try:
                st = os.stat(os.path.join(worktree, path))
                h.update(f"{path}:{st.st_size}:{st.st_mtime_ns}".encode())
            except OSError:
                h.update(f"{path}:gone".encode())
    return h.hexdigest()[:16]


def head_of(worktree: str) -> str:
    return subprocess.run(["git", "-C", worktree, "rev-parse", "--short", "HEAD"], capture_output=True,
                          text=True).stdout.strip()


def junit_results(worktree: str, since: float) -> tuple[dict, list[dict]]:
    """Totals and failures from the JUnit XML written after [since]; older files belong to earlier runs."""
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    failed: list[dict] = []
    root = Path(worktree)
    files = list(root.glob("build/test-results/*/*.xml")) + list(root.glob("tools/*/build/test-results/*/*.xml"))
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

    @property
    def id(self) -> str:
        return self.job["id"]


class Server:
    def __init__(self, root: Path, log=None):
        self.root = root
        self.slots = max(1, int(env_float("SKATE_BUILDER_SLOTS", 3)))
        self.running: dict[str, Running] = {}
        self.log = log or (lambda msg: print(time.strftime("%H:%M:%S"), msg, flush=True))
        self.lock_fd = None
        self.last_gc = 0.0
        # TLG-38: tick() can block for many seconds (git status on /mnt/c, PowerShell kills), so the heartbeat in
        # state.json is refreshed by its own thread from the last snapshot tick() wrote.
        self.state_lock = threading.Lock()
        self.state: dict = {}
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
            kill_windows_gradle(job["worktree"])
            job["attempts"] = job.get("attempts", 0) + 1
            job.setdefault("infra", []).append("builder_restarted")
            if job["attempts"] >= MAX_ATTEMPTS:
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
        self.start_heartbeat(stop)  # before recover(): its Windows kills can take a while
        self.recover()
        self.log(f"skate-builder serving {self.root} with {self.slots} slots")
        poll = env_float("SKATE_BUILDER_POLL", 1.0)
        while not stop["flag"]:
            self.tick()
            time.sleep(poll)
        self.log("skate-builder stopping: running jobs are left for the next builder to recover")
        return 0

    # ---- one scheduling step
    def tick(self) -> None:
        now = time.time()
        self.handle_cancels()
        for r in list(self.running.values()):
            self.step_running(r, now)
        self.admit(now)
        self.write_state(now)
        if now - self.last_gc > 600:
            self.gc(now)
            self.last_gc = now

    def queued(self) -> list[dict]:
        jobs = []
        for f in (self.root / "queue").glob("*.json"):
            job = read_json(f)
            if isinstance(job, dict):
                job["id"] = f.stem
                jobs.append(job)
        return sorted(jobs, key=lambda j: (j.get("priority") != "high", j.get("submitted", 0), j["id"]))

    def can_start(self, job: dict) -> bool:
        running = list(self.running.values())
        if any(r.job["lane"] == "full" for r in running):
            return False
        if job["lane"] == "full":
            return not running
        if len(running) >= self.slots:
            return False
        if any(r.job["requester"] == job["requester"] or r.job["worktree"] == job["worktree"] for r in running):
            return False
        if job["lane"] == "gpu" and any(r.job["lane"] == "gpu" for r in running):
            return False
        return True

    def admit(self, now: float) -> None:
        for job in self.queued():
            if job.get("v") != PROTOCOL or job.get("lane") not in LANES:
                (self.root / "queue" / f"{job['id']}.json").unlink(missing_ok=True)
                self.finish_record(job, "refused", started=now,
                                   note=f"protocol v{job.get('v')} is not v{PROTOCOL}: merge master into your branch")
                continue
            if self.can_start(job):
                self.start(job, now)
            elif job["lane"] == "full":
                break  # nothing overtakes a waiting full suite, or it would starve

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
        r = Running(job=job, started=now, flags=dict(job.get("flags", {})))
        self.running[job["id"]] = r
        self.launch(r, now)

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
        write_json(self.root / "running" / f"{job['id']}.json", {**job, "flags": r.flags})
        if not Path(job["worktree"]).is_dir():
            self.complete(r, "refused", note=f"worktree {job['worktree']} does not exist")
            return
        r.tree_start = r.tree_start or tree_state(job["worktree"])
        cmd = gradle_cmd() + gradle_args(job, r.flags)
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
            if now >= r.not_before:
                self.launch(r, now)
            return
        limit = env_float(f"SKATE_BUILDER_TIMEOUT_{r.job['lane'].upper()}",
                          {"unit": 1800, "gpu": 1800, "full": 7200}[r.job["lane"]])
        code = r.proc.poll()
        if code is None:
            if now - r.started > limit:
                self.kill(r)
                self.complete(r, "timed_out", note=f"no result after {int(limit)} s; the builder stopped the run")
            return
        r.proc = None
        if code == 0:
            self.complete(r, "passed")
            return
        log_text = self.read_log(r.id, since_attempt=True)
        infra = classify(log_text)
        last = r.job["attempts"] >= MAX_ATTEMPTS
        if infra == "stale_classes" and (last or "stale_classes" in r.job["infra"]):
            infra = None  # a clean rebuild failed the same way: the code's own failure
        if infra is None:
            self.complete(r, "failed")
            return
        r.job["infra"].append(infra)
        if last:
            self.complete(r, "infra_failed", note=f"build host failure ({infra}) on every attempt")
            return
        if infra == "compile_oom":
            r.flags["heap"] = "6g"
        elif infra == "compiler_broken":
            r.flags["no_daemon"] = True
        elif infra == "stale_classes":
            r.flags["clean_first"] = True
        elif infra == "locked_results":
            kill_windows_gradle(r.job["worktree"])
        if infra == "daemon_unreachable":
            r.not_before = now + env_float("SKATE_BUILDER_RETRY_DELAY", 30)
        if infra == "stop_command_received":
            self.log(f"ALERT  {r.id}: a foreign 'gradlew --stop' killed the run; retrying (agents must never --stop)")
        self.log(f"retry  {r.id}: {infra}")
        if r.not_before <= now:
            self.launch(r, now)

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
        kill_windows_gradle(r.job["worktree"])

    def complete(self, r: Running, status: str, note: str = "") -> None:
        self.running.pop(r.id, None)
        self.finish_record(r.job, status, started=r.started, note=note, tree_start=r.tree_start)
        (self.root / "running" / f"{r.id}.json").unlink(missing_ok=True)

    def finish_record(self, job: dict, status: str, started: float, note: str = "", tree_start: str = "") -> None:
        wt = job.get("worktree", "")
        exists = bool(wt) and Path(wt).is_dir()
        totals, failed = junit_results(wt, started) if exists else ({}, [])
        log_text = self.read_log(job["id"])
        tree_end = tree_state(wt) if exists and tree_start else ""
        result = {
            "v": PROTOCOL, "id": job["id"], "status": status, "exit": STATUS_EXIT[status],
            "requester": job.get("requester"), "lane": job.get("lane"), "tasks": job.get("tasks"),
            "tests": job.get("tests"), "env": job.get("env", {}), "attempts": job.get("attempts", 0),
            "infra": job.get("infra", []),
            "queued_s": job.get("queued_s", 0), "run_s": round(time.time() - started, 1),
            "head": head_of(wt) if exists else "", "tree_changed": bool(tree_start and tree_end != tree_start),
            "totals": totals, "failed": failed[:50],
            "compile_errors": [ln for ln in log_text.splitlines() if ln.startswith("e: ")][:30],
            "note": note, "log": str(self.job_dir(job["id"]) / "log.txt"),
        }
        if job.get("profile") and wt:
            result["profile"] = profile_dir(job)
        write_json(self.job_dir(job["id"]) / "result.json", result)
        self.log(f"done   {job['id']}: {status}" + (f" ({note})" if note else ""))

    def handle_cancels(self) -> None:
        for marker in (self.root / "cancel").glob("*"):
            job_id = marker.name
            marker.unlink(missing_ok=True)
            if job_id in self.running:
                r = self.running[job_id]
                self.kill(r)
                self.complete(r, "cancelled", note="cancelled by request")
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
            "running": [{"id": r.id, "requester": r.job["requester"], "lane": r.job["lane"],
                         "attempt": r.job["attempts"], "running_s": round(now - r.started)}
                        for r in self.running.values()],
            "queue": [{"id": j["id"], "requester": j["requester"], "lane": j["lane"]} for j in self.queued()],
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


def submit(root: Path, req: dict) -> str:
    for f in (root / "queue").glob("*.json"):
        job = read_json(f)
        if job and request_key(job) == request_key(req):
            return job["id"]  # an identical request is already waiting: share its result
    job = {**req, "id": new_id(req), "submitted": time.time()}
    write_json(root / "queue" / f"{job['id']}.json", job)
    return job["id"]


def job_phase(root: Path, job_id: str) -> str:
    if (root / "jobs" / job_id / "result.json").exists():
        return "done"
    if (root / "running" / f"{job_id}.json").exists():
        return "running"
    if (root / "queue" / f"{job_id}.json").exists():
        return "queued"
    return "unknown"


def queue_position(root: Path, job_id: str) -> int:
    state = read_json(root / "state.json") or {}
    ids = [j["id"] for j in state.get("queue", [])]
    return ids.index(job_id) + 1 if job_id in ids else 0


def format_result(res: dict) -> str:
    lines = [f"job {res['id']}: {res['status']} in {res['run_s']:.0f} s (queued {res['queued_s']:.0f} s, "
             f"attempts {res['attempts']}{', host failures retried: ' + ', '.join(res['infra']) if res['infra'] else ''})"]
    if res.get("note"):
        lines.append(f"note: {res['note']}")
    t = res.get("totals") or {}
    if t.get("tests"):
        lines.append(f"tests: {t['tests']} run, {t['failures']} failures, {t['errors']} errors, {t['skipped']} skipped")
    for f in res.get("failed", []):
        lines.append(f"FAILED {f['test']}: {f['message']}")
    lines += res.get("compile_errors", [])
    if res.get("env"):
        lines.append("test environment: " + " ".join(f"{k}={v}" for k, v in sorted(res["env"].items())))
    if res.get("profile"):
        jfr = sorted(Path(res["profile"]).glob("*.jfr")) if Path(res["profile"]).is_dir() else []
        lines.append(f"JFR recordings ({len(jfr)}): {res['profile']}  (open the one whose stacks hold your test class:"
                     " jfr.exe print --stack-depth 60 --events jdk.ExecutionSample,jdk.NativeMethodSample <file>)")
    if res.get("tree_changed"):
        lines.append("WARNING: the working tree changed during the run; this result describes neither tree exactly")
    if res["status"] == "infra_failed":
        lines.append("This is the build host, not your code: report BLOCKED <task>: build host failure (job id above).")
    lines.append(f"log: {res['log']}")
    return "\n".join(lines)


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
                out(format_result(res))
                return res["exit"]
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


def print_status(root: Path, job_id: str | None, out=print) -> int:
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
    for r in state["running"]:
        out(f"  running {r['id']} {r['requester']} {r['lane']} attempt {r['attempt']} {r['running_s']} s")
    for i, j in enumerate(state["queue"], 1):
        out(f"  queued  #{i} {j['id']} {j['requester']} {j['lane']}")
    return EXIT_OK


def print_log(root: Path, job_id: str, failed_only: bool, out=print) -> int:
    p = root / "jobs" / job_id / "log.txt"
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


USAGE = """usage: tools/herdr/build.sh <verb> [options]
  test    [--module tools:cli|tools:mcp] [--tests PATTERN]... [--rerun]   unit tests (:test)
  gpu     [--tests PATTERN]... [--rerun]                                 GPU tests (:testGpu, one at a time)
  compile [--module M]                                                   compileKotlin compileTestKotlin
  clean   [--module M]                                                   clean (after stale classes)
  full                                                                   test testGpu, runs alone
  wait ID | status [ID] | log ID [--failed] | cancel ID | ping
options: --wait-max SECONDS (default 540; exit 75 = still running, call wait ID)
test environment (test, gpu, full): --rhi vulkan|gl (SKATE_RHI), --ci (CI=true)
  --profile (test, gpu): JFR recording of every test JVM into <worktree>/build/jfr/<job id>/; implies --rerun
exit: 0 passed, 1 failed (your code), 2 refused, 69 builder down, 70 build host failure, 75 still running"""


def client(argv: list[str], out=print) -> int:
    root = spool()
    if not argv or argv[0] in ("-h", "--help", "help"):
        out(USAGE)
        return EXIT_OK if argv else EXIT_USAGE
    verb, rest = argv[0], argv[1:]
    wait_max = 540.0
    module, tests, rerun, failed_only, positional = "", [], False, False, []
    rhi, ci, profile = "", False, False
    i = 0
    while i < len(rest):
        a = rest[i]
        if a in ("--module", "--tests", "--wait-max", "--rhi") and i + 1 < len(rest):
            v = rest[i + 1]
            if a == "--rhi":
                rhi = v
            elif a == "--module":
                module = "" if v in ("root", ":") else v.lstrip(":")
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
        return print_status(root, positional[0] if positional else None, out)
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
    if positional:
        out(f"refused: unexpected argument '{positional[0]}'. Agents never run raw Gradle tasks (no run/runGame: "
            f"never launch the editor or the game).\n{USAGE}")
        return EXIT_USAGE

    top = subprocess.run(["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True)
    if top.returncode != 0:
        out("build.sh must run inside the repo or a worktree")
        return EXIT_USAGE
    try:
        req = build_request(verb, Path(top.stdout.strip()), module, tests, rerun, rhi, ci, profile)
    except ValueError as e:
        out(f"refused: {e}. Agents never run raw Gradle tasks (no run/runGame: never launch the editor or the game).")
        return EXIT_USAGE
    if not server_alive(root):
        out("skate-builder is not running: report BLOCKED <task>: builder down (skate-lead restarts it with herd.sh)")
        return EXIT_DOWN
    job_id = submit(root, req)
    out(f"job {job_id} submitted")
    return wait_for(root, job_id, wait_max, out)


def main(argv: list[str]) -> int:
    if argv and argv[0] == "serve":
        return Server(spool()).serve()
    return client(argv)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
