#!/usr/bin/env python3
"""Claude Code PreToolUse hook for Bash (TLG-157, registered in .claude/settings.json).

Refuses two commands that break when a time limit cuts them:
- the shell `timeout` command around tools/herdr/build.sh, except its ping, status and log commands;
- `git merge` when the call has neither run_in_background nor a tool timeout of 600000 ms, except --abort, --continue
  and --quit. A merge on /mnt/c outlives the default 120 s, moves to the background and races the next git command.

The command is parsed into its simple commands (quotes, heredocs, comments, $(...), backticks, `bash -c`), so text that
only mentions these commands passes. Reads the hook JSON on stdin; prints a deny decision or nothing. Any parse failure
lets the command through.
"""
import json
import re
import sys

LONG_MS = 600000
BUILD_ALLOWED = {"ping", "status", "log"}
MERGE_ALLOWED = {"--abort", "--continue", "--quit"}

KEYWORDS = {"if", "then", "elif", "else", "while", "until", "do", "!", "{", "time"}
SHELLS = {"bash", "sh", "dash", "zsh"}
# Commands that run the command in their arguments, with their options that take a separate value.
WRAPPERS = {
    "timeout": {"-k", "-s", "--kill-after", "--signal"},
    "env": {"-u", "-C", "--unset", "--chdir"},
    "nice": {"-n", "--adjustment"},
    "stdbuf": {"-i", "-o", "-e", "--input", "--output", "--error"},
    "exec": {"-a"},
    "nohup": set(), "setsid": set(), "command": set(), "time": {"-f", "-o"},
}
GIT_VALUE_OPTS = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env", "--super-prefix"}
ASSIGNMENT = re.compile(r"[A-Za-z_][A-Za-z0-9_]*\+?=")

BUILD_REASON = (
    "Refused (TLG-157): never wrap tools/herdr/build.sh in the shell `timeout` command; it cuts the client while the "
    "queued job keeps running. Call build.sh without it and set the Bash tool's own timeout parameter to 600000 (ms), "
    "or use run_in_background. The client itself returns exit 75 after at most 540 s while the job still runs: then "
    "call `tools/herdr/build.sh wait <id>`. `timeout` is fine around build.sh ping, status and log."
)
MERGE_REASON = (
    "Refused (TLG-157): a git merge in these worktrees can outlive the default 120 s tool limit, move to the "
    "background and race your next git command. Run the same command again with the Bash tool's timeout parameter set "
    "to 600000 (ms), or with run_in_background and wait for its notification, and run no other git command in the "
    "worktree until it ends."
)


class Parser:
    """Splits shell text into simple commands, each a list of unquoted words without redirections."""

    def __init__(self, text):
        self.s, self.i, self.commands = text, 0, []

    def parse(self, nested=False):
        """Parses to the end of the text or, when nested, past the `)` that closes a command substitution."""
        s, words, word, depth = self.s, [], None, 0
        heredocs, redirect = [], None

        def end_word():
            nonlocal word, redirect
            if word is None:
                return
            if redirect in ("<<", "<<-"):
                heredocs.append((word, redirect == "<<-"))
            elif redirect is None:
                words.append(word)
            word = redirect = None

        def end_command():
            nonlocal words, redirect
            end_word()
            redirect = None
            if words:
                self.commands.append(words)
            words = []

        while self.i < len(s):
            c = s[self.i]
            if c == "\\":
                if s[self.i + 1:self.i + 2] != "\n":
                    word = (word or "") + s[self.i + 1:self.i + 2]
                self.i += 2
            elif c == "'":
                end = s.index("'", self.i + 1)
                word = (word or "") + s[self.i + 1:end]
                self.i = end + 1
            elif s.startswith("$'", self.i):
                m = re.compile(r"\$'((?:[^'\\]|\\.)*)'", re.S).match(s, self.i)
                if not m:
                    raise ValueError("unterminated $'")
                word = (word or "") + m.group(1)
                self.i = m.end()
            elif c == '"':
                word = (word or "") + self.double_quoted()
            elif c == "`" or s.startswith("$(", self.i):
                word = (word or "") + self.substitution()
            elif c == "#" and word is None:
                end = s.find("\n", self.i)
                self.i = len(s) if end < 0 else end
            elif c == "\n":
                end_command()
                self.i += 1
                for delimiter, tabs in heredocs:
                    self.skip_heredoc(delimiter, tabs)
                heredocs = []
            elif c in " \t\r":
                end_word()
                self.i += 1
            elif c in "<>" or s.startswith("&>", self.i):
                if word is not None and word.isdigit():
                    word = None
                end_word()
                redirect = re.compile(r"&>>?|<<<|<<-|<<|<>|>>|>\||[<>]&|[<>]").match(s, self.i).group()
                self.i += len(redirect)
            elif c in ";&|()":
                end_command()
                self.i += 1
                if c == "(":
                    depth += 1
                elif c == ")":
                    if nested and depth == 0:
                        return
                    depth = max(0, depth - 1)
            else:
                word = (word or "") + c
                self.i += 1
        if nested or heredocs:
            raise ValueError("unterminated substitution or heredoc")
        end_command()

    def double_quoted(self):
        s, out = self.s, ""
        self.i += 1
        while self.i < len(s):
            c = s[self.i]
            if c == '"':
                self.i += 1
                return out
            if c == "\\":
                following = s[self.i + 1:self.i + 2]
                out += "" if following == "\n" else following if following in '"\\$`' else c + following
                self.i += 2
            elif c == "`" or s.startswith("$(", self.i):
                out += self.substitution()
            else:
                out += c
                self.i += 1
        raise ValueError("unterminated double quote")

    def substitution(self):
        """Parses the commands in $(...) or backticks; the word keeps `$()` in its place."""
        s = self.s
        if s[self.i] == "`":
            m = re.compile(r"`((?:[^`\\]|\\.)*)`", re.S).match(s, self.i)
            if not m:
                raise ValueError("unterminated backtick")
            self.commands += commands(re.sub(r"\\([`\\$])", r"\1", m.group(1)))
            self.i = m.end()
        elif s.startswith("$((", self.i):
            depth = 0
            for j in range(self.i + 1, len(s)):
                depth += {"(": 1, ")": -1}.get(s[j], 0)
                if depth == 0:
                    self.i = j + 1
                    break
            else:
                raise ValueError("unterminated arithmetic")
        else:
            self.i += 2
            self.parse(nested=True)
        return "$()"

    def skip_heredoc(self, delimiter, tabs):
        while self.i < len(self.s):
            end = self.s.find("\n", self.i)
            end = len(self.s) if end < 0 else end
            line = self.s[self.i:end].rstrip("\r")
            self.i = end + 1
            if (line.lstrip("\t") if tabs else line) == delimiter:
                return
        raise ValueError("unterminated heredoc")


def commands(text):
    parser = Parser(text)
    parser.parse()
    return parser.commands


def skip_options(words, value_opts):
    i = 0
    while i < len(words) and words[i].startswith("-") and words[i] != "-":
        if words[i] == "--":
            return words[i + 1:]
        i += 2 if words[i] in value_opts else 1
    return words[i:]


def resolve(words, timed=False):
    """Yields (words, timed) for the program(s) a simple command runs, without keywords, assignments and wrappers."""
    while words:
        name = words[0].rsplit("/", 1)[-1]
        if words[0] in KEYWORDS or ASSIGNMENT.match(words[0]):
            words = words[1:]
        elif name in WRAPPERS:
            words = skip_options(words[1:], WRAPPERS[name])
            if name == "timeout":
                words, timed = words[1:], True
        elif name in SHELLS:
            options = []
            words = words[1:]
            while words and words[0].startswith(("-", "+")):
                options.append(words[0])
                words = words[2:] if words[0] in ("-o", "+o", "-O", "+O") else words[1:]
            if any(re.fullmatch(r"-[a-z]*c[a-z]*", o) for o in options):
                for inner in commands(words[0]) if words else []:
                    yield from resolve(inner, timed)
                return
        else:
            yield words, timed
            return


def is_herd_build(program):
    return program in ("build.sh", "./build.sh") or program.endswith("herdr/build.sh")


def is_merge(words):
    if words[0].rsplit("/", 1)[-1] not in ("git", "git.exe"):
        return False
    args = skip_options(words[1:], GIT_VALUE_OPTS)
    return args[:1] == ["merge"] and not MERGE_ALLOWED.intersection(args)


def check(tool_input):
    command = tool_input.get("command")
    if not isinstance(command, str) or not ("build.sh" in command or "merge" in command):
        return None
    limit = tool_input.get("timeout")
    has_time = tool_input.get("run_in_background") is True or (limit is not None and float(limit) >= LONG_MS)
    for simple in commands(command):
        for words, timed in resolve(simple):
            if timed and is_herd_build(words[0]) and words[1:2] and words[1] not in BUILD_ALLOWED:
                return BUILD_REASON
            if not has_time and is_merge(words):
                return MERGE_REASON
    return None


def main():
    try:
        reason = check(json.load(sys.stdin)["tool_input"])
    except (ValueError, TypeError, KeyError, AttributeError, RecursionError):
        return 0
    if reason:
        json.dump({"hookSpecificOutput": {"hookEventName": "PreToolUse", "permissionDecision": "deny",
                                          "permissionDecisionReason": reason}}, sys.stdout)
        print()
    return 0


if __name__ == "__main__":
    sys.exit(main())
