"""GameEngine.md rule 13 for Kotlin sources: which files it covers and which comment lines it refuses.

Shared by comment-guard.py (the Edit/Write hook), hooks/pre-commit and comment-scan.sh. It mirrors
CommentRulesGuardTest (guards module): `disallowed` is its disallowedCommentLines, `forbidden` its forbidden,
`is_scanned` its sources(). comment_rules_cases.txt holds the cases that both sides must answer alike.
"""
import collections
import os
import re

TASK = re.compile(r"\b(REN|VK|AND|AST|ECS|PHY|ANI|AUD|INP|GPL|GUI|SCR|NET|EDT|TLG|QA|BUG)-\d+|§\s*\d")
BANNER = re.compile(r"^//\s*([-=*#~]{3,}|region\b|endregion\b)")
CODE = re.compile(r"^//\s*(val |var |fun |if \(|for \(|while \(|return\b|import |[A-Za-z_][\w.]*\(.*\)\s*$|[A-Za-z_][\w.]*\s*=\s*\S|\}|\{$)")

KINDS = ("taskid", "banner", "code", "kdoc", "line")
FORBIDDEN = ("taskid", "banner", "code")
LABEL = {"taskid": "task ID or design section", "banner": "banner", "code": "commented-out code",
         "kdoc": "KDoc outside engine-runtime/engine-desktop", "line": "comment"}

ALLOWED = ("The only comments allowed are KDoc on public API in engine-runtime/engine-desktop, without task IDs or design "
           "sections. Delete the comment and put the why in the commit message; make the code say the rest through naming.")

SKIPPED_DIRS = {"build", ".gradle"}
NOT_PRODUCT = {"tools/cli", "tools/mcp", "android", "guards"}
INCLUDE = re.compile(r"""include\s*\(?([^)\n]*)""")
PROJECT_PATH = re.compile(r"""['"]:([\w:-]+)['"]""")
LINE_BREAK = re.compile(r"\r\n|\n|\r")

Comment = collections.namedtuple("Comment", "line kind text kdoc")


def split_lines(text):
    """The lines as Kotlin's lines() splits them (str.splitlines also breaks on form feeds and U+2028)."""
    return LINE_BREAK.split(text)


def classify(lines):
    """Yields a Comment for every comment line of a Kotlin source; `kdoc` is True inside a /** block.

    Lines inside a raw string (triple quotes) are string content, such as a guard test's fixture source, not comments.
    """
    in_block = False
    in_raw = False
    kdoc = False
    for i, raw in enumerate(lines, 1):
        s = raw.strip()
        if in_raw:
            if s.count('"""') % 2:
                in_raw = False
            continue
        if in_block:
            if "*/" in s:
                in_block = False
        elif s.startswith("/*"):
            kdoc = s.startswith("/**")
            in_block = "*/" not in s
        elif s.startswith("//"):
            kdoc = False
        else:
            if s.count('"""') % 2:
                in_raw = True
            continue
        if TASK.search(s):
            kind = "taskid"
        elif BANNER.match(s):
            kind = "banner"
        elif s.startswith("//") and CODE.match(s):
            kind = "code"
        else:
            kind = "kdoc" if kdoc else "line"
        yield Comment(i, kind, s, kdoc)


def forbidden(lines):
    """The comment lines refused in every file, engine KDoc included."""
    return [c for c in classify(lines) if c.kind in FORBIDDEN]


def is_engine(path):
    return path.startswith(("engine-runtime/", "engine-desktop/"))


def disallowed(path, lines):
    """The comment lines the guard's per-file ratchet counts: all but KDoc in the engine modules."""
    engine = is_engine(path)
    return [c for c in classify(lines) if not (engine and c.kdoc)]


def nested_openers(lines):
    """The comment lines with a nested /* that leaves the comment open: Kotlin nests block comments, so a path such as
    a/*.kt in a KDoc swallows the code after it. A pair closed inside the comment (Code/**/*.kt) is harmless."""
    found = []
    depth = 0
    in_raw = False
    for i, raw in enumerate(lines, 1):
        s = raw.strip()
        odd = s.count('"""') % 2
        if in_raw:
            in_raw = not odd
            continue
        rest = s
        if not depth:
            if not s.startswith("/*"):
                in_raw = bool(odd) and not s.startswith("//")
                continue
            depth, rest = 1, s[2:]
        nested = False
        for token in re.findall(r"/\*|\*/", rest):
            depth += 1 if token == "/*" else -1
            nested = nested or token == "/*"
            if not depth:
                break
        if depth and nested and (depth > 1 or s.endswith("*/")):
            found.append(Comment(i, "nested", s, True))
            depth = 0 if s.endswith("*/") else 1
    return found


def gained(path, lines, old_path, old_lines, scanned):
    """The comment lines a change adds to a file, empty unless its count of refused lines grows.

    The guard's ratchet applies to the files it scans; the forbidden kinds count in every file.
    """
    pairs = [(forbidden(lines), forbidden(old_lines))]
    if scanned:
        pairs.append((disallowed(path, lines), disallowed(old_path, old_lines)))
    new = {}
    for after, before in pairs:
        if len(after) > len(before):
            new.update((c.line, c) for c in unmatched(after, before))
    return [new[line] for line in sorted(new)]


def unmatched(after, before):
    """The comments of `after` without a counterpart of the same text in `before`."""
    left = collections.Counter(c.text for c in before)
    out = []
    for c in after:
        if left[c.text]:
            left[c.text] -= 1
        else:
            out.append(c)
    return out


def scan_roots(top):
    """The folders the guard scans, relative to the checkout `top`."""
    with open(os.path.join(top, "settings.gradle"), encoding="utf-8") as f:
        text = "\n".join(line for line in split_lines(f.read()) if not line.lstrip().startswith("//"))
    modules = [""] + [m.replace(":", "/") for inc in INCLUDE.findall(text) for m in PROJECT_PATH.findall(inc)]
    roots = ["tools", "android"]
    for module in dict.fromkeys(modules):
        for source_set in ("test", "testFixtures") if module in NOT_PRODUCT else ("main", "test", "testFixtures"):
            roots.append(f"{module}/src/{source_set}/kotlin".lstrip("/"))
    return roots


def is_scanned(path, roots):
    """Whether the guard reads this file (`path` relative to the checkout, `roots` from scan_roots)."""
    if "/" not in path:
        return path.endswith(".kts") or path == "settings.gradle"
    if not path.endswith((".kt", ".kts")):
        return False
    return any(path.startswith(root + "/") and not SKIPPED_DIRS.intersection(path[len(root) + 1:].split("/")[:-1])
               for root in roots)


def sources(top):
    """Every file the guard reads, relative to `top`, sorted."""
    roots = scan_roots(top)
    found = {f for f in os.listdir(top) if is_scanned(f, roots) and os.path.isfile(os.path.join(top, f))}
    for root in roots:
        for folder, dirs, files in os.walk(os.path.join(top, root)):
            dirs[:] = [d for d in dirs if d not in SKIPPED_DIRS]
            rel = os.path.relpath(folder, top).replace(os.sep, "/")
            found.update(f"{rel}/{f}" for f in files if f.endswith((".kt", ".kts")))
    return sorted(found)
