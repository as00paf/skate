#!/usr/bin/env python3
"""train.sh (TLG-183): the branch `landing` (land.py) goes to master in batches, one pull request each. Run by the lead.

A batch leaves once BATCH_TASKS tasks landed or the oldest landing is BATCH_HOURS old. Its snapshot, the commit landing is at
then, is pushed as integration/<round> and gets one pull request against master. CI runs on pull requests only, so
opening it starts one run, and each `fix` push one more; nothing else here starts CI. Agents go on landing meanwhile:
the snapshot does not move. One batch is out at a time.

Red: the first failed check sets the stop (land.sh stop), so nothing more lands on a broken base; once CI has ended the
landings of the batch are listed as candidates, each with the command that reverts it. The fix lands (land.sh <commit>
--fix) or a landing is reverted (land.sh revert), and `fix` pushes landing to the same pull request. Green opens the
landings again. This script never merges: it prints the command for the lead, tied to the commit CI tested.

State: batch.json in land.py's state folder, written before each push. A run that was killed picks up from it: the same
snapshot is pushed again (nothing new, no CI) and an open pull request of the branch is taken as it is.
  GH   the gh command (default gh); tests use a fake
  SKATE_TRAIN_POLL   seconds between two looks at landing or CI (default 60)
"""
from __future__ import annotations

import fcntl
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import land  # noqa: E402
from land import EXIT_INFRA, EXIT_OK, EXIT_RED, EXIT_RUNNING, EXIT_STOPPED, EXIT_USAGE, MASTER, Refused, Repo  # noqa: E402

USAGE = """usage: tools/herdr/train.sh run [--now] [--round NAME]   wait until a batch is due (8 landed tasks or 2 hours), push it, open
                                         its pull request, and wait for CI; with a batch out, only wait for its CI
  train.sh fix                           push what landed since to the red batch's pull request, and wait for CI
  train.sh merged                        after the lead merged the pull request: master goes back into landing; prints
                                         the issues archive command with the batch's tasks
  train.sh status                        the batch that is out, and what waits for the next one
options: --now sends what is there without waiting; --round NAME (default: the next number)
         --wait-max SECONDS (default: until there is a verdict; then exit 75, and run waits again)
run and fix take as long as CI does: run them in the background; the lead hears the verdict when they end.
exit: 0 green, the lead may merge; 1 red, landings are stopped; 2 refused; 3 stopped; 70 git or GitHub failed;
      75 no verdict yet"""

BATCH_TASKS, BATCH_HOURS = 8, 2
GH_TRIES = 10  # looks in a row that may fail before the wait gives up
BODY_MAX = 60000  # GitHub refuses a body over 65,536 characters
NO_RUN_S = 900  # a pull request without any CI run for this long gets none (it conflicts, or Actions is down)
GOOD, NO_VERDICT = {"SUCCESS"}, {"SKIPPED", "NEUTRAL"}


class GitHubFailed(Exception):
    pass


def gh(repo: Repo, *args: str) -> str:
    try:
        r = subprocess.run([os.environ.get("GH", "gh"), *args], cwd=repo.main, capture_output=True, text=True, timeout=120)
    except (OSError, subprocess.TimeoutExpired) as e:
        raise GitHubFailed(f"gh {' '.join(args[:2])}: {e}")
    if r.returncode != 0:
        raise GitHubFailed(f"gh {' '.join(args[:2])}: {r.stderr.strip() or r.returncode}")
    return r.stdout


def gh_json(repo: Repo, *args: str):
    try:
        return json.loads(gh(repo, *args))
    except ValueError as e:
        raise GitHubFailed(f"gh {' '.join(args[:2])}: {e}")


class Train:
    def __init__(self, repo: Repo, wait_max: float):
        self.repo = repo
        self.path = repo.state / "batch.json"
        self.batch = land.read_json(self.path)
        self.deadline = time.monotonic() + wait_max
        self.poll = float(os.environ.get("SKATE_TRAIN_POLL") or 60)

    def save(self, **more) -> None:
        self.batch.update(more)
        land.write_json(self.path, self.batch)

    def pause(self) -> None:
        if time.monotonic() >= self.deadline:
            raise Refused(EXIT_RUNNING, "no verdict yet: tools/herdr/train.sh run")
        time.sleep(self.poll)

    def works(self, tip: str = land.REF) -> list[dict]:
        return [w for w in land.landed(self.repo, tip) if not w["reverted"]]

    # ------------------------------------------------------------------------------------------------ a batch leaves

    def fetch_master(self) -> None:
        self.repo.git("fetch", "-q", "origin", MASTER)

    def master_ahead(self, commit: str) -> list[str]:
        """The paths, tracker files aside, that origin's master changed and [commit] does not hold."""
        remote = f"refs/remotes/origin/{MASTER}"
        base = self.repo.git("merge-base", commit, remote).strip()
        return [p for p in self.repo.changed(base, remote) if not p.startswith(land.TRACKER)]

    def leave(self, now: bool, name: str) -> None:
        """Waits until a batch is due, then sends it."""
        repo, said = self.repo, ""
        while True:
            if land.stopped(repo):
                raise Refused(EXIT_STOPPED, f"{land.stopped(repo)}, and no batch is out; no batch leaves before land.sh resume")
            tip = repo.tip()
            works = self.works(tip)
            tasks = count_tasks(works)
            age = time.time() - min((w["at"] for w in works), default=time.time())
            if works and (now or tasks >= BATCH_TASKS or age >= BATCH_HOURS * 3600):
                break
            if now:
                raise Refused(EXIT_USAGE, f"nothing landed that is not on {MASTER}")
            text = f"{tasks} of {BATCH_TASKS} tasks landed" + (f", the oldest {age / 60:.0f} min ago" if works else "")
            if tasks != said:
                print(f"no batch is due: {text}", flush=True)
                said = tasks
            self.pause()
        self.fetch_master()
        ahead = self.master_ahead(tip)
        if ahead:
            raise Refused(EXIT_USAGE, f"origin's {MASTER} has code that landing lacks ({', '.join(ahead[:3])}"
                                      f"{', ...' if len(ahead) > 3 else ''}): run land.sh master, then train.sh run again")
        name = name or self.next_round()
        branch = f"integration/{name}"
        if not re.fullmatch(r"[\w.-]+", name) or repo.git("ls-remote", "--heads", "origin", f"refs/heads/{branch}").strip():
            raise Refused(EXIT_USAGE, f"'{name}' cannot name a round: origin has {branch} already, or the name is not a word")
        self.batch = {}
        self.save(round=name, branch=branch, sha=tip, base=repo.commit(f"refs/remotes/origin/{MASTER}"), pr=0, url="",
                  at=time.time(), pushed=0)

    def next_round(self) -> str:
        """One more than the highest number of any integration/ branch, here, on origin or merged of late."""
        repo = self.repo
        names = repo.git("for-each-ref", "--format=%(refname)", "refs/heads/integration/", "refs/remotes/origin/integration/")
        names += repo.git("log", "-50", "--merges", "--first-parent", "--format=%s", f"refs/remotes/origin/{MASTER}")
        names += repo.git("ls-remote", "--heads", "origin", "refs/heads/integration/*")
        return str(max(map(int, re.findall(r"\bintegration/(\d+)", names)), default=0) + 1)

    def send(self) -> None:
        """Pushes the batch's snapshot and opens its pull request, unless both are done. Each may repeat after a crash
        without starting CI twice: an unchanged push is no push, and an open pull request is found."""
        repo, b = self.repo, self.batch
        if b["pushed"] and b["pr"]:
            return
        if not b["pushed"]:
            print(f"pushing {b['sha'][:9]} as {b['branch']}", flush=True)
            repo.git("push", "-q", "origin", f"{b['sha']}:refs/heads/{b['branch']}")
            self.save(pushed=time.time())
        title, body = self.describe()
        with tempfile.NamedTemporaryFile("w", suffix=".md", encoding="utf-8") as f:
            f.write(body)
            f.flush()
            if not b["pr"]:
                found = gh_json(repo, "pr", "list", "--head", b["branch"], "--state", "all", "--json", "number,url")
                if found:
                    self.save(pr=found[0]["number"], url=found[0]["url"])
                else:
                    url = gh(repo, "pr", "create", "--base", MASTER, "--head", b["branch"], "--title", title,
                             "--body-file", f.name).split()[-1]
                    self.save(pr=int(url.rsplit("/", 1)[-1]), url=url)
                    print(f"opened {url}: {title}", flush=True)
            else:
                # `gh pr edit` fails on this repository (Projects classic); an edited text starts no CI
                try:
                    gh(repo, "api", "-X", "PATCH", f"repos/{{owner}}/{{repo}}/pulls/{b['pr']}", "-f", f"title={title}",
                       "-F", f"body=@{f.name}")
                except GitHubFailed as e:
                    print(f"the pull request's text still lists the old tasks ({e})")

    def describe(self) -> tuple[str, str]:
        """The pull request's title, and its body: the tasks of the snapshot with their docs/testing steps."""
        repo, b = self.repo, self.batch
        works = self.works(b["sha"])
        tasks = list(dict.fromkeys(t for w in works for t in w["tasks"] or [w["sha"][:9]]))
        title = f"Round {b['round']}: {', '.join(tasks)}"
        files = list(dict.fromkeys(p for w in works for p in w["testing"]))
        head = [f"{len(tasks)} task(s) that landed on the local branch `landing`, each compiled, linted and checked with the "
                "guards and its affected tests (TLG-182). This pull request's CI runs the whole unit suite.", "",
                "## Tasks", ""]
        for w in works:
            head += [f"- **{', '.join(w['tasks']) or w['sha'][:9]}** ({w['branch']}, merge {w['commit'][:9]})",
                     *(f"  - {quiet(s)}" for s in w["subjects"])]
        head += ["", "## To test", "", f"Code: `git fetch; git checkout {b['branch']}`, from a checkout that is not in use.", ""]
        full = [x for p in files for x in ("<details><summary>" + p + "</summary>", "",
                                           quiet(repo.git("show", f"{b['sha']}:{p}")).strip(), "", "</details>", "")]
        tail = ["", "🤖 Generated with [Claude Code](https://claude.com/claude-code)"] if os.environ.get("CLAUDECODE") else []
        for steps in (full, [f"- `{p}`" for p in files]):
            body = "\n".join([*head, *(steps or ["No task has test steps."]), *tail]) + "\n"
            if len(body) <= BODY_MAX:
                break
        return title if len(title) <= 200 else f"Round {b['round']}: {len(tasks)} tasks", body[:BODY_MAX]

    # ------------------------------------------------------------------------------------------------------------- CI

    def look(self) -> dict:
        """The pull request now: "state", "conflict", "failed" [(check, link)], "done" (every run and check of the
        snapshot has ended, and there is at least one)."""
        b = self.batch
        pr = gh_json(self.repo, "pr", "view", str(b["pr"]), "--json", "state,headRefOid,mergeable,statusCheckRollup")
        runs = gh_json(self.repo, "run", "list", "--commit", b["sha"], "--event", "pull_request", "--json",
                       "status,conclusion,workflowName,url")
        failed, pending = [], False
        if pr["headRefOid"] == b["sha"]:
            for c in pr["statusCheckRollup"] or []:
                verdict = c.get("conclusion") or c.get("state") or ""
                if c.get("status", "COMPLETED") != "COMPLETED" or verdict in ("", "PENDING", "EXPECTED"):
                    pending = True
                elif verdict not in GOOD | NO_VERDICT:
                    failed.append((c.get("name") or c.get("context") or "?", c.get("detailsUrl") or c.get("targetUrl") or ""))
        # The checks of a job that waits for another do not exist yet: only the runs say that all is over
        over = bool(runs) and all(r["status"] == "completed" for r in runs) and bool(pr["statusCheckRollup"])
        if over and not failed:
            failed = [(r["workflowName"], r["url"]) for r in runs if r["conclusion"].upper() not in GOOD | NO_VERDICT]
        return {"state": pr["state"], "conflict": pr["mergeable"] == "CONFLICTING" and pr["headRefOid"] == b["sha"], "failed": failed,
                "runs": len(runs), "done": over and not pending and pr["headRefOid"] == b["sha"]}

    def watch(self) -> int:
        """Waits for the batch's CI and acts on its verdict."""
        b, misses, stopped = self.batch, 0, False
        print(f"batch {b['round']}: waiting for CI on {b['sha'][:9]}, {b['url']}", flush=True)
        while True:
            try:
                now, misses = self.look(), 0
            except GitHubFailed as e:
                misses += 1
                if misses >= GH_TRIES:
                    raise
                print(f"GitHub did not answer ({e}); trying again", flush=True)
                self.pause()
                continue
            if now["state"] == "MERGED":
                print(f"{b['url']} is merged: run tools/herdr/train.sh merged")
                return EXIT_OK
            if now["state"] == "CLOSED":
                raise Refused(EXIT_USAGE, f"{b['url']} was closed without a merge. Reopen it, or run train.sh merged to forget "
                                          "this batch: what it held stays on landing for the next one")
            if now["failed"] and not stopped:
                self.stop(now["failed"])
                stopped = True
            if now["done"]:
                return self.red(now["failed"]) if now["failed"] else self.green()
            if now["conflict"]:
                raise Refused(EXIT_USAGE, f"{b['url']} conflicts with {MASTER}, so GitHub starts no CI: run land.sh master, "
                                          "then train.sh fix")
            if not now["runs"] and time.time() - b["pushed"] > NO_RUN_S:
                raise Refused(EXIT_INFRA, f"no CI run started for {b['sha'][:9]} in {NO_RUN_S // 60} minutes: look at {b['url']}")
            self.pause()

    def stop(self, failed: list[tuple[str, str]]) -> None:
        """Sets the stop, marked as this batch's; one that somebody else set stays theirs."""
        names = ", ".join(n for n, _ in failed)
        if not land.stopped(self.repo):
            land.write_json(self.repo.state / "stop.json", {"reason": f"batch {self.batch['round']} is red ({names})",
                                                            "at": time.time(), "batch": self.batch["round"]})
        print(f"red: {names}. Landings are stopped", flush=True)

    def red(self, failed: list[tuple[str, str]]) -> int:
        b = self.batch
        self.save(verdict="red")
        print(f"RED: batch {b['round']} ({b['url']}) at {b['sha'][:9]}. Failed:")
        for name, url in failed:
            print(f"  {name}  {url}")
        print("What landed since the last green batch, newest first; to take one off again:")
        for w in reversed(self.works(b["sha"])):
            print(f"  tools/herdr/land.sh revert {w['commit'][:9]}   # {', '.join(w['tasks']) or 'no task ID'} from {w['branch']}")
        print("Or its owner lands a fix: tools/herdr/land.sh <commit> --fix. Then: tools/herdr/train.sh fix (one push, one CI run).\n"
              "Landings stay stopped until the batch is green.")
        return EXIT_RED

    def green(self) -> int:
        b, repo = self.batch, self.repo
        if land.read_json(repo.state / "stop.json").get("batch") == b["round"]:
            (repo.state / "stop.json").unlink(missing_ok=True)
            print("landings are open again")
        self.fetch_master()
        ahead = self.master_ahead(b["sha"])
        if ahead:
            self.save(verdict="outdated")
            raise Refused(EXIT_USAGE, f"every check is green, but {MASTER} got other code meanwhile ({', '.join(ahead[:3])}): CI did "
                                      "not test the two together. Run land.sh master, then train.sh fix")
        self.save(verdict="green")
        print(f"GREEN: batch {b['round']}, every check of {b['sha'][:9]} passed. For the lead:\n"
              f"  gh pr merge {b['pr']} --merge --match-head-commit {b['sha']}\n"
              "  tools/herdr/train.sh merged")
        return EXIT_OK

    # ------------------------------------------------------------------------------------------------------- commands

    def run(self, now: bool, name: str) -> int:
        if not self.batch:
            self.leave(now, name)
        elif now or name:
            raise Refused(EXIT_USAGE, f"batch {self.batch['round']} is still out ({self.batch['url'] or 'not sent yet'}); one at a "
                                      "time. train.sh run waits for it")
        self.send()
        return self.watch()

    def fix(self) -> int:
        b, repo = self.batch, self.repo
        if not b or not b["pr"]:
            raise Refused(EXIT_USAGE, "no batch is out: train.sh run sends one")
        tip = repo.tip()
        if tip != b["sha"]:
            now = self.look()
            if now["state"] != "OPEN":
                raise Refused(EXIT_USAGE, f"{b['url']} is {now['state'].lower()}: run train.sh merged")
            if not now["done"] and not now["conflict"]:
                raise Refused(EXIT_USAGE, f"CI still runs on {b['sha'][:9]}: a push now would start a second run. Wait for the "
                                          "verdict (train.sh run), so that one push fixes all of it")
            if now["done"] and not now["failed"] and b.get("verdict") != "outdated":
                raise Refused(EXIT_USAGE, f"batch {b['round']} is green: nothing to fix. What landed since goes with the next batch")
            if not repo.contains(tip, b["sha"]):
                raise Refused(EXIT_INFRA, f"landing does not hold the batch's commit {b['sha'][:9]} any more")
            self.fetch_master()
            if self.master_ahead(tip):
                raise Refused(EXIT_USAGE, f"origin's {MASTER} has code that landing lacks: run land.sh master first")
            known = {w["commit"] for w in self.works(b["sha"])}
            new = [f"{', '.join(w['tasks']) or w['sha'][:9]} ({w['branch']})" for w in self.works(tip) if w["commit"] not in known]
            print(f"adding to batch {b['round']}: {'; '.join(new) or 'no new landing, only a revert or ' + MASTER}")
            self.save(sha=tip, pushed=0, verdict="")
        elif b["pushed"]:
            raise Refused(EXIT_USAGE, "nothing landed since the last push: land the fix (land.sh <commit> --fix) or revert a "
                                      "landing first")
        self.send()
        return self.watch()

    def merged(self) -> int:
        b, repo = self.batch, self.repo
        if not b:
            raise Refused(EXIT_USAGE, "no batch is out")
        state = gh_json(repo, "pr", "view", str(b["pr"]), "--json", "state")["state"] if b["pr"] else "OPEN"
        if state == "OPEN":
            raise Refused(EXIT_USAGE, f"{b['url'] or b['branch']} is not merged")
        self.fetch_master()
        if state == "MERGED":
            if not repo.contains(f"refs/remotes/origin/{MASTER}", b["sha"]):
                raise Refused(EXIT_INFRA, f"{b['url']} is merged, but origin's {MASTER} does not hold {b['sha'][:9]}: was it squashed? "
                                          "Batches need a merge commit")
            code = land.submit_master(repo, max(0.0, self.deadline - time.monotonic()))
            if code != EXIT_OK:
                return code
        if land.read_json(repo.state / "stop.json").get("batch") == b["round"]:
            (repo.state / "stop.json").unlink(missing_ok=True)
            print("landings are open again")
        self.path.unlink()
        self.batch = {}
        print(f"batch {b['round']} is {'on ' + MASTER if state == 'MERGED' else 'forgotten: its landings go with the next one'}. "
              f"The branch {b['branch']} may go; the main checkout still needs: git pull --ff-only origin {MASTER}")
        if state == "MERGED":
            done, left = self.archivable(b)
            if done:
                print(f"Then archive its tasks, and only these:\n  issues archive {' '.join(done)}")
            if left:
                print(f"Not yet: {', '.join(left)} (reverted, or landed again after the batch left)")
        return EXIT_OK

    def archivable(self, b: dict) -> tuple[list[str], list[str]]:
        """The tasks of the merged batch [b] that are on master as a whole, and the ones that are not: a landing of
        theirs was reverted, or another one came after the snapshot. Counted from the master the batch left on, since
        the master of now holds the batch."""
        sent = {w["commit"]: w for w in land.landed(self.repo, b["sha"], b.get("base", ""))}
        works = land.landed(self.repo, land.REF, b.get("base", ""))
        kept = {t for w in works for t in w["tasks"] if w["commit"] in sent and not w["reverted"]}
        later = {t for w in works for t in w["tasks"] if w["commit"] not in sent and not w["reverted"]}
        tasks = list(dict.fromkeys(t for w in sent.values() for t in w["tasks"]))
        return [t for t in tasks if t in kept - later], [t for t in tasks if t not in kept - later]

    def status(self) -> int:
        b = self.batch
        if b:
            print(f"batch {b['round']} is out: {b['url'] or 'not sent yet (train.sh run)'} at {b['sha'][:9]}, "
                  f"{b.get('verdict') or 'no verdict yet'}")
        else:
            print("no batch is out")
        sent = {w["commit"] for w in self.works(b["sha"])} if b else set()
        waiting = [w for w in self.works() if w["commit"] not in sent]
        age = f", the oldest since {land.clock(min(w['at'] for w in waiting))}" if waiting else ""
        print(f"next batch: {count_tasks(waiting)} of {BATCH_TASKS} tasks{age}")
        if land.stopped(self.repo):
            print(land.stopped(self.repo))
        return EXIT_OK


def count_tasks(works: list[dict]) -> int:
    """How many tasks landed; a landing without a task ID counts as one."""
    return len({t for w in works for t in w["tasks"] or [w["commit"]]})


def quiet(text: str) -> str:
    """[text] without mentions: GitHub notifies the owner of an @name that is not in code."""
    return re.sub(r"(```.*?```|`[^`\n]*`)|@(?=\w)", lambda m: m.group(1) or "@\u200b", text, flags=re.S)


def main(argv: list[str]) -> int:
    if not argv or argv[0] in ("-h", "--help", "help"):
        print(USAGE)
        return EXIT_OK if argv else EXIT_USAGE
    sys.stdout.reconfigure(line_buffering=True)
    repo = Repo(Path.cwd())
    repo.state.mkdir(parents=True, exist_ok=True)
    land.use_landing_tools(repo, argv, "train.py")
    land.need_landing(repo)
    verb, words, options = argv[0], list(argv[1:]), {"--round": "", "--wait-max": "inf"}
    now = "--now" in words
    words = [w for w in words if w != "--now"]
    while len(words) >= 2 and words[0] in options:
        options[words[0]] = words[1]
        words = words[2:]
    try:
        wait_max = float(options["--wait-max"])
    except ValueError:
        raise Refused(EXIT_USAGE, "--wait-max takes a number of seconds")
    if words or verb not in ("run", "fix", "merged", "status") or (verb != "run" and (now or options["--round"])):
        print(USAGE)
        return EXIT_USAGE
    train = Train(repo, wait_max)
    if verb == "status":
        return train.status()
    with open(repo.state / "train.lock", "a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise Refused(EXIT_USAGE, "another train.sh runs already")
        train.batch = land.read_json(train.path)
        return train.run(now, options["--round"]) if verb == "run" else train.fix() if verb == "fix" else train.merged()


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except Refused as e:
        print(f"{'' if e.code == EXIT_RUNNING else 'refused: '}{e}")
        sys.exit(e.code)
    except GitHubFailed as e:
        print(f"GitHub failed: {e}")
        sys.exit(EXIT_INFRA)
