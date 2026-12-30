"""The check of a `build.sh run editor --script` file before its job is queued (TLG-193).

The operations, their keys and the key names are read from the tables in the worktree's own editor source (UiScript.kt,
UiKeys.kt), so there is no second list to keep up: the worktree whose editor plays the script says what it takes. Only
what costs a window run most often is checked: JSON, operation, unknown and missing keys, key names, a shot name used
twice. The editor checks the rest, and the run ends soon after it refuses a script.
"""
from __future__ import annotations

import json
import re
from pathlib import Path

SOURCES = "src/main/kotlin/com/pafoid/skate/editor/automation"


class Rules:
    """What the editor of [worktree] accepts. Raises LookupError when its source does not hold the tables as read here."""

    def __init__(self, worktree: Path):
        self.sources: dict[str, str] = {}
        for name in ("UiScript.kt", "UiKeys.kt"):
            try:
                self.sources[name] = (worktree / SOURCES / name).read_text(encoding="utf-8").replace("\r\n", "\n")
            except OSError:
                raise LookupError(f"no {SOURCES}/{name} in {worktree}") from None
        self.common = strings(self.table("UiScript.kt", "COMMON", "setOf"))
        self.ops = self.keys_by_op("KEYS")
        self.required = self.keys_by_op("REQUIRED")
        self.modifiers = re.findall(r'"(\w+)" to', self.table("UiKeys.kt", "MODIFIERS", "mapOf"))
        self.named = re.findall(r'"(\w+)" to', self.table("UiKeys.kt", "NAMED", "mapOf"))
        # "a-z, 0-9, f1-f12, ": the ranges beside NAMED, as the editor's own message gives them
        known = re.search(r'val known = "([^"$]*)\$\{NAMED', self.sources["UiKeys.kt"])
        self.ranges = re.findall(r"(\w+)-(\w+)", known.group(1)) if known else []
        if not all((self.common, self.ops, self.required, self.modifiers, self.named, self.ranges)):
            raise LookupError("UiScript.kt or UiKeys.kt no longer holds its tables as tools/herdr/ui_script.py reads them")

    def keys_by_op(self, name: str) -> dict[str, list[str]]:
        return {op: strings(keys) for op, keys in
                re.findall(r'"(\w+)" to setOf\(([^)]*)\)', self.table("UiScript.kt", name, "mapOf"))}

    def table(self, source: str, name: str, call: str) -> str:
        """The text between the parentheses of `val <name> = <call>(...)`."""
        start = re.search(rf"val {name} = {call}\(", self.sources[source])
        if not start:
            raise LookupError(f"{source} has no {name} as tools/herdr/ui_script.py reads it")
        text, depth = self.sources[source][start.end():], 1
        for i, c in enumerate(text):
            depth += (c == "(") - (c == ")")
            if depth == 0:
                return text[:i]
        raise LookupError(f"{source}: {name} does not end")

    def has_key(self, name: str) -> bool:
        return name in self.named or any(in_range(name, first, last) for first, last in self.ranges)


def strings(text: str) -> list[str]:
    return re.findall(r'"(\w+)"', text)


def in_range(name: str, first: str, last: str) -> bool:
    """Whether [name] is in a range such as a-z, 0-9 or f1-f12."""
    if len(first) == 1:
        return len(name) == 1 and first <= name <= last
    prefix = first.rstrip("0123456789")
    number = name.removeprefix(prefix)
    return (name.startswith(prefix) and number.isascii() and number.isdigit()
            and int(first[len(prefix):]) <= int(number) <= int(last[len(prefix):]))


def problems(rules: Rules, text: str) -> list[str]:
    """What the editor would refuse in the script [text], one `line N: ...` per bad step; empty when nothing is."""
    found, shots = [], set()
    for n, raw in enumerate(re.split(r"\r\n|\n|\r", text.lstrip("\ufeff")), 1):
        line = raw.strip()
        if line and not line.startswith("//"):
            why = step_problem(rules, line, shots)
            if why:
                found.append(f"line {n}: {why}")
    return found


def step_problem(rules: Rules, line: str, shots: set[str]) -> str:
    try:
        step = json.loads(line)
    except ValueError as e:
        return f"not valid JSON ({e})"
    if not isinstance(step, dict):
        return "a step must be a JSON object"
    op = step.get("op")
    if not isinstance(op, str) or op not in rules.ops:
        return (f"unknown op '{op}'" if "op" in step else "missing 'op'") + f" (one of {', '.join(rules.ops)})"
    allowed = rules.common + rules.ops[op]
    unknown = [k for k in step if k not in allowed]
    if unknown:
        return f"unknown key '{unknown[0]}' for '{op}' (expected {', '.join(allowed)})"
    missing = [k for k in rules.required.get(op, ()) if step.get(k) is None]
    if missing:
        return f"missing '{missing[0]}' for '{op}'"
    if op == "shot" and isinstance(step.get("name"), str):
        if step["name"] in shots:
            return f"another shot is already named '{step['name']}'"
        shots.add(step["name"])
    for key in ("keys", "mods"):
        if isinstance(step.get(key), str):
            why = chord_problem(rules, step[key], modifiers_only=key == "mods")
            if why:
                return why
    return ""


def chord_problem(rules: Rules, text: str, modifiers_only: bool) -> str:
    parts = [p.strip() for p in text.lower().split("+")]
    for part in parts if modifiers_only else parts[:-1]:
        if part not in rules.modifiers:
            return f"unknown modifier '{part}' in '{text}' ({', '.join(rules.modifiers)})"
    if modifiers_only or rules.has_key(parts[-1]):
        return ""
    ranges = ", ".join(f"{a}-{b}" for a, b in rules.ranges)
    return f"unknown key '{parts[-1]}' in '{text}' ({ranges}, {', '.join(rules.named)})"
