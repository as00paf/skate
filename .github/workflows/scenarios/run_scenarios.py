"""Runs the headless scenarios of the Feature Showcase, the Skate template (MainScene) and the Racing template with
`skate test` (QA-68).

Usage:
  python run_scenarios.py <skate launcher> <work folder> [<template>...]

For each template (default: every one in TEMPLATES) it creates a fresh project with `skate create`, then runs
`skate test` on its headless scenarios in one session. A scenario with `expect.images` is left out: the CI runner has
no GPU (a capture needs a display), and a headless run after a capture in the same session crashes the JVM (CLI-29),
so image scenarios run locally (`skate test <project>`), never in this job. Every failed check is printed as a GitHub
error annotation on the template's scenario file (the repository path, not the generated project's), named by the
scenario, and the results go to $GITHUB_STEP_SUMMARY. Exits 1 when a scenario failed, a project could not be
created, or `skate test` printed no report (a crash). Standard library only.
"""
import glob
import json
import os
import subprocess
import sys

# template id -> (project name, the template's scenario folder in the repository)
TEMPLATES = {
    "feature-showcase": ("Showcase", "src/main/resources/templates/showcase/scenarios"),
    "skate-game": ("SkateGame", "src/main/resources/templates/skate/scenarios"),
    "racing": ("Racing", "src/main/resources/templates/racing/scenarios"),
}
TIMEOUT_SECONDS = 25 * 60


def annotation(text):
    """GitHub's workflow-command escaping for a message or property value."""
    return text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def error(message, file=None, line=None):
    where = ""
    if file:
        where = f" file={annotation(file)}" + (f",line={line}" if line else "")
    print(f"::error{where}::{annotation(message)}", flush=True)


def headless_scenarios(project_dir):
    """The project's Scenarios/**/*.scenario.json without image expectations, and those left out."""
    chosen, left_out = [], []
    for path in sorted(glob.glob(os.path.join(project_dir, "Scenarios", "**", "*.scenario.json"), recursive=True)):
        rel = os.path.relpath(path, project_dir).replace(os.sep, "/")
        try:
            with open(path, encoding="utf-8") as f:
                scenario = json.load(f)
        except (OSError, ValueError):
            chosen.append(rel)  # skate test reports the invalid file at its bad line
            continue
        expect = scenario.get("expect") if isinstance(scenario, dict) else None
        if isinstance(expect, dict) and "images" in expect:
            left_out.append(rel)
        else:
            chosen.append(rel)
    return chosen, left_out


def parse_report(stdout):
    """The JSON value skate test prints on stdout (engine logs go to stderr)."""
    start = stdout.find("{")
    if start < 0:
        return None
    try:
        report, _ = json.JSONDecoder().raw_decode(stdout[start:])
    except ValueError:
        return None
    return report if isinstance(report, dict) and "scenarios" in report else None


def repo_file(source_dir, scenario_path):
    """Scenarios/areas/x.scenario.json in the project -> the template's file in the repository."""
    rel = scenario_path.replace("\\", "/")
    rel = rel.split("Scenarios/", 1)[1] if "Scenarios/" in rel else os.path.basename(rel)
    return f"{source_dir}/{rel}"


def run(cmd, **kwargs):
    print("$ " + " ".join(cmd), flush=True)
    return subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace", **kwargs)


def run_template(skate, work, template, summary):
    """Creates the template's project and runs its headless scenarios; returns the number of failures."""
    name, source_dir = TEMPLATES[template]
    project_dir = os.path.join(work, name)
    created = run([skate, "create", name, "--dir", work, "--template", template, "--no-ai-files"], timeout=TIMEOUT_SECONDS)
    if created.returncode != 0 or not glob.glob(os.path.join(project_dir, "*.skateproject")):
        sys.stderr.write(created.stdout + created.stderr)
        error(f"{template}: skate create failed (exit {created.returncode})")
        summary.append(f"| {template} | project not created | | |")
        return 1

    scenarios, left_out = headless_scenarios(project_dir)
    for rel in left_out:
        print(f"::notice::{template}: {rel} left out (image expectations need a GPU; CLI-29)", flush=True)
    if not scenarios:
        error(f"{template}: the project has no headless scenario", file=source_dir)
        return 1

    # Paths relative to the project (skate test resolves them there): short enough for cmd.exe's command line.
    tested = run([skate, "test", project_dir] + scenarios, timeout=TIMEOUT_SECONDS)
    sys.stderr.write(tested.stderr)
    report = parse_report(tested.stdout)
    if report is None:
        sys.stdout.write(tested.stdout)
        error(f"{template}: skate test exited {tested.returncode} without a report (crash?); see the log above")
        summary.append(f"| {template} | no report (exit {tested.returncode}) | | |")
        return 1

    failures = 0
    for scenario in report["scenarios"]:
        label = scenario.get("name") or scenario.get("path")
        status = scenario.get("status")
        file = repo_file(source_dir, scenario.get("path", ""))
        print(f"{template}: {status:7} {scenario.get('path')}  ({label})", flush=True)
        summary.append(f"| {template} | {status} | `{scenario.get('path')}` | {label} |")
        if status != "fail":
            continue
        failures += 1
        failed_checks = [c for c in scenario.get("checks", []) if c.get("status") == "fail"]
        if not failed_checks:
            error(f"Scenario failed: {label}", file=file)
        for check in failed_checks:
            error(f"Scenario failed: {label}: {check.get('expect')}: {check.get('detail')}", file=file, line=check.get("line"))
    if tested.returncode != 0 and failures == 0:
        error(f"{template}: skate test exited {tested.returncode} with no failed scenario in its report")
        failures = 1
    print(f"{template}: {report.get('passed')} passed, {report.get('failed')} failed, {report.get('skipped')} skipped", flush=True)
    return failures


def main(argv):
    if len(argv) < 3:
        sys.stderr.write(__doc__)
        return 2
    skate, work = os.path.abspath(argv[1]), os.path.abspath(argv[2])
    templates = argv[3:] or list(TEMPLATES)
    unknown = [t for t in templates if t not in TEMPLATES]
    if unknown:
        sys.stderr.write(f"unknown template(s): {', '.join(unknown)}\n")
        return 2
    os.makedirs(work, exist_ok=True)
    summary = ["| Template | Status | Scenario | Name |", "|---|---|---|---|"]
    failures = sum(run_template(skate, work, t, summary) for t in templates)
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write("### Scenarios (skate test)\n\n" + "\n".join(summary) + "\n")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
