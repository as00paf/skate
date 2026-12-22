#!/usr/bin/env python3
"""Claude Code PreToolUse hook for Edit and Write (TLG-158, registered in .claude/settings.json).

Applies the change in memory and refuses it when a .kt/.kts file that CommentRulesGuardTest scans gains comment lines
rule 13 refuses, compared with the file on disk (not with config/comment-baseline.txt), or gains a nested /* that leaves
a comment open. Rules: comment_rules.py. Reads the hook JSON on stdin; prints a deny decision or nothing. A file outside
a Skate checkout, an edit that does not apply and any failure let the call through; hooks/pre-commit checks again.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from comment_rules import ALLOWED, LABEL, gained, is_scanned, nested_openers, scan_roots, split_lines, unmatched

SHOWN = 10


def checkout_of(path):
    """The Skate checkout (main or worktree) that holds `path`, or None."""
    folder = os.path.dirname(path)
    while not os.path.exists(os.path.join(folder, ".git")):
        parent = os.path.dirname(folder)
        if parent == folder:
            return None
        folder = parent
    return folder if os.path.isfile(os.path.join(folder, "tools/herdr/comment_rules.py")) else None


def read(path):
    try:
        with open(path, encoding="utf-8", errors="replace", newline="") as f:
            return f.read().replace("\r\n", "\n")
    except FileNotFoundError:
        return ""


def after_edit(tool, args, before):
    """The file's text after the call, or None when the tool itself would refuse the edit."""
    if tool == "Write":
        return args["content"].replace("\r\n", "\n")
    old, new = (args[k].replace("\r\n", "\n") for k in ("old_string", "new_string"))
    if not old:
        return None if before else new
    count = before.count(old)
    if not count or (count > 1 and not args.get("replace_all")):
        return None
    return before.replace(old, new)


def check(call):
    tool, args = call["tool_name"], call["tool_input"]
    if tool not in ("Edit", "Write") or not args["file_path"].endswith((".kt", ".kts")):
        return None
    path = os.path.realpath(os.path.join(call.get("cwd") or os.getcwd(), args["file_path"]))
    top = checkout_of(path)
    if not top:
        return None
    rel = os.path.relpath(path, top).replace(os.sep, "/")
    if not is_scanned(rel, scan_roots(top)):
        return None
    before = read(path)
    after = after_edit(tool, args, before)
    if after is None:
        return None
    old, new = split_lines(before), split_lines(after)
    parts = []
    comments = gained(rel, new, rel, old, True)
    if comments:
        parts += [f"Refused (GameEngine.md rule 13): this change adds comment lines to {rel}:", *show(comments), ALLOWED]
    openers = nested_openers(new)
    if len(openers) > len(nested_openers(old)):
        parts += [f"Refused: a nested /* leaves a comment open in {rel}; Kotlin nests block comments, so the code after "
                  "it is swallowed. Write the path or pattern without /*:", *show(unmatched(openers, nested_openers(old)))]
    return "\n".join(parts)


def show(comments):
    lines = [f"  line {c.line}: {LABEL.get(c.kind, 'nested /*')}: {c.text[:120]}" for c in comments[:SHOWN]]
    return lines + [f"  and {len(comments) - SHOWN} more"] * (len(comments) > SHOWN)


def main():
    try:
        reason = check(json.load(sys.stdin))
    except Exception:
        return 0
    if reason:
        json.dump({"hookSpecificOutput": {"hookEventName": "PreToolUse", "permissionDecision": "deny",
                                          "permissionDecisionReason": reason}}, sys.stdout)
        print()
    return 0


if __name__ == "__main__":
    sys.exit(main())
