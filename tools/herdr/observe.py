#!/usr/bin/env python3
"""The herd's only way to log a task observation (TLG-160).

  tools/herdr/observe.py <slug> --title '...' --area '...' --context '...' [--target FILE]... [--skill NAME]...
                         [--siblings '...'] [--commands '...'] [--type internal|open-source] [--body -|FILE] [--new]
  tools/herdr/observe.py [<slug>] --extend <number> --context '...' [--title '...'] [--body -|FILE]

A new entry gets its number and file from the task-observer skill's new-observation.sh, then the whole frontmatter in one
write. Before that, the title and slug are compared with those of every open entry (frontmatter only): when one is
similar, nothing is written, the matches are listed and the exit code is 3. Run the same command again with --extend
<number> for the same finding (adds the instance to that entry's body and session_context), or with --new for a
different one. Check and write happen under one lock, so of two agents logging the same finding at the same moment the
second sees the first one's entry.

--body - reads the Markdown body from stdin; without --body the printed file still needs one.
Prints the entry's path. Exit: 0 written, 1 failed, 2 bad arguments, 3 similar open entries.

  TASK_OBSERVER_ROOT   workspace root (default: ~/.claude); the log is <root>/skill-observations/observation-log/
  TASK_OBSERVER_SKILL  the skill's folder (default: ~/.claude/skills/task-observer)
"""
import argparse
import datetime
import fcntl
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path

# Calibrated on the 142 entries of 2026-12-22: at 0.35 the known repeats match and one or two unrelated pairs do.
SIMILAR = 0.35
MIN_SHARED_WORDS = 2
MAX_LISTED = 5
LOCK_WAIT_S = 60

STOP_WORDS = set(
    "a an and are as at be been but by can did do does for from had has have in into is it its itself may must no not "
    "of on only or so than that the their them then there they this to too under up was were when where which while "
    "with within without".split())


def fail(message, code=1):
    print(f"observe: {message}", file=sys.stderr)
    sys.exit(code)


def stem(word):
    for suffix in ("ing", "ed", "es", "s"):
        if word.endswith(suffix) and len(word) - len(suffix) >= 3 and not word.endswith("ss"):
            word = word[:-len(suffix)]
            break
    if len(word) > 3 and word[-1] == word[-2]:
        word = word[:-1]
    return word[:-1] if len(word) > 3 and word.endswith("e") else word


def words(text):
    """The comparable words of a title or slug: stemmed, without task IDs, numbers and stop words."""
    text = re.sub(r"\b[A-Z]{2,4}-\d+[a-z]?\b", " ", text).lower()
    return {stem(w) for w in re.findall(r"[a-z0-9]+", text) if len(w) > 1 and not w.isdigit() and w not in STOP_WORDS}


def similarity(a, b):
    shared = len(a & b)
    return 2 * shared / (len(a) + len(b)) if shared >= MIN_SHARED_WORDS else 0.0


def quoted(text):
    """A one-line YAML double-quoted scalar (JSON's escapes are a subset of YAML's)."""
    text = " ".join(text.split()).encode("utf-8", "replace").decode("utf-8")
    return json.dumps(text, ensure_ascii=False)


def scalar(raw):
    """The text of a one-line frontmatter value: double-quoted, single-quoted or bare."""
    raw = raw.strip()
    if raw.startswith('"'):
        end = re.match(r'"((?:[^"\\]|\\.)*)"', raw)
        if not end:
            return None
        try:
            return json.loads(end.group(0))
        except ValueError:
            return end.group(1)
    if raw.startswith("'"):
        end = re.match(r"'((?:[^']|'')*)'", raw)
        return end.group(1).replace("''", "'") if end else None
    return re.sub(r"(^|\s)#.*$", "", raw).strip()


def frontmatter(path):
    """The top-level fields of an entry, reading no further than its closing '---'. Empty for a file without a header."""
    fields = {}
    try:
        with open(path, encoding="utf-8-sig", errors="replace") as f:
            if f.readline().strip() != "---":
                return {}
            for line in f:
                if line.rstrip() == "---":
                    break
                key, colon, value = line.partition(":")
                if colon and re.fullmatch(r"[a-z_]+", key):
                    fields[key] = scalar(value)
    except FileNotFoundError:
        pass  # archived by another writer's sweep since the listing
    return fields


def is_open(fields):
    return (fields.get("status") or "open") == "open"


def similar_entries(log, slug, title):
    wanted = words(title) | words(slug.replace("-", " "))
    found = []
    for path in sorted(log.glob("[0-9]*.md")):
        fields = frontmatter(path)
        if not is_open(fields):
            continue
        number, _, its_slug = path.stem.partition("-")
        its_title = fields.get("title") or ""
        score = 1.0 if its_slug == slug else similarity(wanted, words(its_title) | words(its_slug.replace("-", " ")))
        if score >= SIMILAR:
            found.append((score, number, its_slug, its_title))
    return sorted(found, key=lambda e: (-e[0], e[1]))


def header(number, args, today):
    def listed(values):
        return "[" + ", ".join(quoted(v) for v in values) + "]"

    return "\n".join([
        "---",
        f"id: {number}",
        f"title: {quoted(args.title)}",
        "status: open",
        f"type: {args.type}",
        f"skill: {listed(args.skill)}",
        "proposes_skill: []",
        f"target_file: {listed(args.target)}",
        f"siblings_checked: {quoted(args.siblings)}",
        f"area: {quoted(args.area)}",
        f"date: {today}",
        f"session_context: {quoted(args.context)}",
        "parked_until:",
        "resolved:",
        "resolution:",
        "reference:",
        f"commands_verified: {quoted(args.commands)}",
        "---",
        "",
    ])


def create(root, args, body, today):
    skill = Path(os.environ.get("TASK_OBSERVER_SKILL") or Path.home() / ".claude/skills/task-observer")
    script = skill / "scripts/new-observation.sh"
    if not script.is_file():
        fail(f"no {script}: the task-observer skill is not installed")
    done = subprocess.run(["bash", str(script), args.slug, str(root)], stdout=subprocess.PIPE, text=True)
    path = Path(done.stdout.strip())
    if done.returncode or not path.is_file():
        fail("new-observation.sh created no entry")
    number = path.name.partition("-")[0]
    path.write_text(header(number, args, today) + (f"\n{body}\n" if body else ""), encoding="utf-8", newline="")
    return path


def extend(log, args, body, today):
    matches = [p for p in log.glob("[0-9]*.md") if int(re.match(r"\d+", p.name).group()) == args.extend]
    if len(matches) != 1:
        fail(f"{len(matches)} entries numbered {args.extend:04d} in {log}")
    path = matches[0]
    if not is_open(frontmatter(path)):
        fail(f"{path.name} is not open; file a new entry with --new")
    text = path.read_bytes().decode("utf-8")
    eol = "\r\n" if "\r\n" in text else "\n"
    lines = text.split(eol)
    close = next((i for i, line in enumerate(lines) if i and line.rstrip() == "---"), None)
    if lines[0].lstrip("\ufeff").rstrip() != "---" or close is None:
        fail(f"{path.name} has no complete header; add the instance by hand")
    at = next((i for i in range(1, close) if lines[i].startswith("session_context:")), None)
    instance = f"{today}: {args.context}"
    if at is None:
        lines.insert(close, f"session_context: {quoted(instance)}")
    else:
        old = scalar(lines[at].partition(":")[2])
        if old is None or old[:1] in ("|", ">") or lines[at + 1][:1] in (" ", "\t"):
            fail(f"{path.name} has a multi-line session_context; add the instance by hand")
        lines[at] = "session_context: " + quoted(f"{old}; {instance}" if old else instance)
    seen = f"{args.title} ({args.context})" if args.title else args.context
    note = f"**Seen again {today}:** {' '.join(seen.split())}" + (f"\n\n{body}" if body else "")
    text = eol.join(lines).rstrip() + eol * 2 + note.replace("\n", eol) + eol
    # Replaced in one step, so a reader never sees half an entry.
    draft = path.with_name(f".{path.name}.tmp")
    draft.write_bytes(text.encode("utf-8"))
    os.replace(draft, path)
    return path


def lock(folder):
    """Held until the process ends."""
    handle = open(folder / ".observe.lock", "a")
    deadline = time.monotonic() + LOCK_WAIT_S
    while True:
        try:
            fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
            return handle
        except BlockingIOError:
            if time.monotonic() > deadline:
                fail(f"another agent has held {folder / '.observe.lock'} for {LOCK_WAIT_S} s; try again")
            time.sleep(0.05)


def parse():
    p = argparse.ArgumentParser(prog="observe.py", allow_abbrev=False, description=__doc__,
                                formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("slug", nargs="?")
    p.add_argument("--title", default="")
    p.add_argument("--area", default="")
    p.add_argument("--context", default="", help="the task you were on when it happened")
    p.add_argument("--target", action="append", default=[], help="file the fix belongs in; repeatable")
    p.add_argument("--skill", action="append", default=[], help="skill the fix belongs in; repeatable")
    p.add_argument("--siblings", default="not checked (herd light mode)")
    p.add_argument("--commands", default="not stated by the logging agent")
    p.add_argument("--type", choices=["internal", "open-source"], default="internal")
    p.add_argument("--body", help="'-' for stdin, or a file")
    how = p.add_mutually_exclusive_group()
    how.add_argument("--new", action="store_true", help="file a new entry although similar ones are open")
    how.add_argument("--extend", type=int, metavar="NUMBER", help="add this instance to an open entry")
    args = p.parse_args()
    needed = ["context"] if args.extend is not None else ["slug", "title", "area", "context"]
    missing = [n for n in needed if not (getattr(args, n) or "").strip()]
    if missing:
        p.error("missing " + ", ".join(n if n == "slug" else f"--{n}" for n in missing))
    return args


def main():
    args = parse()
    root = Path(os.environ.get("TASK_OBSERVER_ROOT") or Path.home() / ".claude").absolute()
    log = root / "skill-observations/observation-log"
    if not log.is_dir():
        fail(f"no observation log at {log}")
    body = ""
    if args.body:
        try:
            raw = sys.stdin.buffer.read() if args.body == "-" else Path(args.body).read_bytes()
        except OSError as e:
            fail(f"cannot read the body: {e}", 2)
        body = raw.decode("utf-8", "replace").replace("\r\n", "\n").strip()
    today = datetime.date.today().isoformat()

    held = lock(log.parent)
    if args.extend is not None:
        path = extend(log, args, body, today)
    else:
        similar = [] if args.new else similar_entries(log, args.slug, args.title)
        if similar:
            print("observe: nothing written, similar entries are open:", file=sys.stderr)
            for _, number, slug, title in similar[:MAX_LISTED]:
                print(f"  {number} {slug}: {title}", file=sys.stderr)
            if len(similar) > MAX_LISTED:
                print(f"  and {len(similar) - MAX_LISTED} more", file=sys.stderr)
            print("Same finding: run the same command again with --extend <number>. A different one: with --new.",
                  file=sys.stderr)
            sys.exit(3)
        path = create(root, args, body, today)
    held.close()
    print(path)
    if not body and args.extend is None:
        print("observe: now write the body into it: Issue, Suggested improvement, Principle", file=sys.stderr)


if __name__ == "__main__":
    main()
