#!/usr/bin/env bash
# Comment census for GameEngine.md rule 13, per owning domain (comment-cleanup round).
#   comment-scan.sh                 per-domain totals
#   comment-scan.sh <PREFIX>        per-file counts for one domain (REN, EDT, ...), worst first
#   comment-scan.sh '??'            the files no rule of owner() maps: give them an owner there, they are nobody's
#   comment-scan.sh <PREFIX> -v     also print every task-id, banner and commented-out-code line
# Kinds: taskid (comment naming a task such as REN-12, or a design section such as §4.2), banner (// --- or // ===),
# code (commented-out code), kdoc (/** ... */ lines), line (other // or /* comments). "refused" counts the lines the
# guard's ratchet counts (config/comment-baseline.txt): all but KDoc in the engine modules.
# Files and rules: tools/herdr/comment_rules.py, shared with comment-guard.py and hooks/pre-commit.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
exec python3 -I -B - "$@" <<'EOF'
import os, re, sys, collections

sys.path.insert(0, "tools/herdr")
from comment_rules import FORBIDDEN, KINDS, classify, disallowed, sources, split_lines

PKG = "com/pafoid/skate/"
KEYWORDS = [
    ("GPL", r"^Skate"),
    ("PHY", r"Physic|Rigid|Collider|Ragdoll|Buoyan|Joint|Vehicle|Destruct|Fractur"),
    ("ANI", r"Animat|Skelet|Bone|FootIk|Ik[A-Z]|Ik\.kt|Retarget|Mocap"),
    ("AUD", r"Audio|Sound|Music"),
    ("INP", r"Input|Rumble|Gamepad"),
    ("SCR", r"Script"),
    ("GUI", r"^UI|^Ui|Canvas|PauseMenu"),
    ("NET", r"^Net|Network|Replicat|Steam"),
    ("REN", r"Render|Light|Material|Particle|Fog|Sky|Shadow|PostFx|Water|Terrain|Ocean|Vegetation|Mesh"),
]

# Files (and their tests) that an agent's "Owned paths" name inside another domain's package: engine/assets is otherwise
# AST; engine/utils, core and events are otherwise ECS.
NAMED = [
    ("GPL", r"^PrefabsGenerator"),
    ("ANI", r"^(AnimationLoader|BoneNameMapper|SkeletonMath)"),
    ("AUD", r"^(SoundLoader|AudioEvents)"),
    ("INP", r"^InputEvents"),
    ("GUI", r"^StringManager"),
    ("REN", r"^(ShaderConst|TextureSlots|RenderConsts2D)"),
]
ASSET_UTILS = r"^(AssetsPacker|AssetsResolver|ProjectExporter|NonAssetFiles|Export)|Pack(ed|ing)|CacheExportTest"

def owner(rel):
    p = rel
    name = os.path.basename(p)
    if p.startswith("tools/cli/") or p.startswith("tools/mcp/"):
        return "CLI"
    if p.startswith("tools/"):
        return "TLG"
    if p.startswith("android/"):
        return "AND"
    if p.startswith("guards/"):
        return "QA"
    if p in ("build.gradle.kts", "settings.gradle"):
        return "QA"
    if PKG not in p:
        return "??"
    p = p.split(PKG, 1)[1]
    def under(*dirs):
        return any(p == d or p.startswith(d + "/") for d in dirs)
    if under("engine/render/rhi/vulkan"): return "VK"
    if under("engine/render/rhi/gles", "engine/export/android"): return "AND"
    if under("engine/render", "engine/terrain", "engine/environment", "engine/procedural"): return "REN"
    if under("engine/assets", "engine/utils", "engine/core", "engine/events"):
        for prefix, rx in NAMED:
            if re.search(rx, name):
                return prefix
    if under("engine/assets") or under("engine/utils") and re.search(ASSET_UTILS, name): return "AST"
    if under("engine/physics3d"): return "PHY"
    if under("engine/animation", "engine/gameplay/ik"): return "ANI"
    if under("engine/audio"): return "AUD"
    if under("engine/input"): return "INP"
    if under("engine/launcher"): return "TLG"
    if under("engine/scripting", "engine/modules"): return "SCR"
    if under("engine/net", "engine/platform"): return "NET"
    if under("engine/ui"): return "GUI"
    if under("templates"): return "SMP"
    if under("engine/gameplay"): return "GPL"
    if under("editor", "app") or p == "Main.kt": return "EDT"
    if under("engine/ecs", "engine/editor"):
        for prefix, rx in KEYWORDS:
            if re.search(rx, name):
                return prefix
        return "ECS"
    if under("engine/core", "engine/events", "engine/utils", "engine/project", "engine/settings") or p.startswith("engine/") and "/" not in p[len("engine/"):]:
        return "ECS"
    if under("architecture", "testing"): return "QA"
    return "??"

def scan(path):
    c = collections.Counter(); hits = []
    with open(path, encoding="utf-8", errors="ignore", newline="") as f:
        lines = split_lines(f.read())
    for i, kind, s, _ in classify(lines):
        c[kind] += 1
        if kind in FORBIDDEN:
            hits.append((i, kind, s[:140]))
    c["refused"] = len(disallowed(path, lines))
    return c, hits

def total(c):
    return sum(c[k] for k in KINDS)

args = sys.argv[1:]
want = args[0].upper() if args else None
verbose = "-v" in args
per_domain = collections.defaultdict(collections.Counter)
per_file = []
for path in sources("."):
    d = owner(path)
    c, hits = scan(path)
    per_domain[d].update(c)
    if want == d and total(c):
        per_file.append((path, c, hits))

if not want:
    print(f"{'domain':6} " + " ".join(f"{k:>7}" for k in KINDS) + "   total refused")
    tot = collections.Counter()
    for d in sorted(per_domain):
        c = per_domain[d]; tot.update(c)
        print(f"{d:6} " + " ".join(f"{c[k]:7}" for k in KINDS) + f" {total(c):7} {c['refused']:7}")
    print(f"{'all':6} " + " ".join(f"{tot[k]:7}" for k in KINDS) + f" {total(tot):7} {tot['refused']:7}")
else:
    per_file.sort(key=lambda t: -total(t[1]))
    c = per_domain[want]
    print(f"{want}: " + " ".join(f"{k}={c[k]}" for k in KINDS) + f" total={total(c)} refused={c['refused']} files={len(per_file)}")
    for path, fc, hits in per_file:
        print(f"{total(fc):5}  " + " ".join(f"{k}={fc[k]}" for k in KINDS if fc[k]) + f"  {path}")
        if verbose:
            for i, k, s in hits:
                print(f"         {i}: [{k}] {s}")
EOF
