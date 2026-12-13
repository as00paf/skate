"""GameEngine.md rule 13 comment patterns, shared by comment-scan.sh and hooks/pre-commit (comment-check.py)."""
import re

TASK = re.compile(r"\b(REN|VK|AND|AST|ECS|PHY|ANI|AUD|INP|GPL|GUI|SCR|NET|EDT|TLG|QA|BUG)-\d+|§\s*\d")
BANNER = re.compile(r"^//\s*([-=*#~]{3,}|region\b|endregion\b)")
CODE = re.compile(r"^//\s*(val |var |fun |if \(|for \(|while \(|return\b|import |[A-Za-z_][\w.]*\(.*\)\s*$|[A-Za-z_][\w.]*\s*=\s*\S|\}|\{$)")

KINDS = ("taskid", "banner", "code", "kdoc", "line")
FORBIDDEN = ("taskid", "banner", "code")


def classify(lines):
    """Yields (line number, kind, stripped text) for every comment line of a Kotlin source.

    Lines inside a raw string (triple quotes) are string content, such as a guard test's fixture source, not comments.
    """
    in_block = False
    in_raw = False
    for i, raw in enumerate(lines, 1):
        s = raw.strip()
        kind = None
        if in_raw:
            if s.count('"""') % 2:
                in_raw = False
            continue
        if in_block:
            kind = "kdoc"
            if "*/" in s:
                in_block = False
        elif s.startswith("/*"):
            kind = "kdoc"
            in_block = "*/" not in s
        elif s.startswith("//"):
            kind = "line"
        if not kind:
            if s.count('"""') % 2:
                in_raw = True
            continue
        if TASK.search(s):
            kind = "taskid"
        elif BANNER.match(s):
            kind = "banner"
        elif s.startswith("//") and CODE.match(s):
            kind = "code"
        yield i, kind, s
