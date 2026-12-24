#!/usr/bin/env python3
"""Whether the pushed commit is a merged pull request whose green CI run tested this very tree (QA-91, master.yml).

Usage, in a clone with master's history: GITHUB_SHA=<commit> GITHUB_REPOSITORY=<owner/name> already_tested.py
Writes tested=true or tested=false to $GITHUB_OUTPUT and the reason to the run summary. Always exits 0: whatever it cannot
establish is "not tested", and master.yml then runs the whole CI.

A pull request's run tests its head merged with what master was when the run started, and GitHub keeps no record of that
master. So the commit counts as tested when, tracker files aside:
  1. it has two parents and holds exactly the tree of the second one, the pull request's head;
  2. no commit that master was at and the head lacks brings anything of its own, so the run, whichever of them it
     merged, saw the head's tree too;
  3. the newest CI run of a pull request on that head is green.
The commit message is never read.
"""
import json
import os
import subprocess
import sys

TRACKER = (".issues/", "docs/backlog-archive.md")  # as in master.yml's paths-ignore and tools/herdr/land.py


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True, timeout=120).stdout


def code_paths(diff):
    """The paths of a `git diff` range that are not the tracker's."""
    paths = git("diff", "--no-renames", "--name-only", "-z", diff).split("\0")
    return [p for p in paths if p and not p.startswith(TRACKER)]


def newest_run(repository, head):
    """The newest run of ci.yml for a pull request at [head], or None."""
    url = f"repos/{repository}/actions/workflows/ci.yml/runs?event=pull_request&head_sha={head}&per_page=100"
    done = subprocess.run([os.environ.get("GH", "gh"), "api", url], capture_output=True, text=True, check=True, timeout=60)
    return max(json.loads(done.stdout)["workflow_runs"], key=lambda r: r["run_number"], default=None)


def decide(commit, repository):
    """(tested, reason)"""
    parents = git("rev-list", "--parents", "-n", "1", commit).split()[1:]
    if len(parents) != 2:
        return False, f"{commit[:9]} is not a merge of one branch"
    before, head = parents
    own = code_paths(f"{head}..{commit}")
    if own:
        return False, f"the merge differs from the pull request's head {head[:9]}: {', '.join(own[:3])}"
    for base in git("rev-list", "--first-parent", before, f"^{head}").split():
        other = code_paths(f"{head}...{base}")
        if other:
            return False, f"master had code at {base[:9]} that the head {head[:9]} lacks: {', '.join(other[:3])}"
    run = newest_run(repository, head)
    if run is None:
        return False, f"no pull request run of CI for {head[:9]}"
    if run["conclusion"] != "success":
        return False, f"the pull request's run is {run['conclusion'] or run['status']}: {run['html_url']}"
    return True, f"the pull request's green run tested this tree: {run['html_url']}"


def main():
    try:
        tested, reason = decide(os.environ["GITHUB_SHA"], os.environ["GITHUB_REPOSITORY"])
    except Exception as e:  # any doubt runs the whole CI
        tested, reason = False, f"could not tell: {e} {(getattr(e, 'stderr', None) or '').strip()}"
    text = f"{'Nothing to run' if tested else 'Running the whole CI'}: {reason}"
    print(text)
    for name, line in (("GITHUB_OUTPUT", f"tested={str(tested).lower()}"), ("GITHUB_STEP_SUMMARY", text)):
        if os.environ.get(name):
            with open(os.environ[name], "a", encoding="utf-8") as f:
                f.write(line + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
