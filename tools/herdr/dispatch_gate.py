#!/usr/bin/env python3
"""Whether dispatch.sh may give an agent a new task (TLG-184); dispatch.sh calls it, never for a --keep follow-up.

  dispatch_gate.py <agent> <prompt> [--lost-work]     `herdr agent list` on stdin

Exit 0: go ahead. Exit 2: refused, the reason and what to do on stdout. Three refusals, once the branch `landing` exists:
  1. the agent's branch holds work that is neither on landing nor on master, or a landing of it was reverted
  2. MAX_WAITING finished tasks, of all agents that are not working, wait to land
  3. MAX_CODING coding agents work already

Work counts by its content: a commit whose patch landing or master has under another hash, a merge commit, and one whose
files a merge into landing would leave as they are, are no unlanded work. Nor is a commit that touches only docs/design/: a design note
waits for approval, not for a landing. A prompt whose own tasks (the **bold** IDs, else the first ID) hold all the
unlanded work continues it.

Never refused: agents that land nothing (NO_LANDING), skate-qa for a review (the prompt's first line says "review"), and
--lost-work, for a P0 task only. Without `landing`, or when the check itself fails, dispatch.sh goes ahead.
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import land  # noqa: E402

MAX_WAITING, MAX_CODING = 8, 6
NO_LANDING = {"skate-lead", "skate-integrator", "skate-ux-reviewer", "skate-gamedev", "skate-modeler"}
QA = "skate-qa"
BUSY = ("working", "blocked")


def is_review(agent: str, prompt: str) -> bool:
    return agent == QA and bool(re.search(r"\breview", prompt.split("\n", 1)[0], re.I))


def prompted(prompt: str) -> list[str]:
    """The tasks [prompt] gives: its **bold** IDs, else its first ID. Others it only mentions."""
    return re.findall(rf"\*\*({land.TASK_ID.pattern})\*\*", prompt) or land.TASK_ID.findall(prompt)[:1]


def unlanded(repo: land.Repo, branch: str) -> list[tuple[str, str]]:
    """(commit, subject) of the work on [branch] that neither landing nor master has, oldest first."""
    def new_to(upstream: str, other: str) -> set[str]:
        return set(repo.git("rev-list", "--no-merges", "--right-only", "--cherry-pick", f"{upstream}...{branch}", f"^{other}").split())
    commits = new_to(land.REF, land.MASTER)
    commits = commits and commits & new_to(land.MASTER, land.REF)
    if not commits:
        return []
    merged = repo.git("merge-tree", "--write-tree", "--no-messages", land.REF, branch, ok=(0, 1)).split("\n", 1)[0]
    new_paths = set(repo.changed(land.REF, merged))  # none of a commit's paths here: landing has it, squashed or rewritten
    found = []
    log = repo.git("log", "--no-walk=unsorted", "--reverse", "--name-only", "--format=%x1e%H%x1f%s%x1f", "--stdin",
                   stdin="".join(c + "\n" for c in repo.git("rev-list", "--topo-order", branch, f"^{land.REF}").split() if c in commits))
    for entry in filter(str.strip, log.split("\x1e")):
        commit, subject, files = entry.split("\x1f")
        if any(f in new_paths and not f.startswith("docs/design/") for f in files.split("\n")):
            found.append((commit, subject))
    return found


def tasks_of(work: list[tuple[str, str]]) -> list[str]:
    """The task IDs the subjects start with; a commit without one counts by its hash."""
    return list(dict.fromkeys(t for commit, subject in work for t in
                              (land.TASK_ID.findall(subject.split(":", 1)[0]) if ":" in subject else []) or [commit[:9]]))


def reverted(repo: land.Repo, branch: str) -> dict | None:
    """The last landing of [branch] that was reverted and did not land again since."""
    works = [w for w in land.landed(repo) if w["branch"] == branch]
    for i, w in enumerate(works):
        if w["reverted"] and not any(not later["reverted"] and repo.contains(later["sha"], w["reverted"]) for later in works[i + 1:]):
            return w
    return None


def refusal(repo: land.Repo, agent: str, prompt: str, agents: dict[str, str], reviewing: bool) -> str:
    """Why [agent] gets no new task now, or empty. [agents]: every running agent's status; [reviewing]: skate-qa's last
    task was a review."""
    branch = f"agents/{agent.removeprefix('skate-')}"
    branches = repo.git("for-each-ref", "--format=%(refname:short)", "refs/heads/agents/").split()
    busy = {a for a, status in agents.items() if status in BUSY and a != agent}
    idle = [b for b in branches if b == branch or f"skate-{b.removeprefix('agents/')}" not in busy]
    with ThreadPoolExecutor(8) as pool:
        waiting = {b: w for b, w in zip(idle, pool.map(lambda b: unlanded(repo, b), idle)) if w}
    mine = waiting.get(branch, [])
    if mine and not set(tasks_of(mine)) <= set(prompted(prompt)):
        tip = repo.git("rev-parse", "--short=9", branch).strip()
        return (f"{agent} has work that is not on landing: {', '.join(tasks_of(mine))}\n"
                + "".join(f"  {c[:9]} {s}\n" for c, s in mine[-10:])
                + f"Accepted: dispatch.sh --keep {agent} \"Accepted. Land {tip}: tools/herdr/land.sh {tip}\"\n"
                f"Not finished, or to correct: dispatch.sh --keep {agent} \"...\"")
    undone = reverted(repo, branch)
    if undone:
        names = ", ".join(undone["tasks"]) or undone["sha"][:9]
        if not set(undone["tasks"]) & set(prompted(prompt)):
            return (f"{agent}'s landing of {names} was reverted by {undone['reverted'][:9]} and has not landed again.\n"
                    f"Have it fixed first: dispatch it with a prompt that names **{names}**. The agent runs git merge landing, "
                    f"git revert {undone['reverted'][:9]}, fixes it and lands the new commit")
    tasks = {t for w in waiting.values() for t in tasks_of(w)}
    if len(tasks) >= MAX_WAITING:
        return (f"{len(tasks)} finished tasks wait to land (limit {MAX_WAITING}):\n"
                + "".join(f"  skate-{b.removeprefix('agents/')}: {', '.join(tasks_of(w))}\n" for b, w in waiting.items())
                + "Review them and have their agents land them (dispatch.sh --keep <agent> \"Accepted. Land <sha>: ...\"), then "
                "dispatch new work")
    coding = sorted(a for a in busy if a.startswith("skate-") and a not in NO_LANDING and not (a == QA and reviewing))
    if len(coding) >= MAX_CODING:
        return (f"{len(coding)} coding agents work already (limit {MAX_CODING}): {', '.join(coding)}.\n"
                "Wait until one of them reports, and has landed, before the next one starts")
    return ""


def main(argv: list[str]) -> int:
    agent, prompt, *flags = argv
    listed = sys.stdin.read()  # also when not needed: herdr must not write to a closed pipe
    repo = land.Repo(Path(os.environ.get("DISPATCH_REPO") or Path(__file__).resolve().parents[2]))
    if not repo.tip():
        return 0
    if "--lost-work" in flags:
        task = next(iter(prompted(prompt)), "")
        shown = subprocess.run([os.environ.get("ISSUES", "issues"), "show", task.rstrip("abcdefghijklmnopqrstuvwxyz")],
                               cwd=repo.main, capture_output=True, text=True).stdout if task else ""
        if "`P0`" not in shown:
            print(f"--lost-work is for a P0 task that brings lost work back; {task or 'the prompt'} is not one")
            return 2
        return 0
    review = is_review(agent, prompt)
    note = repo.state / "qa-review"
    reviewing = note.exists()
    if agent not in NO_LANDING and not review:
        agents = {a["name"]: a["agent_status"] for a in json.loads(listed)["result"]["agents"] if a.get("name")}
        why = refusal(repo, agent, prompt, agents, reviewing)
        if why:
            print(why)
            return 2
    if agent == QA and review != reviewing:
        note.parent.mkdir(parents=True, exist_ok=True)
        note.touch() if review else note.unlink()
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
