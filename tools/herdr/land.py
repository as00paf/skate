#!/usr/bin/env python3
"""land.sh (TLG-182): agents land their own finished work on the local branch `landing`. Nothing here pushes or starts CI.

A landing merges one commit of an agents/<domain> branch into landing as one merge commit, checks the merged tree and
moves landing to it only when every check is green. All worktrees share one repository, so an agent needs no push.

Where it happens: in a worktree of its own, ../skate-worktrees/landing beside the main checkout, always on a detached
HEAD. The branch `landing` is checked out nowhere; it moves by one compare-and-set `git update-ref`. So no landing ever
changes a file of an agent's worktree or of the human's checkout, and one that stops halfway leaves landing as it was.
The merge itself is `git merge-tree` and `git commit-tree`: a conflict is found before any file changes.

One landing (in the background, its output in runs/<id>/log):
  1. waits for the landing lock; clears what a crashed landing left; refuses when the stop is set
  2. takes local master over when it moved (tracker commits, or a merged batch); fast-forward when possible
  3. merges the commit; refuses a conflict, except in GENERATED docs, which it regenerates with their tests
  4. build.sh compile (every main and test class) when code changed, android and the online service when it reaches them
  5. build.sh check --no-fix: the guards, lint of the changed modules, and the test classes the change affects
     (affected_tests), at most MAX_TESTS of them. No GPU test, never the full suite: CI runs those once per batch
  6. moves landing, unless the stop was set meanwhile

The tools that run are landing's own (tools/herdr of its tip, copied to the state folder), whatever version the agent's
worktree holds.

State: ~/.skate-landing/<repo>-<hash>/ (SKATE_LANDING_HOME replaces ~/.skate-landing): lock (flock: the kernel frees it
when its holder dies), current.json (the landing in progress), stop.json, runs/<id>/ (kept a week), tools/<tree>/.
"""
from __future__ import annotations

import contextlib
import fcntl
import hashlib
import io
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import builder  # noqa: E402

USAGE = """usage: tools/herdr/land.sh <commit> [--fix]     land this commit of your agents/<domain> branch, with all it contains
  land.sh wait <id> [--wait-max S]        wait for a landing that still runs (exit 75)
  land.sh status [--json]                 the stop, running landings, and what is on landing and not on master
  land.sh stop "<reason>" | resume        block landings while a batch is red; allow them again (lead, integrator)
  land.sh revert <merge>                  take one landing off again, by its merge commit in status (lead, integrator)
  land.sh master                          take over what master has and landing lacks, e.g. a merged batch
  land.sh start                           create the branch landing from master, and its worktree (lead, once)
options: --fix lands although the stop is set: only for the fix of the red batch, when the lead says so
         --wait-max SECONDS (default 540; then exit 75, the landing goes on: land.sh wait <id>)
Your worktree is not read or changed: uncommitted work may stay in it.
exit: 0 landed, 1 not landed: a conflict or a red check (your commit), 2 refused, 3 stopped, 69 builder down,
      70 the build host or land.sh failed (not your code), 75 still running"""

EXIT_OK, EXIT_RED, EXIT_USAGE, EXIT_STOPPED, EXIT_DOWN, EXIT_INFRA, EXIT_RUNNING = 0, 1, 2, 3, 69, 70, 75
BRANCH, MASTER = "landing", "master"
REF = f"refs/heads/{BRANCH}"
SELF_ENV = "SKATE_LAND_TOOLS"  # set once landing's own copy of the tools runs
KEEP_S = 7 * 24 * 3600
MAX_TESTS = 40   # test files per landing: the rest is CI's, and Windows caps the length of Gradle's command line
COMMON_NAME = 8  # a name more test classes than this mention says nothing: only the tests named after it count
TRACKER = (".issues/", "docs/backlog-archive.md")  # no build or guard reads these
TASK_ID = re.compile(r"\b[A-Z][A-Z0-9]*-\d+[a-z]?\b")

# Docs a test rewrites when they are stale: {path or folder/: (that test class, whether the whole file is generated)}
GENERATED = {
    "docs/cli.md": ("com.pafoid.skate.cli.CliDocsTest", True),
    "tools/mcp/README.md": ("com.pafoid.skate.mcp.McpDocsTest", True),
    "docs/ai-kit/": ("com.pafoid.skate.templates.AiKitSyncTest", True),
    "docs/scripting-api.md": ("com.pafoid.skate.engine.scripting.ScriptingApiDocTest", False),
}
CODE = re.compile(r"\.(?:kt|kts|java|gradle)$|^gradle/|^gradle\.properties$|^buildSrc/")
ANDROID_READS = re.compile(r"^android/|^engine-runtime/src/main/.*\.(?:kt|java)$|\.gradle(?:\.kts)?$|^gradle/|^gradle\.properties$")
ONLINE = "services/online/"
RESOURCE = re.compile(r"^assets/|/src/\w+/resources/|^src/\w+/resources/")
MODIFIERS = r"(?:(?:public|internal|open|abstract|final|sealed|data|enum|value|inline|annotation|expect|actual|suspend|" \
            r"operator|infix|tailrec|const|lateinit|fun)\s+)*"
DECLARATION = re.compile(rf"^(?:@\S+\s+)*{MODIFIERS}(?:(?:class|interface|object|typealias)\s+(\w+)"
                         rf"|fun\s+(?:<[^>\n]+>\s*)?(?:[\w.<>?, ]+\.)?(\w+)\s*\()", re.M)
TEST_CLASS = re.compile(r"^(?:@\S+ )*(?:(?:public|internal|open|final) )*class (\w+)", re.M)


class Refused(Exception):
    """Ends a landing, or a command, with an exit code and the reason."""
    def __init__(self, code: int, reason: str):
        super().__init__(reason)
        self.code = code


# ----------------------------------------------------------------------------------------------- repository and state

class Repo:
    """The shared repository, its landing worktree and the state folder, found from any worktree."""
    def __init__(self, cwd: Path):
        r = subprocess.run(["git", "rev-parse", "--path-format=absolute", "--git-common-dir"], cwd=cwd,
                           capture_output=True, text=True)
        if r.returncode != 0:
            raise Refused(EXIT_USAGE, "land.sh must run inside the repository or one of its worktrees")
        self.cwd = cwd
        self.main = Path(r.stdout.strip()).resolve().parent
        self.worktree = self.main.parent / f"{self.main.name}-worktrees" / BRANCH
        home = Path(os.environ.get("SKATE_LANDING_HOME") or Path.home() / ".skate-landing")
        self.state = home / f"{self.main.name}-{hashlib.sha1(str(self.main).encode()).hexdigest()[:8]}"

    def git(self, *args: str, at: Path | None = None, ok: tuple[int, ...] = (0,), lock: int | None = None,
            stdin: str | None = None, env: dict | None = None) -> str:
        """[lock]: the landing lock's descriptor, held by this git too, so the lock outlives a killed landing until its
        last git command in the landing worktree has ended."""
        r = subprocess.run(["git", *args], cwd=at or self.main, input=stdin, capture_output=True, text=True,
                           encoding="utf-8", errors="surrogateescape", pass_fds=() if lock is None else (lock,),
                           env={**os.environ, **(env or {})})
        if r.returncode not in ok:
            raise Refused(EXIT_INFRA, f"git {args[0]} failed: {(r.stderr or r.stdout).strip() or r.returncode}")
        return r.stdout

    def commit(self, rev: str, at: Path | None = None) -> str:
        return self.git("rev-parse", "--verify", "--quiet", "--end-of-options", f"{rev}^{{commit}}", at=at, ok=(0, 1, 128)).strip()

    def tip(self) -> str:
        return self.commit(REF)

    def contains(self, tip: str, commit: str) -> bool:
        return subprocess.run(["git", "merge-base", "--is-ancestor", commit, tip], cwd=self.main).returncode == 0

    def changed(self, a: str, b: str) -> list[str]:
        return [p for p in self.git("diff", "--name-only", "--no-renames", "-z", a, b).split("\0") if p]

    def worktrees(self) -> dict[Path, str]:
        """{path: its branch ref, "" when detached}"""
        found: dict[Path, str] = {}
        path = None
        for line in self.git("worktree", "list", "--porcelain").splitlines():
            if line.startswith("worktree "):
                path = Path(line.removeprefix("worktree ")).resolve()
                found[path] = ""
            elif line.startswith("branch ") and path:
                found[path] = line.removeprefix("branch ")
        return found

    def ready_worktree(self, commit: str, lock: int) -> None:
        """Puts the landing worktree on [commit], clean, whatever was left there; build outputs (ignored) stay. Refuses
        to touch a folder that is not the landing worktree on a detached HEAD."""
        trees = self.worktrees()
        holder = next((str(p) for p, ref in trees.items() if ref == REF), "")
        if holder:
            raise Refused(EXIT_INFRA, f"the branch {BRANCH} is checked out in {holder}: moving it would change that "
                                      "worktree. Switch it to another branch, then land again")
        path = self.worktree.resolve()
        if path in trees and trees[path]:
            raise Refused(EXIT_INFRA, f"{path} is on {trees[path]}: it must stay on a detached HEAD. Nothing was changed there")
        if not path.exists():
            self.git("worktree", "add", "-q", "-f", "-f", "--detach", str(path), commit, lock=lock)
        elif path not in trees or not (path / ".git").is_file():
            raise Refused(EXIT_INFRA, f"{path} exists and is not a worktree of this repository: nothing was changed there")
        gitdir = Path(self.git("rev-parse", "--absolute-git-dir", at=path).strip())
        (gitdir / "index.lock").unlink(missing_ok=True)  # of a git command that was killed: the landing lock is ours
        self.git("reset", "-q", "--hard", commit, at=path, lock=lock)
        self.git("clean", "-fdq", at=path, lock=lock)


def read_json(path: Path) -> dict:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}


def write_json(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(f".{path.name}.{secrets.token_hex(3)}")
    tmp.write_text(json.dumps(data, indent=1), encoding="utf-8")
    os.replace(tmp, path)


def clock(at: float) -> str:
    return time.strftime("%Y-%m-%d %H:%M", time.localtime(at))


def stopped(repo: Repo, fix: bool = False) -> str:
    """Why landings are stopped, or empty."""
    path = repo.state / "stop.json"
    if fix or not path.exists():
        return ""
    stop = read_json(path)  # a file that cannot be read still stops
    return f"landings are stopped{' since ' + clock(stop['at']) if 'at' in stop else ''}: {stop.get('reason') or 'no reason given'}"


def use_landing_tools(repo: Repo, argv: list[str], script: str = "land.py") -> None:
    """Replaces this process by the copy of [script] that landing's tip holds, when it has one."""
    tree = repo.git("rev-parse", "--verify", "--quiet", f"{REF}:tools/herdr", ok=(0, 1, 128)).strip()
    if os.environ.get(SELF_ENV) or not tree or not repo.git("ls-tree", tree, script).strip():
        return
    tools = repo.state / "tools" / tree
    if not tools.is_dir():
        tools.parent.mkdir(parents=True, exist_ok=True)
        tmp = Path(tempfile.mkdtemp(dir=tools.parent, prefix=".new-"))
        data = subprocess.run(["git", "archive", tree], cwd=repo.main, capture_output=True, check=True).stdout
        with tarfile.open(fileobj=io.BytesIO(data)) as tar:
            for entry in tar:
                entry.mode |= 0o755  # git holds build.sh without its x bit, which /mnt/c does not show
                tar.extract(entry, tmp)
        with contextlib.suppress(OSError):  # another call was faster
            tmp.rename(tools)
        shutil.rmtree(tmp, ignore_errors=True)
    os.utime(tools)
    os.environ[SELF_ENV] = tree
    os.execv(sys.executable, [sys.executable, "-B", str(tools / script), *argv])


# ------------------------------------------------------------------------------------------------- what to check

def generated_by(path: str) -> str:
    """The entry of GENERATED that [path] belongs to, or empty."""
    return next((g for g in GENERATED if path == g or (g.endswith("/") and path.startswith(g))), "")


def grep(repo: Repo, *args: str) -> list[str]:
    """git grep in the test sources of the landing worktree. The herd's git runs it in Windows git: a second or two, where
    reading 1,400 files on /mnt/c, or their blobs, takes minutes."""
    sources = [src for project, src in builder.TEST_PROJECTS + builder.PATTERN_PROJECTS if project != ":guards"]
    r = subprocess.run([builder.GIT, "grep", *args, "--", *sources], cwd=repo.worktree, capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    if r.returncode not in (0, 1):
        raise Refused(EXIT_INFRA, f"git grep failed: {r.stderr.strip()}")
    return r.stdout.splitlines()


def test_files(repo: Repo) -> set[str]:
    """The test sources that build.sh check can run by class: no guards (they always run), no class that only testGpu or
    testGameJar runs."""
    other = set(grep(repo, "-l", "-E", r'^@(GpuTest|Tag\("(gpu|gamejar)"\))'))
    return {p for p in grep(repo, "-l", "-E", "@(Test|ParameterizedTest|RepeatedTest|TestFactory)")
            if p.endswith((".kt", ".java")) and "/architecture/" not in p} - other


def test_classes(repo: Repo, path: str) -> list[str]:
    text = (repo.worktree / path).read_text(encoding="utf-8", errors="replace")
    package = re.search(r"^package ([\w.]+)", text, re.M)
    return [f"{package.group(1)}.{c}" if package else c for c in TEST_CLASS.findall(text)]


def affected_tests(repo: Repo, changed: list[str]) -> tuple[list[str], int]:
    """(the test classes to run for [changed] on the landing worktree's tree, how many more files of them were left out).
    In this order: the tests of changed generated docs, changed test classes, tests named after a changed file or a type
    it declares, tests that mention a name a changed file declares (rare names only) or a changed resource's file name."""
    picked = list(dict.fromkeys(GENERATED[g][0] for g in map(generated_by, changed) if g))
    code = [p for p in changed if p.endswith((".kt", ".java")) and (repo.worktree / p).is_file()]
    files = sorted({p.rsplit("/", 1)[-1] for p in changed if RESOURCE.search(p)})
    if not code and not files:
        return picked, 0
    tests = test_files(repo)
    names: set[str] = set()
    stems: set[str] = set()
    for path in code:
        if path not in tests:
            text = (repo.worktree / path).read_text(encoding="utf-8", errors="replace")
            types = {m.group(1) for m in DECLARATION.finditer(text) if m.group(1)}
            stems |= types | {path.rsplit("/", 1)[-1].rsplit(".", 1)[0]}
            names |= types | {m.group(2) for m in DECLARATION.finditer(text) if m.group(2)}
    mentions: dict[str, set[str]] = {}
    for words, options in ((sorted(names), ["-o", "-w", "-F"]), (files, ["-o", "-F"])):
        for i in range(0, len(words), 400):  # Windows caps the length of a command line
            for line in grep(repo, *options, *(a for w in words[i:i + 400] for a in ("-e", w))):
                path, _, name = line.partition(":")
                if path in tests:
                    mentions.setdefault(name, set()).add(path)

    def named(path: str) -> bool:
        cls = path.rsplit("/", 1)[-1].rsplit(".", 1)[0]
        return any(re.fullmatch(re.escape(s) + r"(?:[A-Z]\w*)?Tests?", cls) for s in stems)
    order = [p for p in changed if p in tests] + sorted(p for p in tests if named(p))
    for paths in sorted((v for v in mentions.values() if len(v) <= COMMON_NAME), key=lambda v: (len(v), sorted(v))):
        order += sorted(paths)
    order = list(dict.fromkeys(order))
    for path in order[:MAX_TESTS]:
        picked += [c for c in test_classes(repo, path) if c not in picked]
    return picked, len(order[MAX_TESTS:])


# --------------------------------------------------------------------------------------------------- one landing

class Landing:
    def __init__(self, repo: Repo, run: dict, lock: int):
        self.repo, self.run, self.lock = repo, run, lock

    def current(self, **more) -> None:
        self.run.update(more)
        write_json(self.repo.state / "current.json", self.run)

    def recover(self) -> None:
        """Ends what a landing that died before its end left running. Its merge was never on landing, or is there whole."""
        path = self.repo.state / "current.json"
        if not path.exists():
            return
        old = read_json(path)
        print(f"recovering: landing {old.get('id', '?')} ended halfway; {BRANCH} is whole at {self.repo.tip()[:9]}")
        if old.get("job"):
            self.client("cancel", old["job"])
            self.client("wait", old["job"], "--wait-max", "120")
        path.unlink(missing_ok=True)

    def client(self, *args: str) -> tuple[int, str]:
        """Runs landing's build.sh in the landing worktree and copies its output to the log. It does not hold the lock:
        a crashed landing's build is cancelled by the next one instead."""
        script = Path(__file__).resolve().parent / "build.sh"
        folder = self.repo.worktree if self.repo.worktree.is_dir() else self.repo.main
        proc = subprocess.Popen([str(script), *args], cwd=folder, stdin=subprocess.DEVNULL,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace")
        job = ""
        for line in proc.stdout:
            if line.startswith("DONE line:"):
                continue  # for an agent's own check
            print("  " + line, end="", flush=True)
            m = re.match(r"job (\S+) submitted$", line.strip())
            if m:
                job = m.group(1)
                self.current(job=job)
        return proc.wait(), job

    def build(self, *args: str) -> int:
        print(f"== build.sh {' '.join(args)}", flush=True)
        began = time.monotonic()
        code, job = self.client(*args)
        while code == EXIT_RUNNING and job:
            code, _ = self.client("wait", job)
        self.current(job="")
        print(f"   {time.monotonic() - began:.0f} s", flush=True)
        return code

    def must_pass(self, what: str, *args: str) -> None:
        code = self.build(*args)
        if code == EXIT_RED:
            raise Refused(EXIT_RED, f"{what} failed on your commit merged with {BRANCH} (above). To see it in your own "
                                    f"worktree: git merge {BRANCH}. Fix it on your branch, commit, land the new commit")
        if code != EXIT_OK:
            raise Refused(code if code in (EXIT_DOWN, EXIT_INFRA) else EXIT_INFRA,
                          f"{what} could not run (build.sh exit {code}): not your code; land the same commit again later")

    def merge(self, ours: str, theirs: str, message: str, undo: str = "") -> tuple[str, set[str], list[str]]:
        """(the merge commit, the generated docs to regenerate, the conflicted paths). No worktree or branch changes.
        [undo]: revert that merge instead, [theirs] being its first parent; the commit then has the one parent [ours]."""
        repo = self.repo
        out = repo.git("merge-tree", "--write-tree", "--name-only", "--no-messages", "-z",
                       *([f"--merge-base={undo}"] if undo else []), ours, theirs, ok=(0, 1))
        tree, *conflicts = dict.fromkeys(f for f in out.split("\0") if f)
        real = [p for p in conflicts if not (generated_by(p) and GENERATED[generated_by(p)][1])]
        if real:
            return "", set(), real
        base = [undo] if undo else repo.git("merge-base", ours, theirs, ok=(0, 1)).split()
        sides = [{generated_by(p) for p in repo.changed(base[0], side)} if base else set() for side in (ours, theirs)]
        stale = {g for g in sides[0] & sides[1] if g} | {generated_by(p) for p in conflicts}
        if conflicts:
            tree = self.take(tree, theirs, sorted({generated_by(p) for p in conflicts}))
        parents = [ours] if undo else [ours, theirs]
        return repo.git("commit-tree", tree, *(a for p in parents for a in ("-p", p)), "-F", "-", stdin=message).strip(), stale, []

    def take(self, tree: str, side: str, docs: list[str]) -> str:
        """[tree] with the generated [docs] as [side] has them: any whole version will do, their tests rewrite them."""
        with tempfile.TemporaryDirectory() as tmp:
            env = {"GIT_INDEX_FILE": f"{tmp}/index"}
            self.repo.git("read-tree", tree, env=env)
            gone = self.repo.git("ls-files", "-z", "--", *docs, env=env)
            self.repo.git("update-index", "-z", "--force-remove", "--stdin", stdin=gone, env=env)
            self.repo.git("update-index", "-z", "--index-info", env=env,
                          stdin=self.repo.git("ls-tree", "-r", "-z", side, "--", *docs))
            return self.repo.git("write-tree", env=env).strip()

    def regenerate(self, commit: str, docs: set[str]) -> str:
        """Runs the tests that rewrite [docs]; the commit with what they wrote, or [commit] when nothing was stale."""
        names = sorted(docs)
        print(f"regenerating {', '.join(names)}: both sides changed them")
        code = self.build("test", *(a for g in names for a in ("--tests", GENERATED[g][0])))
        wt, git = self.repo.worktree, self.repo.git
        present = [g for g in names if (wt / g).exists() or git("ls-files", "--", g, at=wt)]
        git("add", "-A", "--", *present, at=wt, lock=self.lock)
        rewritten = git("diff", "--cached", "--name-only", at=wt).split()
        if code == EXIT_RED and rewritten:
            print(f"  regenerated: {', '.join(rewritten)} (the failures above only say they were stale; the check runs "
                  "these tests again)")
        elif code == EXIT_RED:
            raise Refused(EXIT_RED, f"the tests of the generated docs failed on your commit merged with {BRANCH} (above)")
        elif code != EXIT_OK:
            raise Refused(code if code in (EXIT_DOWN, EXIT_INFRA) else EXIT_INFRA, f"build.sh test ended with exit {code}")
        if not rewritten:
            return commit
        parents = git("rev-parse", f"{commit}^@").split()
        new = git("commit-tree", git("write-tree", at=wt).strip(), *(a for p in parents for a in ("-p", p)), "-F", "-",
                  stdin=git("log", "-1", "--format=%B", commit)).strip()
        git("reset", "-q", "--soft", new, at=wt, lock=self.lock)
        return new

    def message(self, tip: str) -> str:
        """The merge message; `status` reads its trailers."""
        sha, branch = self.run["sha"], self.run["branch"]
        log = self.repo.git("log", "--reverse", "--no-merges", "--format=%s", sha, f"^{tip}",
                            *([f"^{MASTER}"] if self.repo.commit(MASTER) else [])).splitlines()
        tasks = list(dict.fromkeys(t for s in log for t in TASK_ID.findall(s.split(":", 1)[0]) if ":" in s))
        print(f"landing {sha[:9]} of {branch}: {', '.join(tasks) or 'no task ID in the commit subjects'}")
        for subject in log:
            print(f"  {subject}")
        return "\n".join([f"Land {', '.join(tasks) or sha[:9]} from {branch}", "", *(f"- {s}" for s in log), "",
                          f"Landed-From: {branch}", f"Landed-Commit: {sha}", *(f"Landed-Task: {t}" for t in tasks)]) + "\n"

    def land(self) -> str:
        """Lands the commit (or takes master over, or reverts a landing) and says what landing holds now. Raises Refused
        otherwise, with landing unchanged."""
        repo, sha, fix = self.repo, self.run["sha"], self.run["fix"]
        if stopped(repo, fix):
            raise Refused(EXIT_STOPPED, stopped(repo))
        self.recover()
        self.current(started=time.time())
        tip = repo.tip()
        if not tip:
            raise Refused(EXIT_USAGE, f"there is no branch {BRANCH}")
        kind = self.run["kind"]
        if kind != "revert" and repo.contains(tip, sha):
            return f"{sha[:9]} is already on {BRANCH} ({tip[:9]})"
        merged, stale = {"work": self.merge_work, "master": self.merge_master, "revert": self.merge_revert}[kind](tip, sha)
        changed = repo.changed(tip, merged)
        if kind == "master" and all(p.startswith(TRACKER) for p in changed):
            print(f"{len(changed)} path(s) changed, all of the task tracker: nothing to check")
        else:
            merged = self.check(tip, merged, stale)
        if stopped(repo, fix):
            raise Refused(EXIT_STOPPED, f"{stopped(repo)} (set while your green landing ran; land the same commit again later)")
        if REF in repo.worktrees().values():
            raise Refused(EXIT_INFRA, f"the branch {BRANCH} was checked out in a worktree meanwhile: it must be checked out nowhere")
        repo.git("update-ref", "-m", f"land: {kind} {sha[:9]} from {self.run['branch']}", REF, merged, tip, lock=self.lock)
        return f"{sha[:9]} is {'off' if kind == 'revert' else 'on'} {BRANCH} ({merged[:9]})"

    def merge_work(self, tip: str, sha: str) -> tuple[str, set[str]]:
        """(the merge of an agent's commit into [tip], on top of what master has; the generated docs to regenerate)"""
        repo, ours = self.repo, tip
        master = repo.commit(MASTER)
        if master and not repo.contains(tip, master) and not repo.contains(sha, master):
            ours, _ = self.merge_master(tip, master)
        merged, stale, conflicts = self.merge(ours, sha, self.message(tip))
        if conflicts:
            raise Refused(EXIT_RED, "conflict with work that landed before yours, in:\n" + "\n".join(f"  {p}" for p in conflicts)
                          + f"\nIn your worktree: git merge {BRANCH}, resolve, run build.sh check, commit, land the new commit")
        return merged, stale

    def merge_master(self, tip: str, master: str) -> tuple[str, set[str]]:
        repo = self.repo
        print(f"taking {MASTER} over ({master[:9]})")
        if repo.contains(master, tip):
            return master, set()
        merged, stale, conflicts = self.merge(tip, master, f"Merge {MASTER} into {BRANCH}\n")
        if conflicts:
            raise Refused(EXIT_INFRA, f"{MASTER} conflicts with {BRANCH} in {', '.join(conflicts)}: no agent's commit is at "
                                      f"fault. BLOCKED for the lead: an agent merges {BRANCH} and {MASTER} on its branch, "
                                      "resolves, and lands that")
        return merged, stale

    def merge_revert(self, tip: str, landing: str) -> tuple[str, set[str]]:
        repo = self.repo
        subject = repo.git("log", "-1", "--format=%s", landing).strip()
        merged, stale, conflicts = self.merge(tip, f"{landing}^1", f'Revert "{subject}"\n\nThis reverts commit {landing}.\n\n'
                                              f"Reverted-Landing: {landing}\n", undo=landing)
        if conflicts:
            raise Refused(EXIT_RED, f"later work on {BRANCH} builds on {landing[:9]}; it cannot be reverted alone. Conflicts in:\n"
                          + "\n".join(f"  {p}" for p in conflicts) + "\nRevert the later landing first, or have its owner fix it")
        return repo.commit(merged), stale

    def check(self, tip: str, merged: str, stale: set[str]) -> str:
        """Checks [merged] in the landing worktree; the commit to land, which holds the regenerated docs too."""
        repo = self.repo
        repo.ready_worktree(merged, self.lock)
        changed = repo.changed(tip, merged)
        if any(CODE.search(p) for p in changed):
            self.must_pass("the compile", "compile")
        if any(p.startswith(ONLINE) and CODE.search(p) for p in changed):
            self.must_pass("the online service's compile", "compile", "--module", "services:online")
        if (repo.worktree / "android").is_dir() and any(ANDROID_READS.search(p) for p in changed):
            self.must_pass("the android compile", "android", "compile")
        if stale:
            merged = self.regenerate(merged, stale)
            changed = repo.changed(tip, merged)
        tests, more = affected_tests(repo, changed)
        print(f"{len(changed)} path(s) changed, {len(tests)} affected test class(es)" + (f"; {more} more test file(s) left to CI" if more else ""))
        self.must_pass("the check", "check", "--no-fix", *(a for t in tests for a in ("--tests", t)))
        return merged


def run_landing(repo: Repo, run_id: str) -> int:
    """The background process of one landing."""
    sys.stdout.reconfigure(line_buffering=True)
    folder = repo.state / "runs" / run_id
    run = read_json(folder / "run.json")
    with open(repo.state / "lock", "a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            print(f"waiting for landing {read_json(repo.state / 'current.json').get('id', '')} to end", flush=True)
            fcntl.flock(lock, fcntl.LOCK_EX)
        try:
            code, text = EXIT_OK, "LANDED: " + Landing(repo, run, lock.fileno()).land()
        except Refused as e:
            code, text = e.code, f"NOT LANDED, {BRANCH} is unchanged: {e}"
        except Exception as e:  # noqa: BLE001  the caller must get an answer
            code, text = EXIT_INFRA, f"NOT LANDED, {BRANCH} is unchanged: land.sh failed: {type(e).__name__}: {e}"
        print(text, flush=True)
        write_json(folder / "result.json", {"exit": code, "text": text, "at": time.time()})
        if read_json(repo.state / "current.json").get("id") == run_id:
            (repo.state / "current.json").unlink(missing_ok=True)
    return code


# --------------------------------------------------------------------------------------------------- commands

def alive(folder: Path) -> bool:
    """Whether the run's background process lives: it holds a lock on the file `alive` from before it starts."""
    try:
        with open(folder / "alive") as f:
            fcntl.flock(f, fcntl.LOCK_SH | fcntl.LOCK_NB)
    except BlockingIOError:
        return True
    except OSError:
        pass
    return False


def wait(repo: Repo, run_id: str, wait_max: float) -> int:
    folder = repo.state / "runs" / run_id
    if not re.fullmatch(r"[\w-]+", run_id) or not (folder / "run.json").is_file():
        raise Refused(EXIT_USAGE, f"no landing {run_id}")
    deadline = time.monotonic() + wait_max
    with open(folder / "log", encoding="utf-8", errors="replace") as log:
        while True:
            running = alive(folder)  # before the result: a run writes its result, then ends
            result = read_json(folder / "result.json")
            print(log.read(), end="", flush=True)
            if result:
                return result["exit"]
            if not running:
                run = read_json(folder / "run.json")
                sha = run["sha"]
                if run["kind"] != "revert" and repo.contains(REF, sha):
                    print(f"LANDED: {sha[:9]} is on {BRANCH} (land.sh ended before it could say so)")
                    return EXIT_OK
                print(f"NOT LANDED, {BRANCH} is unchanged: land.sh ended halfway. Run the same command again")
                return EXIT_INFRA
            if time.monotonic() >= deadline:
                print(f"still running: tools/herdr/land.sh wait {run_id}")
                return EXIT_RUNNING
            time.sleep(0.2)


def branch_of(repo: Repo, sha: str) -> str:
    """The agents/ branch a landing of [sha] is for: the current worktree's, else the only one that holds it."""
    holders = repo.git("for-each-ref", "--contains", sha, "--format=%(refname:short)", "refs/heads/agents/").split()
    here = repo.git("symbolic-ref", "--short", "-q", "HEAD", at=repo.cwd, ok=(0, 1)).strip()
    if here in holders or len(holders) == 1:
        return here if here in holders else holders[0]
    if holders:
        raise Refused(EXIT_USAGE, f"{sha[:9]} is on {', '.join(holders)}: run land.sh from the worktree of the one that lands it")
    raise Refused(EXIT_USAGE, f"{sha[:9]} is on no agents/<domain> branch: commit it there first")


def need_landing(repo: Repo) -> None:
    if not repo.tip():
        raise Refused(EXIT_USAGE, f"there is no branch {BRANCH} yet: the lead creates it with land.sh start")


def submit(repo: Repo, rev: str, fix: bool, wait_max: float) -> int:
    """land.sh <commit>"""
    need_landing(repo)
    sha = repo.commit(rev, at=repo.cwd)  # HEAD is the caller's, not the main checkout's
    if not sha:
        raise Refused(EXIT_USAGE, f"'{rev}' is not a commit")
    if repo.contains(REF, sha):
        undone = next((w for w in landed(repo) if w["sha"] == sha and w["reverted"]), None)
        if undone:
            raise Refused(EXIT_USAGE, f"{sha[:9]} landed and was reverted by {undone['reverted'][:9]}. To land it again: git merge "
                                      f"{BRANCH}, git revert {undone['reverted'][:9]} (this brings your work back), fix it, "
                                      "commit, land the new commit")
        print(f"{sha[:9]} is already on {BRANCH}")
        return EXIT_OK
    branch = branch_of(repo, sha)
    if stopped(repo, fix):
        raise Refused(EXIT_STOPPED, stopped(repo))
    return launch(repo, "work", sha, branch, fix, wait_max)


def submit_revert(repo: Repo, rev: str, wait_max: float) -> int:
    """land.sh revert <merge>; the stop does not hold it: a revert is how a red batch turns green."""
    need_landing(repo)
    sha = repo.commit(rev)
    work = next((w for w in landed(repo) if sha and sha in (w["commit"], w["sha"])), None)
    if not work or work["reverted"]:
        raise Refused(EXIT_USAGE, f"'{rev}' is not a landing that land.sh status lists" + (" as still in" if work else ""))
    return launch(repo, "revert", work["commit"], work["branch"], True, wait_max)


def submit_master(repo: Repo, wait_max: float) -> int:
    """land.sh master: the newest of the local master and origin's (as last fetched)."""
    need_landing(repo)
    local, remote = repo.commit(MASTER), repo.commit(f"refs/remotes/origin/{MASTER}")
    sha = local if not remote or (local and repo.contains(local, remote)) else remote
    if repo.contains(REF, sha):
        print(f"{BRANCH} already holds {MASTER} ({sha[:9]})")
        return EXIT_OK
    return launch(repo, "master", sha, MASTER, True, wait_max)


def launch(repo: Repo, kind: str, sha: str, branch: str, fix: bool, wait_max: float) -> int:
    """Starts a landing in the background and waits for it."""
    clear_old(repo)
    run_id = f"{time.strftime('%m%d-%H%M%S')}-{branch.rsplit('/', 1)[-1]}-{secrets.token_hex(2)}"
    folder = repo.state / "runs" / run_id
    write_json(folder / "run.json", {"id": run_id, "kind": kind, "sha": sha, "branch": branch, "fix": fix, "at": time.time()})
    with open(folder / "alive", "w") as held, open(folder / "log", "w") as log:
        fcntl.flock(held, fcntl.LOCK_EX)
        subprocess.Popen([sys.executable, "-B", str(Path(__file__).resolve()), "run", run_id], cwd=repo.main,
                         stdin=subprocess.DEVNULL, stdout=log, stderr=log, start_new_session=True, pass_fds=(held.fileno(),))
    what = {"work": f"{sha[:9]} of {branch}", "revert": f"revert of {sha[:9]}", "master": f"{MASTER} {sha[:9]}"}[kind]
    print(f"landing {run_id}: {what}", flush=True)
    return wait(repo, run_id, wait_max)


def clear_old(repo: Repo) -> None:
    for folder in [*(repo.state / "runs").glob("*"), *(repo.state / "tools").glob("*")]:
        with contextlib.suppress(OSError):
            if folder.stat().st_mtime < time.time() - KEEP_S and not (folder.parent.name == "runs" and alive(folder)):
                shutil.rmtree(folder, ignore_errors=True)


def landed(repo: Repo, tip: str = REF) -> list[dict]:
    """The landings on [tip] and not on master (local or origin's), oldest first. "reverted": the commit that took one
    off again, or empty."""
    known = [f"^{r}" for r in (f"refs/heads/{MASTER}", f"refs/remotes/origin/{MASTER}") if repo.commit(r)]
    fields = ["%H", "%ct", "%b", *(f"%(trailers:key={k},valueonly,separator=%x20)" for k in
                                   ("Landed-From", "Landed-Commit", "Landed-Task", "Reverted-Landing"))]
    out = repo.git("log", "--reverse", "--topo-order", "-z", "--format=" + "%x1f".join(fields), tip, *known)
    steps = set(repo.git("ls-tree", "--name-only", tip, "docs/testing/").split())
    found: dict[str, dict] = {}
    for entry in filter(None, out.split("\0")):
        commit, at, body, branch, sha, tasks, undone = entry.split("\x1f")
        if undone.strip() in found:
            found[undone.strip()]["reverted"] = commit
        if sha.strip():
            ids = tasks.split()
            found[commit] = {"commit": commit, "at": int(at), "branch": branch.strip(), "sha": sha.strip(), "tasks": ids,
                             "subjects": [s[2:] for s in body.splitlines() if s.startswith("- ")],
                             "testing": [p for p in (f"docs/testing/{t}.md" for t in ids) if p in steps], "reverted": ""}
    return list(found.values())


def status(repo: Repo, as_json: bool) -> int:
    tip = repo.tip()
    runs = [read_json(f / "run.json") for f in sorted((repo.state / "runs").glob("*"))
            if not (f / "result.json").exists() and alive(f)]
    current = read_json(repo.state / "current.json").get("id")
    running = [{**{k: r[k] for k in ("id", "sha", "branch", "at")}, "state": "landing" if r["id"] == current else "waiting"}
               for r in runs if r]
    stop = {"reason": "", **read_json(repo.state / "stop.json")} if stopped(repo) else None
    works = landed(repo) if tip else []
    if as_json:
        print(json.dumps({"landing": tip or None, "master": repo.commit(MASTER) or None, "worktree": str(repo.worktree),
                          "stop": stop, "running": running, "landed": works}, indent=1))
        return EXIT_OK
    if not tip:
        print(f"there is no branch {BRANCH} yet: the lead creates it with land.sh start")
        return EXIT_OK
    print(f"{BRANCH} is at {tip[:9]}; {stopped(repo) or 'landings are open'}")
    for r in running:
        print(f"  {r['state']}: {r['id']} ({r['sha'][:9]} of {r['branch']}, since {clock(r['at'])})")
    print(f"{len(works)} landing(s) not on {MASTER}:" if works else f"nothing on {BRANCH} that is not on {MASTER}")
    for w in works:
        print(f"  {w['commit'][:9]} {clock(w['at'])} {', '.join(w['tasks']) or 'no task ID'} from {w['branch']} ({w['sha'][:9]})"
              + (f", reverted by {w['reverted'][:9]}" if w["reverted"] else ""))
    return EXIT_OK


def start(repo: Repo) -> int:
    with open(repo.state / "lock", "a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        if not repo.tip():
            master = repo.commit(MASTER)
            if not master:
                raise Refused(EXIT_USAGE, f"there is no branch {MASTER}")
            repo.git("update-ref", "-m", "land: start", REF, master, "")
            print(f"created the branch {BRANCH} at {master[:9]}")
        repo.ready_worktree(repo.tip(), lock.fileno())
    print(f"{BRANCH} is at {repo.tip()[:9]}, its worktree is {repo.worktree} (detached; never work in it)")
    return EXIT_OK


def main(argv: list[str]) -> int:
    if not argv or argv[0] in ("-h", "--help", "help"):
        print(USAGE)
        return EXIT_OK if argv else EXIT_USAGE
    repo = Repo(Path.cwd())
    repo.state.mkdir(parents=True, exist_ok=True)
    use_landing_tools(repo, argv)
    words, wait_max, i = [], 540.0, 0
    while i < len(argv):
        if argv[i] == "--wait-max" and i + 1 < len(argv):
            try:
                wait_max = float(argv[i + 1])
            except ValueError:
                raise Refused(EXIT_USAGE, "--wait-max takes a number of seconds")
            i += 1
        else:
            words.append(argv[i])
        i += 1
    match words:
        case ["run", run_id]:
            return run_landing(repo, run_id)
        case ["wait", run_id]:
            return wait(repo, run_id, wait_max)
        case ["status"] | ["status", "--json"]:
            return status(repo, len(words) == 2)
        case ["revert", merge]:
            return submit_revert(repo, merge, wait_max)
        case ["master"]:
            return submit_master(repo, wait_max)
        case ["start"]:
            return start(repo)
        case ["stop", reason] if reason.strip():
            write_json(repo.state / "stop.json", {"reason": reason, "at": time.time()})
            print(f"{stopped(repo)}\nallow them again with land.sh resume")
            return EXIT_OK
        case ["resume"]:
            (repo.state / "stop.json").unlink(missing_ok=True)
            print("landings are open")
            return EXIT_OK
        case [rev] | [rev, "--fix"] | ["--fix", rev] if not rev.startswith("-") and rev not in ("stop", "revert", "wait", "run"):
            return submit(repo, rev, "--fix" in words, wait_max)
    print(USAGE)
    return EXIT_USAGE


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except Refused as e:
        print(f"refused: {e}")
        sys.exit(e.code)
