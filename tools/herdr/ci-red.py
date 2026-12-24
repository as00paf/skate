#!/usr/bin/env python3
"""Prints the red CI runs on master since the last green one (QA-90): push runs and nightly runs apart, per workflow.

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


def main():
    any_red = False
    for event, limit in LIMITS.items():
        try:
            runs = gh("run", "list", "--branch", BRANCH, "--event", event, "--limit", str(limit), "--json", FIELDS)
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
