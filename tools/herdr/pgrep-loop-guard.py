#!/usr/bin/env python3
"""Claude Code PreToolUse hook for Bash (TLG-101, registered in .claude/settings.json).

Refuses a command that waits in an until/while loop on `pgrep -f <pattern>` (or -af, --full, ...) when the pattern
is not bracket-escaped. The loop runs in `bash -c "<whole command>"`, so its own command line holds the pattern,
pgrep -f always finds it and the wait never ends. A pattern such as '[g]it merge' does not match its own text.

Reads the hook JSON on stdin; prints a deny decision or nothing. Any parse failure lets the command through.
"""
import json
import re
import shlex
import sys

# pgrep options that take a value (procps-ng), so the value is not read as the pattern.
VALUE_OPTS = {"-d", "-g", "-G", "-P", "-s", "-t", "-u", "-U", "-F", "--delimiter", "--pgroup", "--group",
              "--parent", "--session", "--terminal", "--euid", "--uid", "--pidfile", "--ns", "--nslist",
              "--signal", "--runstates", "--cgroup", "--env"}
SHORT_VALUE_LETTERS = set("dgGPstuUF")
LOOP_WORDS = {"until", "while"}
BRACKET = re.compile(r"\[[^\]]+\]")

REASON = (
    "Refused (TLG-101): {cmd} inside an until/while loop matches the loop's own shell, whose command line holds "
    "the pattern, so the wait never ends. Wait on state instead: `tools/herdr/build.sh wait <id>` for a build, "
    "`git status` or `git rev-parse -q --verify MERGE_HEAD` for a merge, or run the long command with "
    "run_in_background and wait for its notification. If you must poll a process, bracket-escape the pattern: "
    "pgrep -f '[g]it merge'."
)


def tokens(command):
    lexer = shlex.shlex(command, posix=True, punctuation_chars=True)
    lexer.whitespace_split = True
    lexer.commenters = ""
    return list(lexer)


def is_operator(tok):
    return tok != "" and all(c in "();<>|&" for c in tok)


def full_match(opt):
    if opt == "--full":
        return True
    return opt.startswith("-") and not opt.startswith("--") and "f" in opt[1:] and opt[1:].isalpha()


def unescaped_pgreps(toks):
    """Yields 'pgrep <opts> <pattern>' for each pgrep -f whose pattern has no [x] class."""
    for i, tok in enumerate(toks):
        if tok.rsplit("/", 1)[-1] != "pgrep":
            continue
        full, pattern, j = False, None, i + 1
        while j < len(toks) and not is_operator(toks[j]):
            t = toks[j]
            if t.startswith("-") and len(t) > 1:
                full = full or full_match(t)
                takes_value = t in VALUE_OPTS or (
                    not t.startswith("--") and t[-1] in SHORT_VALUE_LETTERS and t[1:].isalpha())
                if takes_value and "=" not in t:
                    j += 1
            elif pattern is None:
                pattern = t
            j += 1
        if full and pattern is not None and not BRACKET.search(pattern):
            yield f"`pgrep -f {shlex.quote(pattern)}`"


def check(command):
    try:
        toks = tokens(command)
    except ValueError:
        return None
    if not LOOP_WORDS.intersection(toks):
        return None
    hits = list(unescaped_pgreps(toks))
    return REASON.format(cmd=", ".join(hits)) if hits else None


def main():
    try:
        data = json.load(sys.stdin)
        command = data.get("tool_input", {}).get("command", "")
    except (ValueError, AttributeError):
        return 0
    if not isinstance(command, str) or "pgrep" not in command:
        return 0
    reason = check(command)
    if reason:
        json.dump({"hookSpecificOutput": {"hookEventName": "PreToolUse", "permissionDecision": "deny",
                                          "permissionDecisionReason": reason}}, sys.stdout)
        print()
    return 0


if __name__ == "__main__":
    sys.exit(main())
