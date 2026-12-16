#!/usr/bin/env python3
"""Merge the QA-50 detectors into one candidate list with owner, confidence and reason.
Dependencies: python3 standard library only.
Usage: python3 -I tools/scripts/cleanup_report_merge.py <repo> <dead.tsv> <pg.tsv> <detekt.txt> <detekt-src-prefix> <out.tsv>"""
import os, re, sys
from collections import defaultdict

ROOT, DEAD, PG, DETEKT, DPREFIX, OUT = sys.argv[1:7]

def rel(p):
    for r in ("src/main/kotlin/com/pafoid/skate/", "engine-runtime/src/main/kotlin/com/pafoid/skate/",
              "engine-desktop/src/main/kotlin/com/pafoid/skate/", "src/test/kotlin/com/pafoid/skate/"):
        if p.startswith(r):
            return p[len(r):]
    return p

def owner(p):
    if p.startswith(("src/test/", "tools/cli/src/test", "tools/mcp/src/test")):
        return "QA"
    if p.startswith(("tools/cli/", "tools/mcp/")):
        return "CLI"
    if p.startswith("android/"):
        return "AND"
    if "/engine/launcher/" in p or "/engine/utils/testing/" in p:
        return "TLG"
    r = rel(p)
    f = os.path.basename(r)
    if r.startswith("engine/render/rhi/vulkan/"): return "VK"
    if r.startswith(("engine/render/rhi/gles/", "engine/export/android/")): return "AND"
    if r.startswith("engine/render/"): return "REN"
    if f in ("AnimationLoader.kt", "BoneNameMapper.kt", "AnimationSystem.kt", "Animator.kt", "BoneOverride.kt") \
            or f.startswith("Skeleton") or r.startswith("engine/animation/"): return "ANI"
    if f in ("SoundLoader.kt", "AudioSystem.kt", "AudioComponent.kt") or r.startswith("engine/audio/"): return "AUD"
    if f in ("InputSystem.kt", "InputStateComponent.kt") or r.startswith("engine/input/"): return "INP"
    if f == "PrefabsGenerator.kt": return "GPL"
    if r.startswith(("engine/assets/", "engine/utils/Assets")) or f == "ProjectExporter.kt": return "AST"
    if r.startswith("engine/physics3d/") or f in ("PhysicsSystem.kt", "RagdollSystem.kt"): return "PHY"
    if r.startswith(("game/samples/", "templates/")): return "SMP"
    if r.startswith("game/") or f in ("PlayerController.kt", "SkateboardController.kt", "PlayerMotionSystem.kt"): return "GPL"
    if r.startswith("engine/ui/"): return "GUI"
    if r.startswith(("engine/scripting/", "engine/modules/")) or f in ("ScriptingSystem.kt", "NativeScriptComponent.kt"): return "SCR"
    if r.startswith(("engine/net/", "engine/platform/steam")): return "NET"
    if r.startswith("editor/operations/"): return "CLI"
    if r.startswith(("editor/", "app/")) or r == "Main.kt": return "EDT"
    if r.startswith("engine/ecs/"): return "ECS"
    return "LEAD?"  # path not in the ownership map

# Name occurrence index over main code (minus comments), android, scripts and resources.
MAIN = ["src/main/kotlin", "engine-runtime/src/main/kotlin", "engine-desktop/src/main/kotlin", "tools/cli/src/main/kotlin",
        "tools/mcp/src/main/kotlin"]
idx = defaultdict(set)  # name -> set of (bucket, file)
def index(base, bucket, exts):
    for d, dirs, fs in os.walk(os.path.join(ROOT, base)):
        dirs[:] = [x for x in dirs if x not in ("build", ".git", "graphify-out", ".gradle")]
        for f in fs:
            if f.endswith(exts):
                p = os.path.relpath(os.path.join(d, f), ROOT)
                t = open(os.path.join(ROOT, p), errors="replace").read()
                t = re.sub(r"/\*.*?\*/", "", t, flags=re.S)
                t = re.sub(r"(?m)//.*$", "", t)
                for n in set(re.findall(r"[A-Za-z_]\w*", t)):
                    idx[n].add((bucket, p))
for b in MAIN: index(b, "main", (".kt",))
index("android", "android", (".kt",))
for b in ("src/test", "tools/cli/src/test", "tools/mcp/src/test"): index(b, "test", (".kt",))
for b in ("assets", "src/main/resources", "engine-runtime/src/main/resources", "engine-desktop/src/main/resources"):
    index(b, "res", (".kts", ".json", ".ts", ".lua", ".scene", ".prefab"))

def refs(name, own):
    s = idx.get(name, set())
    return ({p for b, p in s if b == "main" and p != own}, {p for b, p in s if b == "android"},
            {p for b, p in s if b == "test"}, {p for b, p in s if b == "res"})

# Features whose wiring is a documented, planned step (task or design note): kept, the owner decides.
PLANNED = [
    ("/engine/scripting/modules/", "TLG-93 project Code/ modules: later slices wire it (docs/design/TLG-93.md)"),
    ("/engine/net/", "multiplayer feature awaiting game wiring (NET-01/02/05/15)"),
    ("/engine/platform/steampipe/", "SteamPipe publishing awaiting editor wiring (NET-07)"),
    ("/editor/vcs/auth/GitHubDeviceFlow.kt", "GitHub sign-in (docs/design/EDT-60.md)"),
    ("/engine/scripting/completion/", "signature help is documented in docs/scripting-completion.md; the editor does not call it"),
]
cands = {}
def add(key, **kw):
    c = cands.setdefault(key, dict(tools=set()))
    tools = kw.pop("tools")
    c["tools"] |= tools
    for k, v in kw.items():
        if v is not None and (k not in c or (k == "lines" and v > c[k])):
            c[k] = v

for line in open(DEAD):
    st, n, loc, kind, name, scope, tests = line.rstrip("\n").split("\t")
    p, ln = loc.rsplit(":", 1)
    add((p, int(ln)), file=p, line=int(ln), lines=int(n), name=name, kind=kind, tools={"name:" + st})
for line in open(PG):
    kind, n, loc, name, hit = (line.rstrip("\n").split("\t") + [""])[:5]
    p, ln = loc.rsplit(":", 1)
    short = name.split("$")[-1].split(".")[-1]
    add((p, int(ln)), file=p, line=int(ln), lines=int(n), name=short, kind="class" if kind == "class" else "fun",
        tools={"proguard"})
rx = re.compile(r"^(Unused\w+|UnreachableCode|UselessCallOnNotNull) - .*?\[([^\]]*)\] at (\S+):(\d+):\d+ - Signature=(.*)$")
for line in open(DETEKT):
    m = rx.match(line.rstrip("\n"))
    if not m:
        continue
    rule, name, path, ln, sig = m.groups()
    p = path.replace(DPREFIX, "")
    add((p, int(ln)), file=p, line=int(ln), lines=1, name=name, kind=rule, tools={"detekt:" + rule})

rows = []
for (p, ln), c in cands.items():
    if not os.path.exists(os.path.join(ROOT, p)):
        continue
    t = c["tools"]
    name = c["name"]
    main, andr, test, res = refs(name, p)
    det = any(x.startswith("detekt") for x in t)
    if det:
        conf, why = "high", c["kind"] + " (detekt, intra-file)"
    else:
        dead_name = "name:DEAD" in t or "name:CHAIN" in t
        test_only = "name:TEST-ONLY" in t or (not main and test)
        pg = "proguard" in t
        notes = []
        distinctive = len(main) <= 3
        cls = os.path.basename(p)[:-3]
        if (andr and distinctive) or (not distinctive and refs(cls, p)[1]):
            notes.append("used in android/" if distinctive else f"{cls} is used in android/ (not analysed)")
        if res and distinctive: notes.append("name appears in scripts/resources")
        if test_only and not dead_name:
            conf = "medium"
            why = f"used only by {len(test)} test file(s): delete with its tests, or wire it"
        elif dead_name and pg:
            conf, why = "high", "no reference anywhere; unreachable from every entry point (ProGuard)"
        elif dead_name:
            conf, why = "high" if not main else "medium", "name referenced nowhere else"
        elif pg and not main and not test:
            conf, why = "high", "unreachable (ProGuard) and its name is used nowhere else"
        elif pg and main:
            conf, why = "medium", f"unreachable from entry points (ProGuard) though named in {len(main)} other main file(s): referenced only from dead code or stored and never read"
        else:
            conf, why = "medium", "unreachable from entry points (ProGuard)"
        if notes:
            conf = "low"
            why += "; " + ", ".join(notes)
        for frag, note in PLANNED:
            if frag in p:
                conf, why = "low", why + "; " + note
                break
        if "FastNoiseLite" in p:
            conf, why = "low", "vendored FastNoiseLite port (MIT): unused noise type; trimming diverges from upstream"
        if "/rhi/glcommon/" in p:
            conf, why = "low", why + "; glcommon is shared with the GLES (Android) backend, not analysed by ProGuard"
    rows.append(dict(owner=owner(p), file=p, line=ln, lines=c["lines"], name=name, kind=c["kind"], conf=conf, why=why,
                     tools="+".join(sorted(t))))
# Drop rows nested in a larger candidate of the same file with the same or higher confidence.
order = {"high": 0, "medium": 1, "low": 2}
rows.sort(key=lambda r: (r["file"], r["line"], -r["lines"]))
kept = []
for r in rows:
    if any(k["file"] == r["file"] and k["line"] < r["line"] <= k["line"] + k["lines"] - 1 and
           order[k["conf"]] <= order[r["conf"]] and not k["kind"].startswith("Unused") for k in kept):
        continue
    kept.append(r)
kept.sort(key=lambda r: (r["owner"], order[r["conf"]], -r["lines"]))
with open(OUT, "w") as fh:
    fh.write("owner\tconfidence\tlines\tfile:line\tkind\tname\treason\ttools\n")
    for r in kept:
        fh.write(f"{r['owner']}\t{r['conf']}\t{r['lines']}\t{r['file']}:{r['line']}\t{r['kind']}\t{r['name']}\t{r['why']}\t{r['tools']}\n")
from collections import Counter
tot = Counter(); cnt = Counter()
for r in kept:
    tot[(r["owner"], r["conf"])] += r["lines"]; cnt[(r["owner"], r["conf"])] += 1
for k in sorted(tot): print(k, cnt[k], tot[k])
print("all", len(kept), sum(r["lines"] for r in kept))
