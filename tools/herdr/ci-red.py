#!/usr/bin/env python3
"""Prints the CI state of master: the last merged batch (QA-91), then the red runs since the last green one (QA-90), push
runs and nightly runs apart, per workflow.

A batch is tested by its pull request's run. The push run of its merge ends in seconds and is green when that run was, or
else runs the whole CI (.github/workflows/master.yml), so a green push run always means a tested tree. A batch whose own
run was not green is red until a push run since its merge is.

Usage: tools/herdr/ci-red.py
Read only: it calls `gh run list` and `gh run view`. Exit 0: nothing is red; 1: something is; 2: GitHub could not be asked.
"""
import json
import os
import subprocess
import sys

BRANCH = "master"
LIMITS = {"push": 100, "schedule": 100}
LABELS = {"push": "push", "schedule": "nightly"}
FIELDS = "databaseId,workflowName,status,conclusion,createdAt,displayTitle,headSha,url"
GREEN = {"success"}
NO_VERDICT = {"skipped", "neutral"}
SHOWN = 5  # runs printed per group
PUSH_CI = "Master"  # the workflow of pushes to master
RENAMED = {"CI": PUSH_CI}  # push runs from before QA-91


def gh(*args):
    done = subprocess.run([os.environ.get("GH", "gh"), *args], capture_output=True, text=True, timeout=60)
    if done.returncode != 0:
        raise RuntimeError(f"gh {' '.join(args[:2])}: {done.stderr.strip() or done.returncode}")
    return json.loads(done.stdout)


def red_since_green(runs):
    """The red runs newer than the newest green one, how many still run, and that green run (None: not in the list)."""
    red, running = [], 0
    for run in sorted(runs, key=lambda r: r["createdAt"], reverse=True):
        if run["status"] != "completed":
            running += 1
        elif run["conclusion"] in GREEN:
            return red, running, run
        elif run["conclusion"] not in NO_VERDICT:
            red.append(run)
    return red, running, None


def failed_jobs(run_id):
    try:
        jobs = gh("run", "view", str(run_id), "--json", "jobs")["jobs"]
    except (RuntimeError, OSError, ValueError, KeyError, subprocess.TimeoutExpired):
        return "jobs unknown"
    names = [j["name"] for j in jobs if j["conclusion"] not in GREEN | NO_VERDICT]
    return ", ".join(names) or "no failed job"


def last_batch():
    """The pull request merged into master last, with "runs": the newest run of each workflow on its head,
    a cancelled one only when there is no other: GitHub may start two for one push and cancel one."""
    prs = gh("pr", "list", "--state", "merged", "--base", BRANCH, "--limit", "20", "--json", "number,title,headRefOid,mergedAt,url")
    if not prs:
        raise RuntimeError(f"no pull request merged into {BRANCH} found")
    pr = max(prs, key=lambda p: p["mergedAt"])
    runs = gh("run", "list", "--commit", pr["headRefOid"], "--event", "pull_request", "--limit", "50", "--json", FIELDS)
    newest = {r["workflowName"]: r for r in sorted(runs, key=lambda r: (r["conclusion"] != "cancelled", r["databaseId"]))}
    return {**pr, "runs": [newest[name] for name in sorted(newest)]}


def report_batch(batch, pushes):
    """Prints the batch's line; whether it is red."""
    name = f"last batch, #{batch['number']} merged {batch['mergedAt'][:16]}Z: {batch['title'][:70]}"
    bad = [r for r in batch["runs"] if r["conclusion"] not in GREEN | NO_VERDICT]
    if not bad and any(r["workflowName"] == "CI" and r["conclusion"] in GREEN for r in batch["runs"]):
        print(f"ok   {name}")
        return False
    if any(r["workflowName"] == PUSH_CI and r["conclusion"] in GREEN and r["createdAt"] >= batch["mergedAt"] for r in pushes):
        print(f"ok   {name}\n     its pull request's CI was not green, a push run since is")
        return False
    print(f"RED  {name}")
    for run in bad:
        jobs = f" [{failed_jobs(run['databaseId'])}]" if run["conclusion"] else ""
        print(f"     {run['workflowName']} {run['conclusion'] or run['status']}{jobs}\n       {run['url']}")
    if not bad:
        print(f"     no green CI run of its pull request\n       {batch['url']}")
    return True


def main():
    any_red = False
    for event, limit in LIMITS.items():
        try:
            runs = gh("run", "list", "--branch", BRANCH, "--event", event, "--limit", str(limit), "--json", FIELDS)
            if event == "push":
                runs = [{**r, "workflowName": RENAMED.get(r["workflowName"], r["workflowName"])} for r in runs]
                any_red = report_batch(last_batch(), runs)
        except (RuntimeError, OSError, ValueError, subprocess.TimeoutExpired) as e:
            print(f"ci-red: unknown, GitHub could not be asked: {e}", file=sys.stderr)
            return 2
        if not runs:
            print(f"ci-red: unknown, no {LABELS[event]} run on {BRANCH} found", file=sys.stderr)
            return 2
        for workflow in sorted({r["workflowName"] for r in runs}):
            red, running, green = red_since_green([r for r in runs if r["workflowName"] == workflow])
            name = f"{workflow} ({LABELS[event]})"
            tail = f"; {running} still running" if running else ""
            if not red:
                print(f"ok   {name}{tail}")
                continue
            any_red = True
            since = f"last green {green['createdAt'][:10]}" if green else f"no green run in the last {limit} runs"
            print(f"RED  {name}: {len(red)} red, {since}{tail}")
            for run in red[:SHOWN]:
                print(f"     {run['createdAt'][:16]}Z {run['conclusion']} [{failed_jobs(run['databaseId'])}] "
                      f"{run['headSha'][:9]} {run['displayTitle'][:70]}\n       {run['url']}")
            if len(red) > SHOWN:
                print(f"     ... and {len(red) - SHOWN} older")
    return 1 if any_red else 0


if __name__ == "__main__":
    sys.exit(main())
