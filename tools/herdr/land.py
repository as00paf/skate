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
  2. takes the landings that wait too into its group: they share one check and one move of landing (TLG-187)
  3. takes local master over when it moved (tracker commits, or a merged batch); fast-forward when possible
  4. merges the commits, one merge commit each; refuses a conflict, except in GENERATED docs, which their tests rewrite.
     A commit that a later one of the group contains gets no merge of its own. Refuses one that changes the task tracker
     or puts files back to what they were before a recent landing (undone, TLG-198), unless --undo names that landing
  5. build.sh land, one job: compiles every main and test class, runs the guards, the quick tests of generated files and
     string tables (QUICK) and the test classes the change affects (affected_tests), at most BUDGET_S seconds of them per
     commit and module, without the slowest (times.json). Only a change to them adds a compile of :android or of the
     online service
  6. moves landing, unless the stop was set meanwhile. When a shared check is red, each commit is checked again alone,
     so a red one is named and the others land
Left to the batch's CI: GPU tests, the full suite, lint (each agent's build.sh check ran it on the same files) and the
:android compile after an engine change.

The tools that run are landing's own (tools/herdr of its tip, copied to the state folder), whatever version the agent's
worktree holds.

State: ~/.skate-landing/<repo>-<hash>/ (SKATE_LANDING_HOME replaces ~/.skate-landing): lock (flock: the kernel frees it
when its holder dies), times.json (the seconds each test class took last), current.json (the landing in progress), stop.json, runs/<id>/ (kept a week), tools/<tree>/.
"""
from __future__ import annotations

import contextlib
import fcntl
import fnmatch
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

USAGE = """usage: tools/herdr/land.sh <commit> [--fix] [--undo <merge>]...
                                          land this commit of your agents/<domain> branch, with all it contains
  land.sh wait <id> [--wait-max S]        wait for a landing that still runs (exit 75)
  land.sh status [--json]                 the stop, running landings, and what is on landing and not on master
  land.sh stop "<reason>" | resume        block landings while a batch is red; allow them again (lead, integrator)
  land.sh revert <merge>                  take one landing off again, by its merge commit in status (lead, integrator)
  land.sh master                          take over what master has and landing lacks, e.g. a merged batch
  land.sh start                           create the branch landing from master, and its worktree (lead, once)
options: --fix lands although the stop is set: only for the fix of the red batch, when the lead says so
         --undo <merge> lands although the commit puts files back to what they were before that landing: only when you mean to
         --wait-max SECONDS (default 540; then exit 75, the landing goes on: land.sh wait <id>)
Your worktree is not read or changed: uncommitted work may stay in it.
exit: 0 landed, 1 not landed: a conflict, undone work or a red check (your commit), 2 refused, 3 stopped, 69 builder down,
      70 the build host or land.sh failed (not your code), 75 still running"""

EXIT_OK, EXIT_RED, EXIT_USAGE, EXIT_STOPPED, EXIT_DOWN, EXIT_INFRA, EXIT_RUNNING = 0, 1, 2, 3, 69, 70, 75
EXIT_JOLT = builder.EXIT_JOLT  # of build.sh: only tests that met Windows' block of joltjni.dll failed (TLG-205)
BRANCH, MASTER = "landing", "master"
REF = f"refs/heads/{BRANCH}"
SELF_ENV = "SKATE_LAND_TOOLS"  # set once landing's own copy of the tools runs
KEEP_S = 7 * 24 * 3600
BUDGET_S = 180   # seconds of test time, by times.json, per commit (twice that for a shared check) in each module, which runs
                 # its tests one after another, beside the other modules': the rest is CI's
UNKNOWN_S = 2    # of a test class that times.json does not hold
TESTS_CHARS = 6800  # of all --tests options together: Windows caps a command line at 8191
SLOW_S = 60      # a test class that took longer last time runs only when it changed or is <changed name>Test
COMMON_NAME = 8  # a name more test classes than this mention says nothing: only the tests named after it count
PLAYED = 20      # when more tests than this mention a template, a change of its script runs only those of the package templates
TRACKER = (".issues/", "docs/backlog-archive.md")  # train.py: no build or guard reads these
RECENT = 100     # merges on landing, with the takeovers of master, that a landing must not undo: two days or so
TASK_ID = re.compile(r"\b[A-Z][A-Z0-9]*-\d+[a-z]?\b")

# Docs a test rewrites when they are stale: {path or folder/: (that test class, whether the whole file is generated)}
GENERATED = {
    "docs/cli.md": ("com.pafoid.skate.cli.CliDocsTest", True),
    "tools/mcp/README.md": ("com.pafoid.skate.mcp.McpDocsTest", True),
    "docs/ai-kit/": ("com.pafoid.skate.templates.AiKitSyncTest", True),
    "docs/scripting-api.md": ("com.pafoid.skate.engine.scripting.ScriptingApiDocTest", False),
}
# What no name in the code shows (TLG-203). Test sources are fnmatch patterns on their paths, where * also matches /.
# Quick tests of generated files and tables: every landing that builds runs them, whatever changed
QUICK = ("*/CliDocsTest.kt", "*/McpDocsTest.kt", "*/AiKitSyncTest.kt", "*/ScriptingApiDocTest.kt", "*/StringTablesTest.kt",
         "*/SkatingDocTest.kt", "*/TemplateScenariosTest.kt")
# (changed path, the tests that read or play it)
READERS = [(re.compile(path), tests) for path, tests in (
    (r"^assets/Animations/|/defaults/clips/", ("*/assets/defaults/clips/*Test.kt",)),
    (r"^assets/Animations/Parkour/|/gameplay/traversal/|/defaults/clips/MixamoParkour|/templates/Parkour|^src/main/resources/templates/parkour/",
     ("*/templates/Parkour*Test.kt",)),
    (r"^assets/Animations/(?:Skate/|[^/]+$)|^assets/Data/[^/]+\.character\.json$|/gameplay/skate/",
     ("*/engine/gameplay/skate/*Test.kt", "*/templates/MainScene*Test.kt", "*/templates/Skate*Test.kt")),
    (r"^assets/Models/|/AppearanceSystem\.kt$|/gameplay/appearance/", ("*/Appearance*Test.kt", "*/JimboModelTest.kt")),
    (r"^assets/Sounds/", ("*/DesktopDecodersTest.kt", "*/EngineSoundReferencesTest.kt")),
)]
# The Skate template's scenarios, and the changed paths after which they run, however long they take
SCENARIOS = "*/SkateScenariosTest.kt"
PLAYED_BY_SCENARIOS = re.compile(
    r"^engine-runtime/src/main/.*/engine/(?:animation|gameplay|input|physics3d|ecs/(?:components|systems))/|/defaults/clips/|"
    r"^assets/Animations/|^assets/Models/james\.glb$|^assets/Data/[^/]+\.character\.json$|/templates/SkateGameTemplate\.kt$|"
    r"^src/main/resources/templates/skate/")
CODE = re.compile(r"\.(?:kt|kts|java|gradle)$|^gradle/|^gradle\.properties$|^buildSrc/")
ANDROID_READS = re.compile(r"^android/|\.gradle(?:\.kts)?$|^gradle/|^gradle\.properties$")
ONLINE = "services/online/"
RESOURCE = re.compile(r"^assets/|/src/\w+/resources/|^src/\w+/resources/")
TEMPLATES = "src/main/kotlin/com/pafoid/skate/templates/"
TEMPLATE_FILE = re.compile(r"^src/main/resources/templates/(?!ai/)")
MODIFIERS = r"(?:(?:public|internal|open|abstract|final|sealed|data|enum|value|inline|annotation|expect|actual|suspend|" \
            r"operator|infix|tailrec|const|lateinit|fun)\s+)*"
DECLARATION = re.compile(rf"^(?:@\S+\s+)*{MODIFIERS}(?:(?:class|interface|object|typealias)\s+(\w+)"
                         rf"|fun\s+(?:<[^>\n]+>\s*)?(?:[\w.<>?, ]+\.)?(\w+)\s*\()", re.M)
MEMBER = re.compile(r"^([ \t]+)(?:@\S+\s+)*((?:(?:public|private|protected|internal|open|abstract|final|override|suspend|inline|operator|"
                    r"infix|tailrec)\s+)*)fun\s+(?:<[^>\n]+>\s*)?(?:[\w.<>?, ]+\.)?(\w+)\s*\(")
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
        left = subprocess.run(["bash", builder.GIT, "status", "--porcelain"], cwd=path, capture_output=True, text=True)
        if left.returncode == 0 and not left.stdout:  # as nearly always; the two commands below take a minute on /mnt/c
            self.git("checkout", "-q", "-f", "--detach", commit, at=path, lock=lock)
            return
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


# --------------------------------------------------------------------------------------- work that a commit undoes (TLG-198)

def raw_changes(out: str) -> list[tuple[str, str, str]]:
    """[(path, blob before, blob after)] of `git diff --raw --no-abbrev -z`; the old path of a renamed file is left out."""
    fields, found = iter(out.split("\0")), []
    for head in fields:
        if head.startswith(":"):
            _, _, old, new, kind = head.split(" ")
            path = next(fields)
            found.append((next(fields) if kind[0] == "R" else path, old, new))
    return found


def tracker_changes(repo: Repo, ours: str, merged: str) -> list[str]:
    """The task tracker's files that [merged] changes on [ours] to something that master does not have either."""
    paths = {p for p in repo.changed(ours, merged) if p.startswith(TRACKER)}
    for master in (f"refs/heads/{MASTER}", f"refs/remotes/origin/{MASTER}"):
        if paths and repo.commit(master):
            paths &= set(repo.changed(master, merged))
    return sorted(paths)


def undone(repo: Repo, ours: str, merged: str, sha: str) -> dict[str, tuple[str, list[str]]]:
    """{a merge on [ours]: (its subject, the files that [merged], the merge of [sha], puts back to what they were before it)},
    newest first. Left out: the tracker, generated docs, moved files, and the files of a commit that one of [sha]'s own
    commits says it reverts."""
    now = {path: new for path, _, new in raw_changes(repo.git("diff", "--raw", "--no-abbrev", "-M", "-z", ours, merged))
           if not path.startswith(TRACKER) and not (generated_by(path) and GENERATED[generated_by(path)][1])}
    for reverted in set(re.findall(r"This reverts commit ([0-9a-f]{7,40})", repo.git("log", "--format=%B", sha, f"^{ours}"))):
        if repo.commit(f"{reverted}^"):
            for path in repo.changed(f"{reverted}^", reverted):
                now.pop(path, None)
    if not now:
        return {}
    log = repo.git("log", "-n", str(RECENT), "--topo-order", "-z", "--format=%x01%H %s", "--raw", "--no-abbrev", "--no-renames",
                   "--diff-merges=first-parent", "-E", "--grep=^Landed-Commit: ", "--grep=^Reverted-Landing: ",
                   f"--grep=^Merge {MASTER} into {BRANCH}$", ours)
    found: dict[str, tuple[str, list[str]]] = {}
    for entry in log.split("\x01")[1:]:
        head, _, changes = entry.partition("\0")
        merge, _, subject = head.partition(" ")
        paths = [path for path, old, _ in raw_changes(changes.lstrip("\n")) if now.get(path) == old]
        if paths:
            found[merge] = (subject, paths)
            for path in paths:
                del now[path]
    return found


# ------------------------------------------------------------------------------------------------- what to check

def generated_by(path: str) -> str:
    """The entry of GENERATED that [path] belongs to, or empty."""
    return next((g for g in GENERATED if path == g or (g.endswith("/") and path.startswith(g))), "")


def matching(paths, patterns) -> list[str]:
    return sorted(p for p in paths if any(fnmatch.fnmatchcase(p, pattern) for pattern in patterns))


def touches(path: re.Pattern, changed: list[str]) -> bool:
    """Whether one of the [changed] files that are no test sources matches [path]."""
    return any(path.search(p) for p in changed if not re.search(r"(?:^|/)src/\w*[tT]est\w*/", p))


def readers(changed: list[str], tests) -> list[str]:
    """The [tests] that READERS lists for what [changed]."""
    return matching(tests, {t for path, patterns in READERS if touches(path, changed) for t in patterns})


def always(changed: list[str], tests) -> list[str]:
    """The [tests] to run first and whatever they take, apart from the changed ones."""
    return matching(tests, QUICK) + matching(tests, [SCENARIOS] if touches(PLAYED_BY_SCENARIOS, changed) else [])


def grep(repo: Repo, *args: str, at: list[str] | None = None) -> list[str]:
    """git grep in the test sources of the landing worktree, or in the folders [at]. The herd's git runs it in Windows git:
    a second or two, where reading 1,400 files on /mnt/c, or their blobs, takes minutes."""
    sources = at or [src for project, src in builder.TEST_PROJECTS + builder.PATTERN_PROJECTS if project != ":guards"]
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


def text_readers(repo: Repo, changed: list[str], tests: set[str]) -> set[str]:
    """The [tests] that name a changed main source, or a folder above it, by its path: they read it as text (TLG-207)."""
    main = [p for p in changed if "src/main/kotlin/" in p]
    found = (line.partition(":") for line in grep(repo, "-o", "-E", '"[a-z/-]*src/main/kotlin/[^"$]*"')) if main else ()
    return {test for test, _, path in found if test in tests and any(f"{p}/".startswith(path.strip('"/') + "/") for p in main)}


def changed_members(repo: Repo, tip: str, path: str, text: str) -> set[str]:
    """The member functions of [path] whose lines changed since [tip], by name; for a private one, the functions of the
    file that use it."""
    lines, touched = text.splitlines(), set()
    for m in re.finditer(r"^@@ -\S+ \+(\d+)(?:,(\d+))? @@", repo.git("diff", "-U0", "--no-renames", tip, "HEAD", "--", path,
                                                                     at=repo.worktree), re.M):
        first, count = int(m.group(1)), int(m.group(2) or 1)
        touched.update(range(first - 1, first - 1 + max(count, 1)))
    members = []  # (name, private, first line, line after the last)
    for i, line in enumerate(lines):
        if m := MEMBER.match(line):
            indent, end = m.group(1), i + 1
            while end < len(lines) and (not lines[end].strip() or lines[end].startswith((indent + " ", indent + "\t", indent + ")"))):
                end += 1
            members.append((m.group(3), "private" in m.group(2), i, end + lines[end:end + 1].count(indent + "}")))
    todo = [m for m in members if not touched.isdisjoint(range(m[2], m[3]))]
    seen = set(todo)
    for name, private, _, _ in todo:
        users = [m for m in members if private and m not in seen and re.search(rf"\b{name}\b", "\n".join(lines[m[2]:m[3]]))]
        seen.update(users)
        todo += users
    return {name for name, private, _, _ in seen if not private}


def template_tests(repo: Repo, changed: list[str], tests: set[str]) -> list[str]:
    """The [tests] that play a changed script or other file of a project template (TLG-196), which they never name: those that
    mention a type of the template source that names the file, of the one template that uses that type (SkateHud's is
    SkateGameTemplate), or of a test helper that mentions one of these."""
    def mention(names: set[str], *at: str) -> set[str]:
        return set(grep(repo, "-l", "-w", "-F", *(a for n in sorted(names) for a in ("-e", n)), at=list(at) or None)) if names else set()

    def types(paths: set[str]) -> set[str]:
        return {m.group(1) for p in paths for m in DECLARATION.finditer((repo.worktree / p).read_text(encoding="utf-8", errors="replace"))
                if m.group(1)}
    found: list[str] = []
    for name in sorted({p.rsplit("/", 1)[-1] for p in changed if TEMPLATE_FILE.search(p)}):
        sources = mention({name}, TEMPLATES)
        names = types(sources)
        users = {p for p in mention(names, TEMPLATES) if p.endswith("Template.kt")}
        if len(users) == 1:
            names |= types(users)
        paths = mention(names)
        played = (paths | mention(types({p for p in paths - tests if not p.endswith("Test.kt")}))) & tests
        beside = {p for p in played if "/skate/templates/" in p}
        found += sorted(beside) + (sorted(played - beside) if len(played) <= PLAYED else [])
    return found


def affected_tests(repo: Repo, tip: str, changed: list[str], budget: float = BUDGET_S) -> tuple[list[str], int]:
    """(the test classes to run for what [changed] since [tip] on the landing worktree, how many more files of them were
    left out). In this order: QUICK and SCENARIOS, changed test classes, <changed name>Test, READERS and text_readers, tests that play a changed template
    file (template_tests), tests that mention a changed member function and a type of its file, however common that type
    is (TLG-189; a function with a common name must be called, `.name(`, and few tests may do both: TLG-190), other tests named after a changed file or a type it declares, tests that mention
    a name a changed file declares (rare names only) or a changed resource's file name. The first three always run; the
    others while the [budget] seconds of their module last, a slow one, which starts whole editors, never."""
    tests = test_files(repo)
    code = [p for p in changed if p.endswith((".kt", ".java")) and (repo.worktree / p).is_file()]
    files = sorted({p.rsplit("/", 1)[-1] for p in changed if RESOURCE.search(p)})
    names: set[str] = set()
    stems: set[str] = set()
    members: list[tuple[str, set[str]]] = []
    for path in code:
        if path not in tests:
            text = (repo.worktree / path).read_text(encoding="utf-8", errors="replace")
            types = {m.group(1) for m in DECLARATION.finditer(text) if m.group(1)}
            stems |= types | {path.rsplit("/", 1)[-1].rsplit(".", 1)[0]}
            names |= types | {m.group(2) for m in DECLARATION.finditer(text) if m.group(2)}
            if types and "src/main/" in path:
                members += [(m, types) for m in sorted(changed_members(repo, tip, path, text))]
    mentions: dict[str, set[str]] = {}
    for words, options in ((sorted(names | {m for m, _ in members}), ["-o", "-w", "-F"]), (files, ["-o", "-F"])):
        for i in range(0, len(words), 400):  # Windows caps the length of a command line
            for line in grep(repo, *options, *(a for w in words[i:i + 400] for a in ("-e", w))):
                path, _, name = line.partition(":")
                if path in tests:
                    mentions.setdefault(name, set()).add(path)

    def named(path: str) -> bool:
        cls = path.rsplit("/", 1)[-1].rsplit(".", 1)[0]
        return any(re.fullmatch(re.escape(s) + r"(?:[A-Z]\w*)?Tests?", cls) for s in stems)

    def rare(found: list[set[str]]) -> list[str]:
        return [p for v in sorted((v for v in found if len(v) <= COMMON_NAME), key=lambda v: (len(v), sorted(v))) for p in sorted(v)]
    order = always(changed, tests) + [p for p in changed if p in tests]
    order += sorted(p for p in tests if re.sub(r"Tests?$", "", p.rsplit("/", 1)[-1].rsplit(".", 1)[0]) in stems)
    sure = set(order)
    times = read_json(repo.state / "times.json")

    def seconds(path: str) -> float:
        return sum(times.get(c, UNKNOWN_S) for c in test_classes(repo, path))
    order += sorted({*readers(changed, tests), *text_readers(repo, changed, tests)}, key=seconds)
    order += template_tests(repo, changed, tests)
    common = sorted({m for m, _ in members if len(mentions.get(m, ())) > COMMON_NAME})
    calls: dict[str, set[str]] = {}
    for i in range(0, len(common), 400):
        for line in grep(repo, "-o", "-E", rf"\.({'|'.join(common[i:i + 400])}) *[({{]"):
            path, _, call = line.partition(":")
            if path in tests:
                calls.setdefault(call.strip(". ({"), set()).add(path)
    order += rare([(calls if m in calls else mentions).get(m, set()) & set().union(*(mentions.get(t, ()) for t in types))
                   for m, types in members if m in calls or m not in common])
    order += sorted(p for p in tests if named(p))
    order += rare([v for n, v in mentions.items() if n in names or n in files])
    order = list(dict.fromkeys(order))
    picked: list[str] = []
    ran = chars = 0
    spent: dict[str, float] = {}
    for path in order:
        classes = test_classes(repo, path)
        module = path.partition("src/")[0]
        took, length = seconds(path), sum(len(f"--tests {c} ") for c in classes)
        if chars + length <= TESTS_CHARS and (path in sure or (took <= SLOW_S and spent.get(module, 0) + took <= budget)):
            picked += [c for c in classes if c not in picked]
            ran, chars = ran + 1, chars + length
            spent[module] = spent.get(module, 0) + took
    return picked, len(order) - ran


def keep_times(repo: Repo, since: float) -> None:
    """Notes how long each test class took that ran after [since], a nested class with its outer one."""
    took: dict[str, float] = {}
    for project, _ in builder.TEST_PROJECTS + builder.PATTERN_PROJECTS:
        for path in (repo.worktree / project.strip(":").replace(":", "/") / "build/test-results/test").glob("*.xml"):
            with contextlib.suppress(OSError):
                if path.stat().st_mtime >= since:
                    with open(path, encoding="utf-8", errors="replace") as f:
                        m = re.search(r'<testsuite name="([\w.]+)[^"]*".*? time="([\d.]+)"', f.read(2000))
                    if m:
                        took[m.group(1)] = took.get(m.group(1), 0) + float(m.group(2))
    if took:
        write_json(repo.state / "times.json", {**read_json(repo.state / "times.json"), **took})


# --------------------------------------------------------------------------------------------------- one landing

class Landing:
    """The landings [runs] that share a check; the first one's process does the work and answers for all of them."""
    def __init__(self, repo: Repo, runs: list[dict], lock: int):
        self.repo, self.runs, self.lock = repo, runs, lock
        self.untested: list[str] = []  # the Jolt test classes that the last build could not run (TLG-205)

    def say(self, text: str) -> None:
        """Adds [text] to the log of each run, which its agent reads."""
        for run in self.runs:
            with open(self.repo.state / "runs" / run["id"] / "log", "a", encoding="utf-8", errors="replace") as log:
                log.write(text + "\n")

    def answer(self, runs: list[dict], code: int, text: str) -> None:
        """Ends [runs] with this result."""
        Landing(self.repo, runs, self.lock).say(text)
        for run in runs:
            write_json(self.repo.state / "runs" / run["id"] / "result.json", {"exit": code, "text": text, "at": time.time()})

    def refuse(self, runs: list[dict], e: Refused) -> None:
        self.answer(runs, e.code, f"NOT LANDED, {BRANCH} is unchanged: {e}")

    def current(self, job: str = "") -> None:
        write_json(self.repo.state / "current.json", {"id": self.runs[0]["id"], "ids": [r["id"] for r in self.runs], "job": job})

    def recover(self) -> None:
        """Ends what a landing that died before its end left running. Its merge was never on landing, or is there whole."""
        path = self.repo.state / "current.json"
        if not path.exists():
            return
        old = read_json(path)
        self.say(f"recovering: landing {old.get('id', '?')} ended halfway; {BRANCH} is whole at {self.repo.tip()[:9]}")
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
            if line.startswith("Jolt untested: "):
                self.untested = line.split(": ", 1)[1].strip().split(", ")
            if line.startswith("DONE line:"):
                continue  # for an agent's own check
            self.say("  " + line.rstrip("\n"))
            m = re.match(r"job (\S+) submitted$", line.strip())
            if m:
                job = m.group(1)
                self.current(job)
        return proc.wait(), job

    def build(self, *args: str) -> int:
        self.say(f"== build.sh {' '.join(args)}")
        self.untested = []
        began = time.monotonic()
        code, job = self.client(*args)
        while code == EXIT_RUNNING and job:
            code, _ = self.client("wait", job)
        self.current()
        self.say(f"   {time.monotonic() - began:.0f} s")
        return code

    def must_pass(self, what: str, *args: str) -> None:
        self.passed(what, self.build(*args))

    def passed(self, what: str, code: int) -> None:
        if code == EXIT_RED:
            raise Refused(EXIT_RED, f"{what} failed on your commit merged with {BRANCH} (above). To see it in your own "
                                    f"worktree: git merge {BRANCH}. Fix it on your branch, commit, land the new commit")
        if code != EXIT_OK:
            raise Refused(code if code in (EXIT_DOWN, EXIT_INFRA) else EXIT_INFRA,
                          f"{what} could not run (build.sh exit {code}): not your code; land the same commit again later")

    def checked(self, code: int) -> list[str]:
        """Refuses a check that is not green; the Jolt test classes that Windows kept from running, which CI runs."""
        if code == EXIT_JOLT and self.untested:
            self.say(f"Windows blocked joltjni.dll; everything else is green. Left to CI: {', '.join(self.untested)}")
            return self.untested
        self.passed("the check", code)
        return []

    def with_untested(self, commit: str, classes: list[str]) -> str:
        """[commit] with trailers that name the Jolt test [classes] its check could not run, and the commits it is for."""
        if not classes or any(r["sha"] == commit for r in self.runs):  # master's own commit, which CI tested
            return commit
        git = self.repo.git
        trailers = [f"Jolt-Untested: {c}" for c in classes] + [f"Jolt-Untested-In: {r['sha']}" for r in self.runs]
        text = git("interpret-trailers", "--no-divider", *(a for t in trailers for a in ("--trailer", t)),
                   stdin=git("log", "-1", "--format=%B", commit).strip() + "\n")
        parents = git("rev-parse", f"{commit}^@").split()
        return git("commit-tree", f"{commit}^{{tree}}", *(a for p in parents for a in ("-p", p)), "-F", "-", stdin=text).strip()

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
        stale = {generated_by(p) for p in conflicts}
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
        """Runs the tests that rewrite [docs]; the commit with what they wrote."""
        names = sorted(docs)
        self.say(f"regenerating {', '.join(names)}: both sides changed them")
        code = self.build("test", *(a for g in names for a in ("--tests", GENERATED[g][0])))
        new = self.with_rewritten(commit, names)
        if code == EXIT_RED and new == commit:
            raise Refused(EXIT_RED, f"the tests of the generated docs failed on your commit merged with {BRANCH} (above)")
        if code not in (EXIT_OK, EXIT_RED):
            raise Refused(code if code in (EXIT_DOWN, EXIT_INFRA) else EXIT_INFRA, f"build.sh test ended with exit {code}")
        return new

    def with_rewritten(self, commit: str, docs) -> str:
        """[commit] with what the tests wrote to the generated [docs] in the landing worktree, or [commit] itself."""
        wt, git = self.repo.worktree, self.repo.git
        present = [g for g in docs if git("ls-files", "--", g, at=wt)]
        if present:
            git("add", "-A", "--", *present, at=wt, lock=self.lock)
        rewritten = git("diff", "--cached", "--name-only", at=wt).split()
        if not rewritten:
            return commit
        self.say(f"  regenerated: {', '.join(rewritten)} (their failures above only say they were stale; they are checked again)")
        parents = git("rev-parse", f"{commit}^@").split()
        new = git("commit-tree", git("write-tree", at=wt).strip(), *(a for p in parents for a in ("-p", p)), "-F", "-",
                  stdin=git("log", "-1", "--format=%B", commit)).strip()
        git("reset", "-q", "--soft", new, at=wt, lock=self.lock)
        return new

    def message(self, tip: str, run: dict) -> str:
        """The merge message; `status` reads its trailers. A commit whose patch [tip] holds under another hash is not
        listed, nor its task: that work landed before."""
        sha, branch = run["sha"], run["branch"]
        new = set(self.repo.git("rev-list", sha, f"^{tip}", *([f"^{MASTER}"] if self.repo.commit(MASTER) else [])).split())
        log = [line.split(" ", 1) for line in self.repo.git("log", "--reverse", "--no-merges", "--cherry-pick", "--right-only",
                                                            "--format=%H %s", f"{tip}...{sha}").splitlines()]
        log = [subject for commit, subject in log if commit in new]
        tasks = list(dict.fromkeys(t for s in log for t in TASK_ID.findall(s.split(":", 1)[0]) if ":" in s))
        self.say("\n".join([f"landing {sha[:9]} of {branch}: {', '.join(tasks) or 'no task ID in the commit subjects'}",
                            *(f"  {subject}" for subject in log)]))
        return "\n".join([f"Land {', '.join(tasks) or sha[:9]} from {branch}", "", *(f"- {s}" for s in log), "",
                          f"Landed-From: {branch}", f"Landed-Commit: {sha}", *(f"Landed-Task: {t}" for t in tasks)]) + "\n"

    def land(self) -> None:
        """Lands the runs behind one check and answers each. One that conflicts with another of them gets no answer yet:
        it stays for the next round. When the check is red, the commits are checked again in smaller groups."""
        repo, asked, lead = self.repo, self.runs, self.runs[0]
        self.current()
        try:
            if stopped(repo, lead["fix"]):
                raise Refused(EXIT_STOPPED, stopped(repo))
            tip = repo.tip()
            if not tip:
                raise Refused(EXIT_USAGE, f"there is no branch {BRANCH}")
            if len(asked) > 1:
                self.say(f"{len(asked)} landings share one check: {', '.join(f'{r['sha'][:9]} of {r['branch']}' for r in asked)}")
            merged, stale = self.merge_all(tip)
            if merged != tip:
                merged = self.check(tip, merged, stale)
                if stopped(repo, lead["fix"]):
                    raise Refused(EXIT_STOPPED, f"{stopped(repo)} (set while your green landing ran; land the same commit again later)")
                if REF in repo.worktrees().values():
                    raise Refused(EXIT_INFRA, f"the branch {BRANCH} was checked out in a worktree meanwhile: it must be checked out nowhere")
                what = ", ".join(f"{r['sha'][:9]} from {r['branch']}" for r in self.runs)
                repo.git("update-ref", "-m", f"land: {lead['kind']} {what}", REF, merged, tip, lock=self.lock)
            for run in self.runs:
                self.answer([run], EXIT_OK, f"LANDED: {run['sha'][:9]} is {'off' if run['kind'] == 'revert' else 'on'} {BRANCH} ({merged[:9]})")
        except Refused as e:
            if e.code != EXIT_RED or len(self.runs) < 2:
                self.refuse(self.runs, e)
                return
            for group in self.smaller():
                Landing(repo, group, self.lock).land()

    def contained(self, run: dict) -> list[dict]:
        """The other runs whose commit [run]'s commit contains."""
        return [r for r in self.runs if r["sha"] != run["sha"] and self.repo.contains(run["sha"], r["sha"])]

    def smaller(self) -> list[list[dict]]:
        """The groups to check after a red shared check: each commit that no other one contains, with those it contains.
        When that is one group, the commits below the last one come first, on their own."""
        inside = {r["id"] for run in self.runs for r in self.contained(run)}
        tops = {r["sha"]: r for r in self.runs if r["id"] not in inside}
        groups = [[r for r in self.runs if r["sha"] == sha or r in self.contained(top)] for sha, top in tops.items()]
        if len(groups) == 1:
            groups = [g for g in ([r for r in self.runs if r["id"] in inside], [r for r in self.runs if r["id"] not in inside]) if g]
        if len(groups) == 1:  # one commit, asked for twice
            groups = [[r] for r in self.runs]
        self.say(f"the shared check is red: {len(groups)} checks follow, one commit's work each")
        return groups

    def merge_all(self, tip: str) -> tuple[str, set[str]]:
        """(the merge of every run on [tip], the generated docs to regenerate). [runs] keeps those that are in it."""
        inside = {r["id"]: sum(r in self.contained(o) for o in self.runs) for r in self.runs}
        merged, docs, kept = tip, set(), []
        for run in sorted(self.runs, key=lambda r: inside[r["id"]]):  # a commit that contains another one goes first
            kind = run["kind"]
            if kind == "revert" or not self.repo.contains(merged, run["sha"]):
                try:
                    merged, stale = {"work": self.merge_work, "master": self.merge_master, "revert": self.merge_revert}[kind](merged, run)
                except Refused as e:
                    if e.code != EXIT_RED:
                        raise
                    if merged == tip:
                        self.refuse([run], e)
                    else:
                        self.say(f"{run['sha'][:9]} of {run['branch']} cannot go with the others of this group: it goes next, on its own")
                    continue
                docs |= stale
            kept.append(run)
        self.runs = kept
        return merged, docs

    def merge_work(self, tip: str, run: dict) -> tuple[str, set[str]]:
        """(the merge of an agent's commit into [tip], on top of what master has; the generated docs to regenerate)"""
        repo, sha, ours = self.repo, run["sha"], tip
        master = repo.commit(MASTER)
        if master and not repo.contains(tip, master) and not repo.contains(sha, master):
            ours, _ = self.merge_master(tip, {"sha": master})
        merged, stale, conflicts = self.merge(ours, sha, self.message(ours, run))
        if conflicts:
            raise Refused(EXIT_RED, "conflict with work that landed before yours, in:\n" + "\n".join(f"  {p}" for p in conflicts)
                          + f"\nIn your worktree: git merge {BRANCH}, resolve, run build.sh check, commit, land the new commit")
        self.must_not_undo(ours, merged, run)
        return merged, stale

    def must_not_undo(self, ours: str, merged: str, run: dict) -> None:
        """Refuses a commit made from an older tree, which merges without a conflict and takes others' work off again."""
        tracker = tracker_changes(self.repo, ours, merged)
        works = {m: w for m, w in undone(self.repo, ours, merged, run["sha"]).items() if m not in run.get("undo", [])}
        if not tracker and not works:
            return
        lines = []
        if tracker:
            lines += ["your commit changes the task tracker, which only the lead does, on master:", *(f"  {p}" for p in tracker)]
        for merge, (subject, paths) in works.items():
            lines += [f"your commit puts these files back to what they were before {merge[:9]} ({subject}):", *(f"  {p}" for p in paths)]
        lines += [f"Mostly this is a commit made from an older tree. In your worktree: git merge {BRANCH}, take these files from "
                  f"{BRANCH} (git checkout {BRANCH} -- <file>; git rm one it does not have), make your own changes to them "
                  "again, run build.sh check, commit, land the new commit"]
        if works:
            lines.append("Only if you mean to undo that work: tools/herdr/land.sh "
                         + " ".join([("<new commit>" if tracker else run["sha"][:9]), *(["--fix"] if run["fix"] else []),
                                     *(f"--undo {m[:9]}" for m in [*run.get("undo", []), *works])]))
        raise Refused(EXIT_RED, "\n".join(lines))

    def merge_master(self, tip: str, run: dict) -> tuple[str, set[str]]:
        repo, master = self.repo, run["sha"]
        self.say(f"taking {MASTER} over ({master[:9]})")
        if repo.contains(master, tip):
            return master, set()
        merged, stale, conflicts = self.merge(tip, master, f"Merge {MASTER} into {BRANCH}\n")
        if conflicts:
            raise Refused(EXIT_INFRA, f"{MASTER} conflicts with {BRANCH} in {', '.join(conflicts)}: no agent's commit is at "
                                      f"fault. BLOCKED for the lead: an agent merges {BRANCH} and {MASTER} on its branch, "
                                      "resolves, and lands that")
        return merged, stale

    def merge_revert(self, tip: str, run: dict) -> tuple[str, set[str]]:
        repo, landing = self.repo, run["sha"]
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
        changed = repo.changed(tip, merged)
        if not stale and all(builder.guards_skippable(p) and not generated_by(p) for p in changed):
            self.say(f"{len(changed)} path(s) changed, all documents or the task tracker: nothing to check")
            return merged
        repo.ready_worktree(merged, self.lock)
        if stale:
            merged = self.regenerate(merged, stale)
        for again in (False, True):
            changed = repo.changed(tip, merged)
            tests, more = affected_tests(repo, tip, changed, BUDGET_S * min(2, len(self.runs)))
            self.say(f"{len(changed)} path(s) changed, {len(tests)} affected test class(es)" + (f"; {more} more test file(s) left to CI" if more else ""))
            command = ("land", *(a for t in tests for a in ("--tests", t)))
            if again:
                untested = self.checked(self.build(*command))
                break
            began = time.time()
            code = self.build(*command)
            if code != EXIT_JOLT:  # a test that Windows blocked took no time
                keep_times(repo, began)
            fresh = self.with_rewritten(merged, GENERATED) if code == EXIT_RED else merged
            if fresh == merged:
                untested = self.checked(code)
                break
            merged = fresh
        if any(p.startswith(ONLINE) and CODE.search(p) for p in changed):
            self.must_pass("the online service's compile", "compile", "--module", "services:online")
        if (repo.worktree / "android").is_dir() and any(ANDROID_READS.search(p) for p in changed):
            self.must_pass("the android compile", "android", "compile")
        return self.with_untested(merged, untested)


def waiting(repo: Repo, lead: dict) -> list[dict]:
    """The landings of agents' work that wait for the lock and can share [lead]'s check, oldest first."""
    folders = [f for f in (repo.state / "runs").glob("*") if f.name != lead["id"] and not (f / "result.json").exists() and alive(f)]
    runs = [r for r in (read_json(f / "run.json") for f in folders) if r]
    return sorted((r for r in runs if r["kind"] == lead["kind"] == "work" and r["fix"] == lead["fix"]), key=lambda r: r["at"])


def run_landing(repo: Repo, run_id: str) -> int:
    """The background process of one landing. While it waits for the lock, the landing before it may land it too."""
    sys.stdout.reconfigure(line_buffering=True)
    folder = repo.state / "runs" / run_id
    run = read_json(folder / "run.json")
    with open(repo.state / "lock", "a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            print(f"waiting for landing {read_json(repo.state / 'current.json').get('id', '')} to end", flush=True)
            fcntl.flock(lock, fcntl.LOCK_EX)
        group = [run]
        try:
            if not (folder / "result.json").exists():
                Landing(repo, group, lock.fileno()).recover()
            while not (folder / "result.json").exists():
                group = [run, *waiting(repo, run)]
                Landing(repo, group, lock.fileno()).land()
        except Exception as e:  # noqa: BLE001  the callers must get an answer
            left = [r for r in group if not (repo.state / "runs" / r["id"] / "result.json").exists()]
            Landing(repo, left, lock.fileno()).refuse(left, Refused(
                getattr(e, "code", EXIT_INFRA), str(e) if isinstance(e, Refused) else f"land.sh failed: {type(e).__name__}: {e}"))
        if read_json(repo.state / "current.json").get("id"):
            (repo.state / "current.json").unlink(missing_ok=True)
    return read_json(folder / "result.json").get("exit", EXIT_INFRA)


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


def submit(repo: Repo, rev: str, fix: bool, undo: list[str], wait_max: float) -> int:
    """land.sh <commit>; [undo]: the landings it may undo"""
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
    undo = [(repo.commit(m), m) for m in undo]
    for merge, name in undo:
        if not merge or not repo.contains(REF, merge):
            raise Refused(EXIT_USAGE, f"--undo takes the merge commit of a landing: '{name}' is not on {BRANCH}")
    branch = branch_of(repo, sha)
    if stopped(repo, fix):
        raise Refused(EXIT_STOPPED, stopped(repo))
    return launch(repo, "work", sha, branch, fix, wait_max, [m for m, _ in undo])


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


def launch(repo: Repo, kind: str, sha: str, branch: str, fix: bool, wait_max: float, undo: list[str] | None = None) -> int:
    """Starts a landing in the background and waits for it."""
    clear_old(repo)
    run_id = f"{time.strftime('%m%d-%H%M%S')}-{branch.rsplit('/', 1)[-1]}-{secrets.token_hex(2)}"
    folder = repo.state / "runs" / run_id
    write_json(folder / "run.json", {"id": run_id, "kind": kind, "sha": sha, "branch": branch, "fix": fix, "undo": undo or [], "at": time.time()})
    with open(folder / "alive", "w") as held, open(folder / "log", "a") as log:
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


def landed(repo: Repo, tip: str = REF, since: str = "") -> list[dict]:
    """The landings on [tip] and not on [since] (default: master, local or origin's), oldest first. "reverted": the
    commit that took one off again, or empty. "untested": the Jolt test classes its check could not run (TLG-205)."""
    known = [f"^{r}" for r in ([since] if since else (f"refs/heads/{MASTER}", f"refs/remotes/origin/{MASTER}")) if repo.commit(r)]
    fields = ["%H", "%ct", "%b", *(f"%(trailers:key={k},valueonly,separator=%x20)" for k in
                                   ("Landed-From", "Landed-Commit", "Landed-Task", "Reverted-Landing", "Jolt-Untested", "Jolt-Untested-In"))]
    out = repo.git("log", "--reverse", "--topo-order", "-z", "--format=" + "%x1f".join(fields), tip, *known)
    steps = set(repo.git("ls-tree", "--name-only", tip, "docs/testing/").split())
    found: dict[str, dict] = {}
    blocked: dict[str, set[str]] = {}
    for entry in filter(None, out.split("\0")):
        commit, at, body, branch, sha, tasks, undone, classes, commits = entry.split("\x1f")
        for s in commits.split():
            blocked.setdefault(s, set()).update(classes.split())
        if undone.strip() in found:
            found[undone.strip()]["reverted"] = commit
        if sha.strip():
            ids = tasks.split()
            found[commit] = {"commit": commit, "at": int(at), "branch": branch.strip(), "sha": sha.strip(), "tasks": ids,
                             "subjects": [s[2:] for s in body.splitlines() if s.startswith("- ")],
                             "testing": [p for p in (f"docs/testing/{t}.md" for t in ids) if p in steps], "reverted": ""}
    for work in found.values():
        work["untested"] = sorted(blocked.get(work["sha"], ()))
    return list(found.values())


def untested(work: dict) -> str:
    return f"; Jolt tests left to CI: {', '.join(c.rsplit('.', 1)[-1] for c in work['untested'])}" if work["untested"] else ""


def status(repo: Repo, as_json: bool) -> int:
    tip = repo.tip()
    runs = [read_json(f / "run.json") for f in sorted((repo.state / "runs").glob("*"))
            if not (f / "result.json").exists() and alive(f)]
    current = read_json(repo.state / "current.json").get("ids", [])
    running = [{**{k: r[k] for k in ("id", "sha", "branch", "at")}, "state": "landing" if r["id"] in current else "waiting"}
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
              + (f", reverted by {w['reverted'][:9]}" if w["reverted"] else "") + untested(w))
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
    words, undo, wait_max, i = [], [], 540.0, 0
    while i < len(argv):
        if argv[i] == "--wait-max" and i + 1 < len(argv):
            try:
                wait_max = float(argv[i + 1])
            except ValueError:
                raise Refused(EXIT_USAGE, "--wait-max takes a number of seconds")
            i += 1
        elif argv[i] == "--undo" and i + 1 < len(argv):
            undo.append(argv[i + 1])
            i += 1
        else:
            words.append(argv[i])
        i += 1
    if undo and (not words or words[0] in ("run", "wait", "status", "revert", "master", "start", "stop", "resume")):
        raise Refused(EXIT_USAGE, "--undo goes with land.sh <commit>")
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
            return submit(repo, rev, "--fix" in words, undo, wait_max)
    print(USAGE)
    return EXIT_USAGE


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except Refused as e:
        print(f"refused: {e}")
        sys.exit(e.code)
