#!/usr/bin/env bash
# Comment census for GameEngine.md rule 13, per owning domain (comment-cleanup round).
#   comment-scan.sh                 per-domain totals
#   comment-scan.sh <PREFIX>        per-file counts for one domain (REN, EDT, ...), worst first
#   comment-scan.sh <PREFIX> -v     also print every task-id, banner and commented-out-code line
# Kinds: taskid (comment naming a task such as REN-12), banner (// --- or // ===), code (commented-out code),
# kdoc (/** ... */ lines), line (other // or /* comments). Kotlin sources only (src/main, src/test, tools/*/src).
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
exec python3 -I - "$@" <<'EOF'
import os, re, sys, collections

PKG = "com/pafoid/skate/"
TASK = re.compile(r"\b(REN|VK|AND|AST|ECS|PHY|ANI|AUD|INP|GPL|GUI|SCR|NET|EDT|TLG|QA|BUG)-\d+")
BANNER = re.compile(r"^//\s*([-=*#~]{3,}|region\b|endregion\b)")
CODE = re.compile(r"^//\s*(val |var |fun |if \(|for \(|while \(|return\b|import |[A-Za-z_][\w.]*\(.*\)\s*$|[A-Za-z_][\w.]*\s*=\s*\S|\}|\{$)")

KEYWORDS = [
    ("PHY", r"Physic|Rigid|Collider|Ragdoll|Buoyan|Joint|Vehicle|Destruct|Fractur"),
    ("ANI", r"Animat|Skelet|Bone|FootIk|Ik[A-Z]|Ik\.kt|Retarget|Mocap"),
    ("AUD", r"Audio|Sound|Music"),
    ("INP", r"Input|Rumble|Gamepad"),
    ("SCR", r"Script"),
    ("GUI", r"^UI|^Ui|Canvas|PauseMenu"),
    ("NET", r"^Net|Network|Replicat|Steam"),
    ("REN", r"Render|Light|Material|Particle|Fog|Sky|Shadow|PostFx|Water|Terrain|Ocean|Vegetation|Mesh"),
]

def owner(rel):
    p = rel
    name = os.path.basename(p)
    if p.startswith("tools/"):
        return "TLG"
    if p.startswith("android/"):
        return "AND"
    if PKG not in p:
        return "QA"
    p = p.split(PKG, 1)[1]
    def under(*dirs):
        return any(p == d or p.startswith(d + "/") for d in dirs)
    if under("engine/render/rhi/vulkan"): return "VK"
    if under("engine/render/rhi/gles", "engine/export/android"): return "AND"
    if under("engine/render", "engine/terrain", "engine/environment", "engine/procedural"): return "REN"
    if under("engine/assets", "engine/utils", "engine/project", "engine/settings", "engine/export"): return "AST"
    if under("engine/physics3d"): return "PHY"
    if under("engine/animation", "engine/gameplay/ik"): return "ANI"
    if under("engine/audio"): return "AUD"
    if under("engine/input"): return "INP"
    if under("engine/scripting"): return "SCR"
    if under("engine/net", "engine/platform"): return "NET"
    if under("engine/ui"): return "GUI"
    if under("game/samples", "templates"): return "TLG"
    if under("game", "engine/gameplay"): return "GPL"
    if under("editor", "app") or p == "Main.kt": return "EDT"
    if under("engine/ecs", "engine/editor"):
        for prefix, rx in KEYWORDS:
            if re.search(rx, name):
                return prefix
        return "ECS"
    if under("engine/core", "engine/events") or p.startswith("engine/") and "/" not in p[len("engine/"):]:
        return "ECS"
    return "QA"

def sources():
    for base in ("src/main/kotlin", "src/test/kotlin", "tools", "android"):
        for dp, dns, fs in os.walk(base):
            dns[:] = [d for d in dns if d not in ("build", ".gradle")]
            for f in fs:
                if f.endswith((".kt", ".kts")):
                    yield os.path.join(dp, f)

def scan(path):
    c = collections.Counter(); hits = []
    in_block = False
    for i, raw in enumerate(open(path, encoding="utf-8", errors="ignore"), 1):
        s = raw.strip()
        kind = None
        if in_block:
            kind = "kdoc"
            if "*/" in s: in_block = False
        elif s.startswith("/*"):
            kind = "kdoc"
            in_block = "*/" not in s
        elif s.startswith("//"):
            kind = "line"
        if not kind:
            continue
        if TASK.search(s): kind = "taskid"
        elif BANNER.match(s): kind = "banner"
        elif s.startswith("//") and CODE.match(s): kind = "code"
        c[kind] += 1
        if kind in ("taskid", "banner", "code"):
            hits.append((i, kind, s[:140]))
    return c, hits

KINDS = ("taskid", "banner", "code", "kdoc", "line")
args = sys.argv[1:]
want = args[0].upper() if args else None
verbose = "-v" in args
per_domain = collections.defaultdict(collections.Counter)
per_file = []
for path in sources():
    d = owner(path)
    c, hits = scan(path)
    per_domain[d].update(c)
    if want == d and sum(c.values()):
        per_file.append((path, c, hits))

if not want:
    print(f"{'domain':6} " + " ".join(f"{k:>7}" for k in KINDS) + "   total")
    tot = collections.Counter()
    for d in sorted(per_domain):
        c = per_domain[d]; tot.update(c)
        print(f"{d:6} " + " ".join(f"{c[k]:7}" for k in KINDS) + f" {sum(c.values()):7}")
    print(f"{'all':6} " + " ".join(f"{tot[k]:7}" for k in KINDS) + f" {sum(tot.values()):7}")
else:
    per_file.sort(key=lambda t: -sum(t[1].values()))
    c = per_domain[want]
    print(f"{want}: " + " ".join(f"{k}={c[k]}" for k in KINDS) + f" total={sum(c.values())} files={len(per_file)}")
    for path, fc, hits in per_file:
        print(f"{sum(fc.values()):5}  " + " ".join(f"{k}={fc[k]}" for k in KINDS if fc[k]) + f"  {path}")
        if verbose:
            for i, k, s in hits:
                print(f"         {i}: [{k}] {s}")
EOF
