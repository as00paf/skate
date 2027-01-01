#!/usr/bin/env python3
"""Offline tests of skate-builder (TLG-33) against a fake Gradle. Run: tools/herdr/builder.test.sh"""
import contextlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import textwrap
import threading
import time
import unittest
import unittest.mock
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import builder  # noqa: E402
import lint_local  # noqa: E402


def png_bytes(rows: list[bytes], width: int, color: int = 6, filters: tuple = (0,)) -> bytes:
    """An 8-bit PNG of [rows] (raw RGB or RGBA scanlines), row y encoded with filters[y % len(filters)]."""
    import struct
    import zlib
    bpp = 4 if color == 6 else 3
    raw, prev = b"", bytes(width * bpp)
    for y, row in enumerate(rows):
        kind = filters[y % len(filters)]
        raw += bytes([kind]) + builder._png_filter(kind, row, prev, bpp)
        prev = row

    def chunk(kind: bytes, body: bytes) -> bytes:
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, len(rows), 8, color, 0, 0, 0)) +
            chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))

HERE = Path(__file__).resolve().parent

FAKE_GRADLE = textwrap.dedent(r'''
    #!/usr/bin/env python3
    import json, os, sys, time
    from pathlib import Path
    wt = Path.cwd()
    state = Path(os.environ["FAKE_DIR"]) / wt.name
    state.mkdir(parents=True, exist_ok=True)
    plan = state / "plan"
    lines = plan.read_text().splitlines() if plan.exists() else []
    action = lines[0] if lines else "pass"
    launched = time.time()
    if ":android:assembleDebugAndroidTest" in sys.argv:
        # TLG-165: a gated device job builds its APKs first. Only a "prepare-fail" line of the plan is for this call.
        time.sleep(float(os.environ.get("FAKE_COMPILE", "0")))
        failed = action == "prepare-fail"
        if failed:
            plan.write_text("\n".join(lines[1:]))
            print("e: file:///C:/x/Foo.kt:3:5 Unresolved reference: bar")
        with open(state / "prepare.jsonl", "a") as f:
            f.write(json.dumps({"args": sys.argv[1:], "start": launched, "end": time.time()}) + "\n")
        sys.exit(1 if failed else 0)
    plan.write_text("\n".join(lines[1:]))
    # TLG-165: like gate.init.gradle.kts, compile first, then wait for the turn on the GPU; a compile error never asks.
    gate = next((a.split("=", 1)[1] for a in sys.argv if a.startswith("-Pskate.gate=")), "")
    if gate:
        time.sleep(float(os.environ.get("FAKE_COMPILE", "0")))
        if action != "compile-error":
            Path(gate + ".ready").write_text("")
            while not Path(gate + ".go").exists():
                if Path(gate + ".cancelled").exists():
                    print("[gate] the job was stopped"); sys.exit(1)
                time.sleep(0.02)
    start = time.time()
    def results():
        # As Gradle does, a test task that ran leaves a result: here one passing test per --tests pattern
        args = [a for a in sys.argv[1:] if a.rsplit(":", 1)[-1] in ("test", "testGpu", "testGameJar", "testDebugUnitTest",
                                                                    "connectedDebugAndroidTest")]
        if not args:
            return
        d = wt / "build" / "test-results" / args[0].rsplit(":", 1)[-1]
        d.mkdir(parents=True, exist_ok=True)
        names = [sys.argv[i + 1].replace("*", "Any") for i, a in enumerate(sys.argv) if a == "--tests"] or ["a.AnyTest"]
        (d / "TEST-fake.xml").write_text(f'<testsuite name="fake" tests="{len(names)}" failures="0" errors="0" skipped="0">'
                                         + "".join(f'<testcase classname="{n}" name="works()"/>' for n in names)
                                         + "</testsuite>")
    def record():
        if action.partition(" ")[0] in ("pass", "hold", "sleep", "touch", "gpu-classes", "device") and \
                not os.environ.get("FAKE_MODEL"):
            results()
        with open(state / "calls.jsonl", "a") as f:
            env = {k: os.environ[k] for k in ("SKATE_RHI", "SKATE_VK_VALIDATION", "CI", "JAVA_TOOL_OPTIONS", "WSLENV", "ANDROID_HOME", "ANDROID_SERIAL",
                                              "SKATE_RUN_CAPTURE_DIR", "SKATE_RUN_CAPTURE_SHOTS", "SKATE_RUN_CAPTURE_FPS",
                                              "SKATE_EDITOR_PROJECT", "SKATE_EDITOR_SCENE", "SKATE_EDITOR_PLAY",
                                              "SKATE_EDITOR_SCRIPT", "SKATE_EDITOR_INPUT", "SKATE_PLAY_AUTOMATION") if k in os.environ}
            f.write(json.dumps({"args": sys.argv[1:], "launched": launched, "start": start, "end": time.time(), "action": action,
                                "env": env}) + "\n")
    def xml(fail):
        d = wt / "build" / "test-results" / "test"
        d.mkdir(parents=True, exist_ok=True)
        case = '<testcase classname="a.FooTest" name="works()"/>'
        bad = '<testcase classname="a.FooTest" name="breaks()"><failure message="expected: 1 but was: 2">trace</failure></testcase>'
        (d / "TEST-a.FooTest.xml").write_text(
            f'<testsuite name="a.FooTest" tests="{3 if fail else 2}" failures="{1 if fail else 0}" errors="0" skipped="1">'
            + case + (bad if fail else "") + "</testsuite>")
    signatures = {
        "stop": "Gradle build daemon has been stopped: stop command received",
        "oom": "java.lang.OutOfMemoryError: GC overhead limit exceeded",
        "broken": "java.lang.NoClassDefFoundError: Could not initialize class org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors",
        "stale": "java.lang.NoSuchMethodError: 'void a.Foo.bar()'",
        "locked": "Unable to delete directory 'C:\\x\\build\\test-results\\test'",
        "unreachable": "Could not connect to the Gradle daemon.",
        "sac": "java.lang.UnsatisfiedLinkError: C:\\x\\joltjni.dll: An Application Control policy has blocked this file\n"
               "java.lang.UnsatisfiedLinkError: C:\\x\\joltjni.dll: An Application Control policy has blocked this file\n"
               "java.lang.NoClassDefFoundError: Could not initialize class com.github.stephengold.joltjni.PhysicsSystem",
    }
    def android_xml(kind):
        d = wt / ("android/build/test-results/testDebugUnitTest" if kind == "unit" else
                  "android/build/outputs/androidTest-results/connected/debug")
        d.mkdir(parents=True, exist_ok=True)
        (d / "TEST-a.GlTest.xml").write_text('<testsuite name="a.GlTest" tests="1" failures="0" errors="0" skipped="0">'
                                             '<testcase classname="a.GlTest" name="reportsGles"/></testsuite>')
    kind, _, arg = action.partition(" ")
    if kind == "pass" and os.environ.get("FAKE_MODEL"):
        # TLG-164: reads the outcome from the tree instead of the plan, as Gradle would. In a module's sources a method
        # named breaks* fails, UNCOMPILABLE fails its compile, BAD_STYLE is a detekt finding, DIES kills the test fork.
        import re, shutil
        if os.environ.get("FAKE_MODEL_EDIT"):
            (wt / os.environ["FAKE_MODEL_EDIT"]).write_text("package late\n")
        todo = []
        for a in sys.argv[1:]:
            if re.fullmatch(r"(:[\w:-]+)?:?(test|detekt)", a):
                todo.append((a, []))
            elif todo and sys.argv[sys.argv.index(a) - 1] == "--tests" or (todo and not a.startswith("-")):
                todo[-1][1].append(a)
        failures = []
        for task, patterns in todo:
            if failures and "--continue" not in sys.argv:
                break
            project, name = task.rsplit(":", 1)
            root = wt / project.strip(":").replace(":", "/")
            files = sorted((root / "src").rglob("*.kt"))
            texts = {f: f.read_text() for f in files}
            if name == "detekt":
                bad = [f"{f}:1:1: planted [UnusedPrivateProperty]" for f in files if "BAD_STYLE" in texts[f]]
                print(f"> Task {task}" + (" FAILED" if bad else ""), *bad, sep="\n")
                if bad:
                    failures.append((task, f"Analysis failed with {len(bad)} weighted issues."))
                continue
            broken = [f for f in files if "UNCOMPILABLE" in texts[f]]
            if broken:
                print(f"> Task {project}:compileTestKotlin FAILED\ne: file:///{broken[0]}:1:1 Unresolved reference: x")
                failures.append((f"{project}:compileTestKotlin", "Compilation error. See log for more details"))
                continue
            if task in os.environ.get("FAKE_UP_TO_DATE", "").split():
                print(f"> Task {task} UP-TO-DATE")
                continue
            print(f"> Task {task}")
            out = root / "build/test-results/test"
            shutil.rmtree(out, ignore_errors=True)
            out.mkdir(parents=True)
            ran, bad, died = 0, 0, False
            for f in files:
                if "src/test/kotlin/" not in f.as_posix() or "@GpuTest" in texts[f]:
                    continue
                cls = ".".join(f.relative_to(root / "src/test/kotlin").with_suffix("").parts)
                cases = [m for m in re.findall(r"fun (\w+)", texts[f]) if not patterns or any(
                    re.fullmatch(p.replace(".", r"\.").replace("*", ".*"), t) for p in patterns for t in (cls, f"{cls}.{m}"))]
                if not cases:
                    continue
                ran += len(cases)
                if "DIES" in texts[f]:
                    died = True
                    continue
                bad += sum(m.startswith("breaks") for m in cases)
                (out / f"TEST-{cls}.xml").write_text(
                    f'<testsuite tests="{len(cases)}" failures="{sum(m.startswith("breaks") for m in cases)}">' + "".join(
                        f'<testcase classname="{cls}" name="{m}()">' +
                        ('<failure message="planted"/>' if m.startswith("breaks") else "") + "</testcase>"
                        for m in cases) + "</testsuite>")
            why = ("Process 'Gradle Test Executor 1' finished with non-zero exit value 1" if died else
                   "There were failing tests. See the report at: file:///C:/x/index.html" if bad else
                   "" if ran else f"No tests found for given includes: {patterns}(--tests filter)")
            if why:
                print(f"> Task {task} FAILED{ran} tests completed, {bad} failed")  # the console glues lines like this
                failures.append((task, why))
        if failures:
            print("\nFAILURE: Build " + ("failed with an exception." if len(failures) == 1 else
                                         f"completed with {len(failures)} failures."))
            for t, why in failures:
                print(f"* What went wrong:\nExecution failed for task '{t}'.\n> {why}\n")
        print("BUILD " + ("FAILED" if failures else "SUCCESSFUL") + " in 1s")
        record(); sys.exit(1 if failures else 0)
    if kind == "window":
        # TLG-89: the app opens a window, then runs until the run helper closes it (or FAKE_DIR/runhost/closed).
        host = Path(os.environ["FAKE_DIR"]) / "runhost"
        host.mkdir(parents=True, exist_ok=True)
        (host / "closed").unlink(missing_ok=True)
        job = next((a.split("=", 1)[1] for a in sys.argv if a.startswith("-Pskate.run.job=")), "")
        others = json.loads(os.environ.get("FAKE_OTHER_SESSIONS", '{"windows": [], "processes": []}'))
        app = {"windows": [{"hwnd": 1001, "pid": 4242, "title": arg or "Skate Editor"}],
               "processes": [{"pid": 4242, "parent": 300, "started": 50, "job": job}]}
        (host / "windows.new").write_text(json.dumps({k: others[k] + app[k] for k in app}))
        os.replace(host / "windows.new", host / "windows.json")
        # EDT-205: the editor plays SKATE_EDITOR_SCRIPT and logs [editor-script] lines; FAKE_SCRIPT "fail" fails step 2,
        # "hang" never ends.
        script = os.environ.get("SKATE_EDITOR_SCRIPT")
        if script:
            steps = [ln for ln in Path(script).read_text().splitlines() if ln.strip() and not ln.startswith("//")]
            mode, n = os.environ.get("FAKE_SCRIPT", ""), len(steps)
            print(f"12:00:00 INFO [editor] [editor-script] script {script}")
            print(f"12:00:00 INFO [editor] [editor-script] start: {n} steps")
            for i in range(n):
                if mode == "fail" and i == 1:
                    print(f"12:00:01 ERROR [editor] [editor-script] FAIL 2/{n} click x (line 3): not found")
                    print(f"12:00:01 ERROR [editor] [editor-script] failed at 2/{n}")
                    break
                if mode == "hang" and i == 1:
                    break
                print(f"12:00:01 INFO [editor] [editor-script] ok {i + 1}/{n} step ({i} frames)")
            else:
                print(f"12:00:02 INFO [editor] [editor-script] done {n}/{n}")
            sys.stdout.flush()
        # EDT-206: the editor reads SKATE_EDITOR_INPUT once the project opens and plays it when Play starts
        # (SKATE_EDITOR_PLAY); a file that is not there is logged as not played.
        timeline = os.environ.get("SKATE_EDITOR_INPUT")
        if timeline:
            if not Path(timeline).is_file():
                print(f"12:00:00 ERROR [editor] [editor-launch] input timeline not played: "
                      f"Input timeline not found: {timeline}")
            else:
                n = len([ln for ln in Path(timeline).read_text().splitlines() if ln.strip()])
                print(f"12:00:00 INFO [editor] [editor-launch] input timeline: {n} events from {timeline}, "
                      "played when Play starts")
                if os.environ.get("SKATE_EDITOR_PLAY") == "1":
                    print(f"12:00:01 INFO [editor] [editor-launch] input timeline playing ({n} events)")
            sys.stdout.flush()
        end = time.time() + 20
        while not (host / "closed").exists() and time.time() < end:
            time.sleep(0.02)
        # REN-103's RunCapture: the shots (written as the app closes) and the JPEG frames, from SKATE_RUN_CAPTURE_*.
        # FAKE_RUN_BLACK "all": every shot is an all-black PNG, "first": the first; FAKE_RUN_NO_SHOTS: none written.
        out = os.environ.get("SKATE_RUN_CAPTURE_DIR")
        if out and not os.environ.get("FAKE_RUN_NO_SHOTS"):
            out = Path(out)
            black = os.environ.get("FAKE_RUN_BLACK", "")
            for i, t in enumerate(x for x in os.environ.get("SKATE_RUN_CAPTURE_SHOTS", "").split(",") if x):
                png = os.environ["FAKE_BLACK_PNG" if black == "all" or (black == "first" and i == 0) else "FAKE_LIT_PNG"]
                (out / f"shot-{t}s.png").write_bytes(bytes.fromhex(png))
            for i, step in enumerate(json.loads(ln) for ln in steps) if script else ():
                if step["op"] == "shot":  # EDT-294: a script's named shot
                    f = out / f"shot-{step['name']}.png"
                    f.write_bytes(bytes.fromhex(os.environ["FAKE_LIT_PNG"]))
                    os.utime(f, (1000 + i, 1000 + i))
            if float(os.environ.get("SKATE_RUN_CAPTURE_FPS", "0")) > 0:
                (out / "frames").mkdir(exist_ok=True)
                for i in range(4):  # a baseline JPEG: SOI, an APP0 segment, SOF0 with height 200 and width 320
                    sof = bytes.fromhex("ffc0001108") + (200).to_bytes(2, "big") + (320).to_bytes(2, "big") + bytes(12)
                    jpeg = bytes.fromhex("ffd8ffe000041234") + sof + bytes([i]) + bytes.fromhex("ffd9")
                    (out / "frames" / f"frame-{i * 125:07d}.jpg").write_bytes(jpeg)
        (host / "windows.json").write_text(json.dumps(others)); record(); sys.exit(0)
    if kind == "android-xml":
        android_xml(arg); record(); sys.exit(0)
    if kind == "apk":
        d = wt / "android/build/outputs/apk/debug"
        d.mkdir(parents=True, exist_ok=True)
        (d / "android-debug.apk").write_bytes(b"PK"); record(); sys.exit(0)
    if kind == "template":
        d = wt / "android/build/outputs/apk/release"
        d.mkdir(parents=True, exist_ok=True)
        (d / "android-release-unsigned.apk").write_bytes(b"PK")
        (wt / "build/libs").mkdir(parents=True, exist_ok=True)
        (wt / "build/libs/skate-player.apk").write_bytes(b"PK"); record(); sys.exit(0)
    if kind == "install":
        # TLG-109: installDist's folder (launchers, the engine jar with the AI kit) and gameJar's jar. The fake skate
        # answers --version unless FAKE_SKATE is "no-version" (a CLI without it) or "broken" (does not start).
        import zipfile
        inst = wt / "build/install/skate"
        (inst / "bin").mkdir(parents=True, exist_ok=True)
        (inst / "lib").mkdir(parents=True, exist_ok=True)
        mode = os.environ.get("FAKE_SKATE", "")
        (inst / "bin/skate").write_text(
            "#!/usr/bin/env bash\n# " + ("com.pafoid.skate.MainKt" if mode == "editor" else "com.pafoid.skate.cli.SkateCliKt") +
            "\n" + ("exit 3\n" if mode == "broken" else "") + ("sleep 30\n" if mode == "hangs" else "") +
            ('[ "$1" = --version ] && { echo "Unknown command --version"; exit 2; }\n' if mode == "no-version" else
             '[ "$1" = --version ] && { echo "skate ' + (arg or "v0.46") + '"; exit 0; }\n') +
            '[ "$1" = create ] && { [ "$4" = nope ] && { printf "skate: Unknown template\\n\\nUsage:\\na\\nb\\nc\\n"; exit 1; }; '
            'mkdir -p "$6/$2" && echo "$0" > "$6/$2/$2.skateproject"; exit; }\n'
            'echo "usage: skate <command>"\n')
        (inst / "bin/skate.bat").write_text("@echo off\r\n")
        (inst / "bin/skate-mcp").write_text("#!/usr/bin/env bash\n")
        (inst / "bin/skate-mcp.bat").write_text("@echo off\r\n")
        with zipfile.ZipFile(inst / "lib/skate.jar", "w") as z:
            for n in ("templates/ai/", "templates/ai/AGENTS.md", "templates/ai/skills/scene/SKILL.md", "Main.class"):
                z.writestr(n, "x")
        with zipfile.ZipFile(inst / "lib/lwjgl.jar", "w") as z:
            z.writestr("templates/ai/NOT-OURS.md", "x")
        (wt / "build/libs").mkdir(parents=True, exist_ok=True)
        (wt / "build/libs/skate-game.jar").write_bytes(b"PK")
        record(); sys.exit(0)
    if kind == "sleep":
        time.sleep(float(arg)); record(); sys.exit(0)
    if kind == "hold":  # runs until the test calls release(), however slow the host is
        while not (state.parent / "release").exists() and state.parent.exists():
            time.sleep(0.02)
        record(); sys.exit(0)
    if kind == "touch":
        f = wt / (arg or "tracked.txt")
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text("changed\n"); record(); sys.exit(0)
    if kind == "reuse":  # Gradle finds these test tasks up to date
        print("\n".join(f"> Task {t} UP-TO-DATE" for t in arg.split()) + "\nBUILD SUCCESSFUL in 1s"); record(); sys.exit(0)
    if kind == "no-result":
        record(); sys.exit(0)
    if kind == "all-skipped":
        d = wt / "build" / "test-results" / "test"
        d.mkdir(parents=True, exist_ok=True)
        (d / "TEST-s.xml").write_text('<testsuite name="a.S" tests="1" failures="0" errors="0" skipped="1"/>')
        record(); sys.exit(0)
    if kind == "xml-pass":
        xml(False); record(); sys.exit(0)
    if kind == "fail-first-task":
        # TLG-137: like Gradle, the first test task fails and the later ones run only with --continue
        tasks = [a for a in sys.argv[1:] if a.split(":")[-1] in ("test", "testGpu")]
        for i, t in enumerate(tasks if "--continue" in sys.argv else tasks[:1]):
            print(f"> Task {t}" + (" FAILED" if i == 0 else ""))
        xml(True); record(); sys.exit(1)
    if kind == "fail":
        xml(True); print("FooTest > breaks() FAILED"); record(); sys.exit(1)
    if kind == "compile-error":
        print("e: file:///C:/x/Foo.kt:3:5 Unresolved reference: bar"); record(); sys.exit(1)
    if kind == "gpu-classes":
        # TLG-175: the lines gate.init.gradle.kts writes per class; "<class>!" fails, "<class>... <s>" takes that long
        words = arg.split()
        with open(gate + ".classes", "a", buffering=1) as f:
            for name in [w for w in words if not w.replace(".", "").isdigit()]:
                cls = name.rstrip("!.")
                f.write(f"start\t{cls}\n")
                if name.endswith("..."):
                    time.sleep(float(words[-1]))
                if name.endswith("!"):
                    f.write(f"failed\t{cls} > draws()\tblack\n")
                skipped = int("Vulkan" in cls and os.environ.get("SKATE_RHI") != "vulkan")
                f.write(f"class\t{cls}\t1\t{int(name.endswith('!'))}\t{skipped}\t12000\n")
        record(); sys.exit(0)
    if kind == "gpu-xml":
        # TLG-165: one testGpu result file per class; "<class>!" fails, and "crash" is a test JVM that died
        d = wt / "build" / "test-results" / "testGpu"
        d.mkdir(parents=True, exist_ok=True)
        names, bad = arg.split(), False
        for n in [n for n in names if n != "crash"]:
            name, fails = n.rstrip("!"), n.endswith("!")
            bad = bad or fails
            (d / f"TEST-{name}.xml").write_text(
                f'<testsuite name="{name}" tests="1" failures="{int(fails)}" errors="0" skipped="0">'
                f'<testcase classname="{name}" name="draws()">' + ('<failure message="black">t</failure>' if fails else "")
                + "</testcase></testsuite>")
        if bad or "crash" in names:
            print("* What went wrong:\nExecution failed for task ':testGpu'.\n> " + (
                "Process 'Gradle Test Executor 1' finished with non-zero exit value -1" if "crash" in names else
                "There were failing tests. See the report at: file:///x"))
        record(); sys.exit(1 if bad or "crash" in names else 0)
    if kind == "lint-fail":
        print("> Task :detekt\n"
              "w: file:///C:/x/Foo.kt:1:1 Deprecated: old\n"
              "C:\\x\\src\\Foo.kt:12:5: The function bar is too long (66). The maximum length is 60. [LongMethod]\n"
              "C:\\x\\src\\Foo.kt:3:1: Imports must be ordered in lexicographic order [ImportOrdering]\n"
              "\tMagicNumber - [bar] at C:\\x\\src\\Bar.kts:7:9 - Signature=Bar$bar\n"
              "> Task :detekt FAILED\n> Analysis failed with 3 weighted issues.")
        record(); sys.exit(1)
    if kind == "lint-file":
        for n in (2, 3):
            print(f"{wt}/src/main/kotlin/a/Old.kt:{n}:9: Function has 4 return statements. [ReturnCount]")
        print(f"{wt}/src/main/kotlin/a/Old.kt:3:9: Too long. [LongMethod]")
        record(); sys.exit(1)
    if kind == "recorded":  # a real job's log from testdata/, with the CRLF line ends cmd.exe gives
        log = (Path(os.environ["FAKE_TESTDATA"]) / arg).read_text()
        sys.stdout.write(log.replace("\n", "\r\n"))
        record(); sys.exit(0 if "BUILD SUCCESSFUL" in log else 1)
    if kind in signatures:
        print(signatures[kind]); record(); sys.exit(1)
    record(); sys.exit(0)
''').lstrip()


# adb and emulator stand-ins for the device lane: one emulator, "booted" once FAKE_DIR/adb/up exists.
FAKE_ADB = textwrap.dedent(r'''
    #!/usr/bin/env python3
    import os, sys
    from pathlib import Path
    state = Path(os.environ["FAKE_DIR"]) / "adb"
    state.mkdir(parents=True, exist_ok=True)
    with open(state / "calls.txt", "a") as f:
        f.write(" ".join(sys.argv[1:]) + "\n")
    args = sys.argv[1:]
    serial = ""
    if args[:1] == ["-s"]:
        serial, args = args[1], args[2:]
    up = (state / "up").exists()
    phones = [p for p in os.environ.get("FAKE_PHONES", "").split(",") if p]
    out = sys.stdout.buffer
    if args == ["devices"]:
        out.write(b"List of devices attached\r\n" + b"".join(p.encode() + b"\tdevice\r\n" for p in phones)
                  + b"UNAUTH1\tunauthorized\r\n" + (b"emulator-5554\tdevice\r\n" if up else b""))
    elif args == ["shell", "getprop", "ro.product.model"]:
        out.write(b"sdk_gphone64_x86_64\r\n" if serial.startswith("emulator-") else b"Pixel 8 Pro\r\n")
    elif args == ["shell", "getprop", "sys.boot_completed"]:
        out.write(b"1\r\n" if up else b"\r\n")
    elif args == ["shell", "service", "check", "package"]:
        out.write(b"Service package: not found\r\n" if (state / "no-packages").exists() else b"Service package: found\r\n")
    elif args == ["emu", "avd", "name"]:
        out.write(b"Medium_Phone_API_37.0\r\nOK\r\n")
    elif args == ["emu", "kill"]:
        if not os.environ.get("FAKE_NO_STOP"):
            for f in ("up", "no-packages"):
                (state / f).unlink(missing_ok=True)
    elif args == ["shell", "getprop", "ro.opengles.version"]:
        out.write(os.environ.get("FAKE_GLES_PROP", "196610").encode() + b"\r\n")
    elif args == ["shell", "getprop", "ro.build.version.sdk"]:
        out.write(b"37\r\n")
    elif args == ["shell", "getprop", "ro.product.cpu.abi"]:
        out.write(b"x86_64\r\n")
    elif args == ["shell", "dumpsys", "SurfaceFlinger"]:
        out.write(b"Display 0\r\nGLES: Google (Google Inc.), Android Emulator OpenGL ES Translator (ANGLE), "
                  + os.environ.get("FAKE_GLES_DRIVER", "OpenGL ES 3.2").encode() + b" (4.5.0 NVIDIA)\r\n")
    elif args == ["logcat", "-d"]:
        out.write(b"I SkateGles: GL_VERSION OpenGL ES 3.2\n" + os.environ.get("FAKE_LOGCAT", "").encode())
    elif args == ["logcat", "-d", "-s", "TestRunner:I"]:  # TLG-144: what the device runs when a job hits its limit
        out.write(os.environ.get("FAKE_TESTRUNNER", "").encode())
    elif args == ["exec-out", "screencap", "-p"]:
        out.write(b"\x89PNG fake")
''').lstrip()

FAKE_EMULATOR = textwrap.dedent(r'''
    #!/usr/bin/env python3
    import os, sys
    from pathlib import Path
    state = Path(os.environ["FAKE_DIR"]) / "adb"
    state.mkdir(parents=True, exist_ok=True)
    with open(state / "emulator.txt", "a") as f:
        f.write(" ".join(sys.argv[1:]) + "\n")
    if not os.environ.get("FAKE_NO_BOOT"):
        (state / "up").write_text("1")
''').lstrip()


# Prints the command line of the headless emulator while it is up; FAKE_WINDOWED: the one that is up has a window.
FAKE_EMULATOR_PS = textwrap.dedent(r'''
    #!/usr/bin/env python3
    import os
    from pathlib import Path
    if (Path(os.environ["FAKE_DIR"]) / "adb" / "up").exists() and not os.environ.get("FAKE_WINDOWED"):
        print("qemu-system-x86_64-headless.exe -avd Medium_Phone_API_37.0 -no-window -no-audio")
''').lstrip()


# Windows window helper stand-in for the run lane (TLG-89): `list`, `session`, `kill` as run-host.ps1 takes them.
FAKE_RUN_HOST = textwrap.dedent(r'''
    #!/usr/bin/env python3
    import json, os, sys, time
    from pathlib import Path
    state = Path(os.environ["FAKE_DIR"]) / "runhost"
    state.mkdir(parents=True, exist_ok=True)
    with open(state / "calls.txt", "a") as f:
        f.write(" ".join(sys.argv[1:]) + "\n")
    verb, args = sys.argv[1], sys.argv[2:]
    if os.environ.get("FAKE_RUN_HOST_BROKEN"):
        print("Add-Type failed", file=sys.stderr); sys.exit(1)
    if verb == "list":
        w = state / "windows.json"
        print(w.read_text() if w.exists() else os.environ.get("FAKE_OTHER_SESSIONS", '{"windows": [], "processes": []}'))
    elif verb == "session":
        hwnd, seconds, pid = args
        window = next(w for w in json.loads((state / "windows.json").read_text())["windows"] if w["hwnd"] == int(hwnd))
        gone = os.environ.get("FAKE_RUN_GONE")
        end = time.time() + (float(os.environ.get("FAKE_RUN_HOLD_S", "0")) if float(seconds) else 0)
        while time.time() < end and not (state / "closed").exists():
            time.sleep(0.02)
        gone = gone or (seconds if float(seconds) and (state / "closed").exists() else None)  # another helper closed it
        (state / "closed").write_text("1")
        print(json.dumps({"pid": int(pid), "title": window["title"], "seconds": float(seconds),
                          "gone_at": float(gone) if gone else None, "closed": "gone" if gone else "wm_close"}))
    elif verb == "kill":
        (state / "closed").write_text("1")
''').lstrip()


class JoltBlockedTest(unittest.TestCase):
    """TLG-205, on the real job 20261231-214936-landing-f29f (its log without the stack frames)."""
    FAILED = "\nJoltCharacterTest > JoltCharacter_OnFlatGround_StaysOnGround() FAILED\n"

    def setUp(self):
        self.res = json.loads((HERE / "testdata/jolt-blocked.json").read_text(encoding="utf-8"))
        self.log = (HERE / "testdata/jolt-blocked.txt").read_text(encoding="utf-8")

    def last(self, old, new):
        """The log with the last [old] replaced: the attempt that counts."""
        head, found, tail = self.log.rpartition(old)
        self.assertTrue(found, old)
        return head + new + tail

    def test_a_job_with_only_blocked_tests_names_their_classes(self):
        classes = ["com.pafoid.skate.engine.ecs.systems.TraversalGapTest", "com.pafoid.skate.engine.physics3d.CharacterSyncTest",
                   "com.pafoid.skate.engine.physics3d.jolt.JoltCharacterTest", "com.pafoid.skate.templates.SkateParkEdgeTest"]
        self.assertEqual(classes, builder.jolt_blocked(self.res, self.log))
        with tempfile.TemporaryDirectory() as tmp:
            job = Path(tmp) / "jobs/J1"
            job.mkdir(parents=True)
            (job / "log.txt").write_text(self.log, encoding="utf-8")
            (job / "result.json").write_text(json.dumps(self.res), encoding="utf-8")
            out = []
            self.assertEqual(71, builder.wait_for(Path(tmp), "J1", 0, out.append))
            self.assertIn(f"\nJolt untested: {', '.join(classes)}\nJOLT BLOCKED, not green", out[-1])
            self.assertNotIn("report BLOCKED", out[-1])
            (job / "log.txt").write_text(self.last(self.FAILED, "\nFooTest > works() FAILED\n    java.lang.AssertionError: 1\n" + self.FAILED),
                                         encoding="utf-8")
            self.assertEqual(70, builder.wait_for(Path(tmp), "J1", 0, out.append))

    def test_anything_else_that_went_wrong_is_no_block(self):
        real = {"test": "a.FooTest > works()", "message": "java.lang.AssertionError: 1"}
        last = self.res["failed"][-1]
        block = self.log[self.log.rindex(self.FAILED) + len(self.FAILED):].split("\n", 1)[0]
        logs = {
            "a real failure among the blocked ones": self.last(self.FAILED + block, self.FAILED + "    java.lang.AssertionError: 1"),
            "one in the first attempt only": self.log.replace(self.FAILED + block, self.FAILED + "    java.lang.AssertionError: 1", 1),
            "another blocked library": self.last(self.FAILED + block, self.FAILED + block.replace("joltjni.dll", "other.dll")),
            "a failure that the log does not show": self.last("175 tests completed, 2 failed", "175 tests completed, 3 failed"),
            "a crashed test process": self.last("> There were failing tests.", "> Process 'Gradle Test Executor 3' finished with non-zero exit value 1."),
            "a task that did not run": self.log.replace("> Task :guards:test\n", ""),
            "a compile error": self.last("* What went wrong:\n", "* What went wrong:\nExecution failed for task ':compileKotlin'.\n> Compilation error\n"),
            "a log that ends early": self.log[:self.log.rindex("BUILD FAILED")],
        }
        for why, log in logs.items():
            with self.subTest(why):
                self.assertNotEqual(self.log, log)
                self.assertEqual([], builder.jolt_blocked(self.res, log))
        for change in ({"failed": [*self.res["failed"], real]}, {"failed": []}, {"failed": [{**last, "message": "x"}]},
                       {"totals": {**self.res["totals"], "failures": 23}}, {"status": "failed"}, {"tree_changed": True},
                       {"infra": ["smart_app_control", "compile_oom"]}, {"compile_errors": ["e: x"]}, {"requester": "skate-audio"}):
            with self.subTest(change=list(change)):
                self.assertEqual([], builder.jolt_blocked({**self.res, **change}, self.log))


class BuilderTest(unittest.TestCase):
    def setUp(self):
        # Removed after a test's own cleanups, which stop the builder processes still writing to it
        self.tmp = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(self.tmp.cleanup)
        t = Path(self.tmp.name)
        self.spool = t / "spool"
        self.fake_dir = t / "fake"
        self.trees = t / "skate-worktrees"
        self.kills = t / "kills.log"
        fake = t / "gradle-fake.py"
        fake.write_text(FAKE_GRADLE)
        kill = t / "kill.sh"
        kill.write_text(f"#!/usr/bin/env bash\necho \"$1\" >> '{self.kills}'\n")
        kill.chmod(0o755)
        (t / "adb-fake.py").write_text(FAKE_ADB)
        (t / "emulator-fake.py").write_text(FAKE_EMULATOR)
        (t / "emulator-ps-fake.py").write_text(FAKE_EMULATOR_PS)
        (t / "runhost-fake.py").write_text(FAKE_RUN_HOST)
        self.env = {
            "SKATE_BUILDER_HOME": str(self.spool), "SKATE_BUILDER_GRADLE": f"{sys.executable} {fake}",
            "SKATE_BUILDER_KILL": str(kill), "FAKE_DIR": str(self.fake_dir), "FAKE_TESTDATA": str(HERE / "testdata"),
            "SKATE_BUILDER_POLL": "0.05",
            "SKATE_BUILDER_CLIENT_POLL": "0.05", "SKATE_BUILDER_RETRY_DELAY": "0.2", "SKATE_BUILDER_SLOTS": "3",
            # The host's Vulkan layers must not change the other tests: the TLG-49 tests set it themselves.
            "SKATE_BUILDER_VK_LAYER": "1",
            # AND-1: the Android lane's SDK, adb and emulator are fakes; the boot wait is short.
            "SKATE_BUILDER_ANDROID_SDK": "C:\\Sdk", "SKATE_BUILDER_ADB": f"{sys.executable} {t / 'adb-fake.py'}",
            "SKATE_BUILDER_EMULATOR": f"{sys.executable} {t / 'emulator-fake.py'}",
            "SKATE_BUILDER_EMULATOR_PS": f"{sys.executable} {t / 'emulator-ps-fake.py'}",
            "SKATE_BUILDER_GATE_POLL": "0.02", "SKATE_BUILDER_DEVICE_POLL": "0.05", "SKATE_BUILDER_EMULATOR_BOOT_S": "60",
            # TLG-89: the run lane's window helper is a fake; window checks are fast.
            "SKATE_BUILDER_RUN_HOST": f"{sys.executable} {t / 'runhost-fake.py'}", "SKATE_BUILDER_RUN_POLL": "0.05",
            # TLG-96: the fake app's screenshots show a rendered (one lit pixel) 320x200 frame unless a test says otherwise.
            "FAKE_LIT_PNG": png_bytes([bytes(320 * 4)] * 199 + [b"\x40\x80\xc0\xff" + bytes(319 * 4)], 320).hex(),
            # TLG-109: dist installs under the test's folder; the installed launchers are bash scripts.
            "SKATE_BUILDER_DIST": str(t / "dist"), "SKATE_BUILDER_DIST_SHELL": "bash",
        }
        self.saved = {k: os.environ.get(k) for k in self.env}
        os.environ.update(self.env)
        os.environ.pop("SKATE_BUILDER_REQUESTER", None)
        for k in ("SKATE_RHI", "SKATE_VK_VALIDATION", "CI", "JAVA_TOOL_OPTIONS", "WSLENV", "VK_ADD_LAYER_PATH", "VK_LAYER_PATH",
                  "ANDROID_HOME", "ANDROID_SERIAL", "FAKE_NO_BOOT", "FAKE_NO_STOP", "FAKE_WINDOWED", "FAKE_PHONES",
                  "SKATE_BUILDER_EMULATOR_IDLE_S", "SKATE_BUILDER_EMULATOR_CHECK_S", "FAKE_GLES_PROP", "FAKE_GLES_DRIVER",
                  "FAKE_LOGCAT", "FAKE_TESTRUNNER", "SKATE_BUILDER_TIMEOUT_DEVICE_FULL", "SKATE_BUILDER_TIMEOUT_DEVICE",
                  "FAKE_RUN_GONE", "FAKE_RUN_BLACK", "FAKE_BLACK_PNG", "FAKE_RUN_NO_SHOTS", "FAKE_OTHER_SESSIONS", "FAKE_RUN_HOLD_S", "FAKE_RUN_HOST_BROKEN", "SKATE_BUILDER_RUN_STARTUP_S",
                  "SKATE_BUILDER_EDITOR_USER_DATA", "FAKE_SKATE", "FAKE_SCRIPT", "FAKE_COMPILE", "SKATE_BUILDER_GATE",
                  "SKATE_BUILDER_GPU_AHEAD", "SKATE_BUILDER_TIMEOUT_GPU", "FAKE_MODEL", "FAKE_MODEL_EDIT"):
            if k in os.environ:
                self.saved.setdefault(k, os.environ.pop(k))
        self.server = builder.Server(self.spool, log=lambda m: None)

    def tearDown(self):
        for r in list(self.server.running.values()):
            if r.proc:
                r.proc.kill()
                r.proc.wait()
        self.server.workers.shutdown(wait=True)  # results still being written (TLG-105)
        for k, v in self.saved.items():
            if v is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = v

    # ---- helpers
    def worktree(self, name, plan=()):
        wt = self.trees / name
        if not wt.exists():
            wt.mkdir(parents=True)
            git = ["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t"]
            subprocess.run(["git", "init", "-q", str(wt)], check=True)
            (wt / "tracked.txt").write_text("v1\n")
            (wt / ".gitignore").write_text("build/\n")
            subprocess.run(git + ["add", "-A"], check=True)
            subprocess.run(git + ["commit", "-qm", "init"], check=True)
        if plan:
            (self.fake_dir / name).mkdir(parents=True, exist_ok=True)
            (self.fake_dir / name / "plan").write_text("\n".join(plan))
        return wt

    def submit(self, name, verb="test", plan=(), **kw):
        wt = self.worktree(name, plan)
        return builder.submit(self.spool, builder.build_request(verb, wt, **kw))

    def calls(self, name):
        p = self.fake_dir / name / "calls.jsonl"
        return [json.loads(x) for x in p.read_text().splitlines()] if p.exists() else []

    def result(self, job_id):
        return builder.read_json(self.spool / "jobs" / job_id / "result.json")

    def release(self):
        """Lets every fake Gradle with the plan "hold" end."""
        (self.fake_dir / "release").touch()

    def run_until(self, done, timeout=120.0):  # only a failing test waits this long
        end = time.time() + timeout
        while time.time() < end:
            self.server.tick()
            if done():
                return
            time.sleep(0.02)
        self.fail("timed out waiting for the builder")

    def wait_until(self, done, why, timeout=120.0):
        """Waits for a builder process of its own, without ticking this test's server."""
        end = time.time() + timeout
        while not done():
            self.assertLess(time.time(), end, why)
            time.sleep(0.05)

    def started(self, job_id):
        return job_id in self.server.running and self.server.running[job_id].proc is not None

    def run_all(self, *ids, timeout=120.0):
        def ended(job_id):  # the worker writes the history line after the result
            res = self.result(job_id)
            return res and not {job_id, res.get("joined_to")} & set(self.server.finishing)
        self.run_until(lambda: all(ended(i) for i in ids), timeout)
        return [self.result(i) for i in ids]

    @staticmethod
    def max_overlap(calls):
        events = sorted([(c["start"], 1) for c in calls] + [(c["end"], -1) for c in calls])
        cur = best = 0
        for _, d in events:
            cur += d
            best = max(best, cur)
        return best

    # ---- requests
    def test_verbs_map_to_allowlisted_tasks_and_refuse_everything_else(self):
        wt = self.worktree("tooling")
        self.assertEqual([":test"], builder.build_request("test", wt)["tasks"])
        self.assertEqual([":tools:cli:test"], builder.build_request("test", wt, module="tools:cli")["tasks"])
        self.assertEqual([":testGpu"], builder.build_request("gpu", wt)["tasks"])
        self.assertEqual(["test", "testGpu"], builder.build_request("full", wt)["tasks"])
        for verb in ("runGame", "--stop", "installDist"):
            with self.assertRaises(ValueError):
                builder.build_request(verb, wt)
        with self.assertRaises(ValueError):
            builder.build_request("run", wt)  # run needs a target (TLG-89)
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, module="app")
        with self.assertRaises(ValueError):
            builder.build_request("compile", wt, tests=["a.*"])
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, tests=["a.*; rm -rf /"])

    # ---- test routing per project (TLG-112, TLG-106 phase A)
    def write_test_sources(self, wt: Path, files: dict) -> None:
        for rel, text in files.items():
            f = wt / rel
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(text)

    def test_with_only_root_tests_a_job_is_the_request_it_was_before_routing(self):
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {"src/test/kotlin/a/FooTest.kt": "class FooTest"})
        req = builder.build_request("test", wt, tests=["a.*", "FooTest"], rerun=True)
        self.assertEqual(([":test"], ["a.*", "FooTest"]), (req["tasks"], req["tests"]))
        self.assertNotIn("task_tests", req)  # an older builder still takes it
        self.assertEqual([":testGpu"], builder.build_request("gpu", wt, tests=["a.*"])["tasks"])
        self.assertEqual([":compileKotlin", ":compileTestKotlin"], builder.build_request("compile", wt)["tasks"])

    def test_each_pattern_goes_to_the_projects_whose_test_sources_match_it(self):
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {
            "src/test/kotlin/com/x/editor/PanelTest.kt": "class PanelTest",
            "src/test/kotlin/com/x/engine/physics/EditorBodyTest.kt": "class EditorBodyTest",
            "engine-runtime/src/test/kotlin/com/x/engine/physics/BodyTest.kt": "class BodyTest",
            "engine-runtime/src/test/java/com/x/engine/net/WireTest.java": "class WireTest {}",
            "engine-desktop/src/test/kotlin/com/x/engine/launcher/GameMainTest.kt": "class GameMainTest",
        })
        req = builder.build_request("test", wt, tests=["com.x.engine.physics.*", "com.x.editor.*", "BodyTest.works",
                                                       "com.x.engine.net.WireTest", "*Main*"])
        self.assertEqual([":test", ":engine-runtime:test", ":engine-desktop:test"], req["tasks"])
        self.assertEqual({":test": ["com.x.engine.physics.*", "com.x.editor.*"],
                          ":engine-runtime:test": ["com.x.engine.physics.*", "BodyTest.works", "com.x.engine.net.WireTest"],
                          ":engine-desktop:test": ["*Main*"]}, req["task_tests"])
        # Gradle applies --tests and --rerun to the task right before them
        rerun = builder.build_request("test", wt, tests=["com.x.engine.physics.*", "*Main*"], rerun=True)
        self.assertEqual(["--continue", ":test", "--tests", "com.x.engine.physics.*", "--rerun",
                          ":engine-runtime:test", "--tests", "com.x.engine.physics.*", "--rerun",
                          ":engine-desktop:test", "--tests", "*Main*", "--rerun"],
                         builder.gradle_args(rerun, {})[2:])
        self.assertEqual([":clean", ":engine-desktop:clean", ":engine-runtime:clean"],
                         [a for a in builder.gradle_args(rerun, {"clean_first": True}) if a.endswith("clean")])
        # Unfiltered: every project with tests; compile builds their test sources too
        self.assertEqual([":test", ":engine-runtime:test", ":engine-desktop:test"],
                         builder.build_request("test", wt)["tasks"])
        self.assertEqual([":compileKotlin", ":compileTestKotlin", ":engine-runtime:compileTestKotlin",
                          ":engine-desktop:compileTestKotlin"], builder.build_request("compile", wt)["tasks"])
        # --module picks one project and routes nothing
        one = builder.build_request("test", wt, module="engine-runtime", tests=["com.x.engine.net.*"])
        self.assertEqual(([":engine-runtime:test"], None), (one["tasks"], one.get("task_tests")))
        self.assertEqual([":test"], builder.build_request("test", wt, module="root", tests=["*Body*"])["tasks"])
        self.assertEqual([":engine-desktop:testGpu"], builder.build_request("gpu", wt, module="engine-desktop")["tasks"])
        with self.assertRaises(ValueError):
            builder.build_request("gpu", wt, module="tools:cli")

    def tools_worktree(self):
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {
            "src/test/kotlin/com/x/editor/PanelTest.kt": "class PanelTest",
            "engine-runtime/src/test/kotlin/com/x/engine/CoreTest.kt":
                "class CoreTest\n\ninternal class StateMachineTest {\n    class Nested\n}",
            "tools/cli/src/test/kotlin/com/x/cli/CliDocsTest.kt": "class CliDocsTest",
            "tools/mcp/src/test/kotlin/com/x/mcp/McpDocsTest.kt": "class McpDocsTest",
        })
        return wt

    def test_a_pattern_only_the_cli_or_mcp_matches_runs_there(self):
        wt = self.tools_worktree()
        cli = builder.build_request("test", wt, tests=["*CliDocsTest"])
        self.assertEqual(([":tools:cli:test"], {":tools:cli:test": ["*CliDocsTest"]}), (cli["tasks"], cli["task_tests"]))
        both = builder.build_request("test", wt, tests=["*DocsTest", "PanelTest"])
        self.assertEqual({":test": ["PanelTest"], ":tools:cli:test": ["*DocsTest"], ":tools:mcp:test": ["*DocsTest"]},
                         both["task_tests"])
        self.assertEqual([":test", ":engine-runtime:test"], builder.build_request("test", wt)["tasks"])

    def test_a_pattern_no_module_matches_is_refused_even_beside_one_that_does(self):
        wt = self.tools_worktree()
        for kw, message in (
                ({"verb": "test", "tests": ["PanelTest", "*NopeTest"]}, "'*NopeTest' matches no test class in root, "
                 "engine-runtime, tools:cli, tools:mcp: nothing was queued"),
                ({"verb": "test", "tests": ["*CliDocsTest"], "module": "root"}, "in root; it matches classes in tools:cli"),
                ({"verb": "test", "tests": ["PanelTest"], "module": "tools:mcp"}, "in tools:mcp; it matches classes in root"),
                ({"verb": "gpu", "tests": ["McpDocsTest"]}, "it matches classes in tools:mcp")):
            with self.subTest(kw), self.assertRaises(ValueError) as refused:
                builder.build_request(worktree=wt, **kw)
            self.assertIn(message, str(refused.exception))
        r = self.cli("test", "--tests", "*NopeTest")
        self.assertEqual(2, r.returncode)
        self.assertIn("matches no test class", r.stdout)

    def test_a_class_not_named_after_its_file_is_routed_to_its_module(self):
        wt = self.tools_worktree()
        for pattern in ("StateMachineTest", "com.x.engine.StateMachineTest.works"):
            self.assertEqual([":engine-runtime:test"], builder.build_request("test", wt, tests=[pattern])["tasks"])
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, tests=["Nested"])

    def test_a_pattern_matching_root_and_engine_runtime_runs_both_even_when_root_fails(self):
        # TLG-137: com.x.engine.physics3d.* matched classes in both; root :test failed and Gradle stopped before
        # :engine-runtime:test, so the job counted only root's tests
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {
            "src/test/kotlin/com/x/engine/physics3d/NativeLoadTest.kt": "class NativeLoadTest",
            "engine-runtime/src/test/kotlin/com/x/engine/physics3d/PitchRollTest.kt": "class PitchRollTest",
        })
        res, = self.run_all(self.submit("tooling", plan=["fail-first-task"], tests=["com.x.engine.physics3d.*"]))
        self.assertEqual([":test", ":engine-runtime:test"], res["tasks"])
        args = self.calls("tooling")[0]["args"]
        self.assertIn("--continue", args)
        log = Path(res["log"]).read_text()
        self.assertIn("> Task :test FAILED", log)
        self.assertIn("> Task :engine-runtime:test", log)
        # One project only: no --continue, Gradle stops at the failure as before
        self.write_test_sources(wt, {"engine-runtime/src/test/kotlin/com/x/engine/net/WireTest.kt": "class WireTest"})
        one = builder.build_request("test", wt, tests=["com.x.engine.net.*"])
        self.assertEqual([":engine-runtime:test"], one["tasks"])
        self.assertNotIn("--continue", builder.gradle_args(one, {}))
        self.assertIn("--continue", builder.gradle_args(builder.build_request("gpu", wt), {}))  # root and engine-runtime

    def test_guards_module_tests_compile_and_lint_alone_and_a_guard_only_pattern_routes_only_there(self):
        # TLG-114: the source-only guards live in :guards; the class-loading ones stay in root
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {
            "src/test/kotlin/com/x/architecture/LoadsClassesGuardTest.kt": "class LoadsClassesGuardTest",
            "guards/src/test/kotlin/com/x/architecture/LayerGuardTest.kt": "class LayerGuardTest",
            "guards/src/testFixtures/kotlin/com/x/architecture/Sources.kt": "object Sources",
        })
        self.assertEqual([":guards:test"], builder.build_request("test", wt, tests=["com.x.architecture.LayerGuardTest"])["tasks"])
        both = builder.build_request("test", wt, tests=["com.x.architecture.*"])
        self.assertEqual([":test", ":guards:test"], both["tasks"])
        self.assertEqual([":guards:test"], builder.build_request("test", wt, module="guards")["tasks"])
        self.assertEqual([":guards:compileKotlin", ":guards:compileTestKotlin"],
                         builder.build_request("compile", wt, module="guards")["tasks"])
        self.assertEqual([":guards:detekt"], builder.build_request("lint", wt, module="guards")["tasks"])
        with self.assertRaises(ValueError):
            builder.build_request("gpu", wt, module="guards")

    def test_a_plain_compile_covers_the_tools_tests(self):
        # TLG-179: it passed while a tools:cli test did not compile
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {
            "src/test/kotlin/a/FooTest.kt": "class FooTest",
            "tools/cli/src/test/kotlin/a/CliTest.kt": "class CliTest",
            "tools/mcp/src/test/kotlin/a/McpTest.kt": "class McpTest",
            "services/online/src/test/kotlin/a/OnlineTest.kt": "class OnlineTest",
        })
        self.assertEqual([":compileKotlin", ":compileTestKotlin", ":tools:cli:compileTestKotlin",
                          ":tools:mcp:compileTestKotlin"], builder.build_request("compile", wt)["tasks"])
        self.assertEqual([":test"], builder.build_request("test", wt)["tasks"])

    def test_services_online_runs_in_its_included_build_and_an_unqualified_lint_adds_it(self):
        # TLG-140: the online service is an included build (settings.gradle includeBuild): its tasks are :online:<task>
        wt = self.worktree("tooling")
        test = builder.build_request("test", wt, module="services:online", tests=["com.pafoid.skate.online.*"])
        self.assertEqual(([":online:test"], ["com.pafoid.skate.online.*"]), (test["tasks"], test["tests"]))
        self.assertEqual([":online:compileKotlin", ":online:compileTestKotlin"],
                         builder.build_request("compile", wt, module="services:online")["tasks"])
        self.assertEqual([":online:clean"], builder.build_request("clean", wt, module="services:online")["tasks"])
        self.assertEqual([":online:detekt"], builder.build_request("lint", wt, module="services:online")["tasks"])
        with self.assertRaises(ValueError):
            builder.build_request("gpu", wt, module="services:online", tests=["a.B"])
        # A plain test never reaches it (routed only to the engine's projects); a plain lint does once the build exists
        self.assertNotIn(":online:test", builder.build_request("test", wt)["tasks"])
        self.assertEqual(["detekt"], builder.build_request("lint", wt)["tasks"])
        (wt / "services/online").mkdir(parents=True)
        (wt / "services/online/build.gradle.kts").write_text("")
        self.assertEqual(["detekt", ":online:detekt"], builder.build_request("lint", wt)["tasks"])
        self.assertEqual([":detekt"], builder.build_request("lint", wt, module="root")["tasks"])

    def test_a_plain_clean_covers_every_jvm_module_and_module_cleans_one(self):
        # TLG-174: it cleaned only root, so a stale Kotlin cache of engine-runtime survived it. An unqualified Gradle
        # task runs in every project of the build; only the included online build has to be named.
        wt = self.worktree("tooling")
        self.assertEqual(["clean"], builder.build_request("clean", wt)["tasks"])
        self.write_test_sources(wt, {builder.ONLINE_BUILD: ""})
        self.run_all(self.submit("tooling", "clean"))
        self.assertEqual(["clean", ":online:clean"], [a for a in self.calls("tooling")[0]["args"] if a.endswith("clean")])
        for module, task in {"root": ":clean", **{m: f"{p}:clean" for m, p in builder.MODULES.items() if m}}.items():
            with self.subTest(module):
                self.assertEqual([task], builder.build_request("clean", wt, module=module)["tasks"])

    def test_a_pattern_matching_in_several_projects_skips_those_holding_only_the_other_lane(self):
        wt = self.worktree("tooling")
        self.write_test_sources(wt, {
            "src/test/kotlin/r/ShadowGpuTest.kt": "import x.GpuTest\n\n@GpuTest\nclass ShadowGpuTest",
            "src/test/kotlin/r/MixedTest.kt": "class MixedTest {\n    @GpuTest\n    @Test\n    fun draws() {}\n}",
            "engine-runtime/src/test/kotlin/r/ShadowMathTest.kt": "class ShadowMathTest",
        })
        unit = builder.build_request("test", wt, tests=["r.Shadow*", "r.*"])
        self.assertEqual({":engine-runtime:test": ["r.Shadow*", "r.*"], ":test": ["r.*"]},
                         {k: v for k, v in unit["task_tests"].items()})
        self.assertEqual([":test", ":engine-runtime:test"], unit["tasks"])
        gpu = builder.build_request("gpu", wt, tests=["r.Shadow*", "r.*"])
        self.assertEqual(([":testGpu"], None), (gpu["tasks"], gpu.get("task_tests")))
        # Only one project matches: it gets the pattern whatever the lane, and Gradle reports it as before
        self.assertEqual([":test"], builder.build_request("test", wt, tests=["r.ShadowGpuTest"])["tasks"])

    def test_patterns_match_like_gradles_test_filter(self):
        m = builder.pattern_matches
        self.assertTrue(m("com.x.FooTest", "com.x.FooTest"))
        self.assertTrue(m("com.x.*", "com.x.y.FooTest"))
        self.assertTrue(m("*FooTest", "com.x.FooTest"))
        self.assertTrue(m("FooTest", "com.x.FooTest"))  # upper case: the simple name
        self.assertTrue(m("Foo*", "com.x.FooTest"))
        self.assertTrue(m("com.x.FooTest.works", "com.x.FooTest"))  # a method
        self.assertTrue(m("FooTest.Inner.does a thing", "com.x.FooTest"))  # a nested class and a method
        self.assertTrue(m("com.x.FooTest$Inner", "com.x.FooTest"))  # a nested class by its binary name
        self.assertTrue(m("FooTest$Inner.works", "com.x.FooTest"))
        self.assertFalse(m("com.x.BarTest", "com.x.FooTest"))
        self.assertFalse(m("FooTest", "com.x.MyFooTest"))
        self.assertFalse(m("com.y.*", "com.x.FooTest"))
        self.assertFalse(m("*.Missing", "com.x.FooTest"))  # never stripped down to a bare wildcard
        self.assertFalse(m("com.x", "com.x.FooTest"))

    def test_results_count_every_projects_junit_xml(self):
        wt = self.worktree("tooling")
        case = '<testsuite tests="{n}" failures="0" errors="0" skipped="0"><testcase classname="a.T" name="t"/></testsuite>'
        for i, rel in enumerate(("build/test-results/test", "engine-runtime/build/test-results/test",
                                 "engine-desktop/build/test-results/testGpu", "guards/build/test-results/test",
                                 "tools/cli/build/test-results/test", "android/build/test-results/testDebugUnitTest",
                                 "services/online/build/test-results/test")):
            d = wt / rel
            d.mkdir(parents=True, exist_ok=True)
            (d / "TEST-a.T.xml").write_text(case.format(n=i + 1))
        totals, failed = builder.junit_results(str(wt), 0)
        self.assertEqual((28, []), (totals["tests"], failed))

    def test_lint_runs_detekt_or_detekt_baseline_in_every_project_or_one_module_on_the_unit_lane(self):
        wt = self.worktree("tooling")
        lint = builder.build_request("lint", wt)
        self.assertEqual(("unit", ["detekt"]), (lint["lane"], lint["tasks"]))
        self.assertEqual(["detektBaseline"], builder.build_request("lint", wt, baseline=True)["tasks"])
        self.assertEqual([":tools:cli:detekt"], builder.build_request("lint", wt, module="tools:cli")["tasks"])
        # TLG-104: --module root lints the root project alone; for the other verbs root is the same as no module.
        self.assertEqual([":detekt"], builder.build_request("lint", wt, module="root")["tasks"])
        self.assertEqual([":detektBaseline"], builder.build_request("lint", wt, module="root", baseline=True)["tasks"])
        self.assertEqual(builder.build_request("test", wt), builder.build_request("test", wt, module="root"))
        self.assertEqual([":testGpu"], builder.build_request("gpu", wt, module="root")["tasks"])
        self.assertEqual([":engine-runtime:detektBaseline"],
                         builder.build_request("lint", wt, module="engine-runtime", baseline=True)["tasks"])
        for kw in ({"tests": ["a.*"]}, {"rerun": True}, {"rhi": "gl"}):
            with self.assertRaises(ValueError):
                builder.build_request("lint", wt, **kw)
        for verb in ("test", "compile", "full"):
            with self.assertRaises(ValueError):
                builder.build_request(verb, wt, baseline=True)

    def test_lint_continues_past_a_failing_project_and_tests_do_not(self):
        wt = self.worktree("tooling")
        self.assertIn("--continue", builder.gradle_args(builder.build_request("lint", wt), {}))
        self.assertIn("--continue", builder.gradle_args(builder.build_request("lint", wt, baseline=True), {}))
        self.assertNotIn("--continue", builder.gradle_args(builder.build_request("test", wt), {}))

    def test_lint_failure_is_the_agents_failure_with_the_findings_listed(self):
        res, = self.run_all(self.submit("tooling", "lint", plan=["lint-fail"]))
        self.assertEqual(("failed", 1, 1, []), (res["status"], res["exit"], res["attempts"], res["infra"]))
        self.assertEqual([
            "C:\\x\\src\\Foo.kt:12:5: The function bar is too long (66). The maximum length is 60. [LongMethod]",
            "C:\\x\\src\\Foo.kt:3:1: Imports must be ordered in lexicographic order [ImportOrdering]",
            "MagicNumber - [bar] at C:\\x\\src\\Bar.kts:7:9 - Signature=Bar$bar",
        ], res["lint_findings"])
        self.assertEqual(3, res["lint_count"])
        text = builder.format_result(res)
        self.assertIn("lint findings (3; full reports in each module's build/reports/detekt):", text)
        self.assertIn("  C:\\x\\src\\Foo.kt:3:1: Imports must be ordered in lexicographic order [ImportOrdering]", text)

    def test_lint_result_marks_the_findings_the_branch_revived(self):
        # TLG-159: the baseline holds ReturnCount for Old.kt under a signature the branch changed
        wt = self.worktree("tooling")
        git = ["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t"]
        old = wt / "src/main/kotlin/a/Old.kt"
        old.parent.mkdir(parents=True)
        old.write_text("package a\nfun run(): Int = 1\n")
        (wt / "detekt-baseline.xml").write_text("<ID>ReturnCount:Old.kt$fun run(): Int</ID>\n")
        for args in (["checkout", "-q", "-B", "master"], ["add", "-A"], ["commit", "-qm", "base"],
                     ["checkout", "-q", "-b", "agents/tooling"]):
            subprocess.run(git + args, check=True)
        old.write_text("package a\nfun run(x: Int): Int = x\nfun two() = 2\n")
        res, = self.run_all(self.submit("tooling", "lint", plan=["lint-file"]))
        self.assertEqual(("failed", 1, 3), (res["status"], res["exit"], res["lint_count"]))
        self.assertEqual([True, True, False], [f.endswith("] (revived)") for f in res["lint_findings"]])
        self.assertIn("It still fails: fix it", builder.format_result(res))

    def test_mark_revived_reads_windows_paths_and_never_fails_the_result(self):
        finding = "C:\\w\\src\\main\\kotlin\\a\\Old.kt:2:1: x [ReturnCount]"
        import lint_local
        with unittest.mock.patch.object(builder, "windows_path", return_value="C:\\w"), \
                unittest.mock.patch.object(lint_local, "merge_base", return_value="abc"), \
                unittest.mock.patch.object(lint_local, "revived", return_value=[True]) as revived:
            self.assertEqual([finding + " (revived)"], builder.mark_revived("/mnt/c/w", [finding]))
            self.assertEqual([("src/main/kotlin/a/Old.kt", 2, "ReturnCount")], revived.call_args.args[2])
        self.assertEqual([finding], builder.mark_revived("/no/such/worktree", [finding]))

    def test_result_names_the_total_when_it_lists_only_the_first_findings(self):
        res = {"id": "j", "status": "failed", "run_s": 1, "queued_s": 0, "attempts": 1, "infra": [],
               "lint_findings": ["A.kt:1:1: x [R]"] * builder.LINT_FINDINGS_MAX, "lint_count": 195, "log": "log.txt"}
        self.assertIn(f"lint findings (195, the first {builder.LINT_FINDINGS_MAX} listed;", builder.format_result(res))

    def test_only_lint_jobs_list_lint_findings(self):
        res, = self.run_all(self.submit("tooling", "compile", plan=["lint-fail"]))
        self.assertEqual([], res["lint_findings"])
        self.assertNotIn("lint findings", builder.format_result(res))

    def test_requester_and_priority_come_from_the_worktree(self):
        self.assertEqual("skate-tooling", builder.build_request("test", self.worktree("tooling"))["requester"])
        integ = builder.build_request("full", self.worktree("integration"))
        self.assertEqual(("skate-integrator", "high"), (integ["requester"], integ["priority"]))
        main = self.trees.parent / "skate"
        main.mkdir()
        self.assertEqual(("skate-lead", "high"), (builder.build_request("test", main)["requester"],
                                                  builder.build_request("test", main)["priority"]))

    def test_gradle_args_set_heap_and_two_forks_except_for_the_full_suite(self):
        wt = self.worktree("tooling")
        args = builder.gradle_args(builder.build_request("test", wt, tests=["a.B"], rerun=True), {})
        # Kotlin compiles in the shared, incremental Kotlin daemon (TLG-105): no in-process strategy by default
        self.assertEqual(["-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8", "-Pskate.testForks=2",
                          ":test", "--tests", "a.B", "--rerun"], args)
        full = builder.gradle_args(builder.build_request("full", wt), {})
        self.assertNotIn("-Pskate.testForks=2", full)
        self.assertIn("--continue", full)  # testGpu still runs when :test fails (TLG-76)
        self.assertNotIn("--continue", args)
        self.assertNotIn("--stop", full)

    # ---- test environment (--rhi, --ci, --profile)
    def test_rhi_and_ci_reach_the_gradle_process_and_windows_through_wslenv(self):
        res, = self.run_all(self.submit("tooling", "gpu", plan=["pass"], rhi="vulkan", ci=True))
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(("vulkan", "true"), (env["SKATE_RHI"], env["CI"]))
        self.assertEqual({"CI", "SKATE_RHI"}, set(env["WSLENV"].split(":")))
        self.assertEqual({"CI": "true", "SKATE_RHI": "vulkan"}, res["env"])
        self.assertIn("test environment: CI=true SKATE_RHI=vulkan", builder.format_result(res))

    def test_rhi_gl_selects_opengl_and_a_plain_run_sets_nothing(self):
        wt = self.worktree("tooling")
        self.assertEqual({"SKATE_RHI": "opengl"}, builder.build_request("test", wt, rhi="gl")["env"])
        self.run_all(self.submit("tooling", plan=["pass"]))
        self.assertEqual({}, self.calls("tooling")[0]["env"])
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, rhi="metal")
        with self.assertRaises(ValueError):
            builder.build_request("compile", wt, ci=True)

    # ---- Vulkan validation layer (TLG-49)
    def test_vulkan_job_without_the_validation_layer_runs_with_validation_off(self):
        os.environ["SKATE_BUILDER_VK_LAYER"] = "0"
        res, = self.run_all(self.submit("tooling", "gpu", plan=["pass"], rhi="vulkan", tests=["a.VulkanPresentGpuTest"]))
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(("vulkan", "0"), (env["SKATE_RHI"], env["SKATE_VK_VALIDATION"]))
        self.assertEqual({"SKATE_RHI", "SKATE_VK_VALIDATION"}, set(env["WSLENV"].split(":")), "it reaches Windows Gradle")
        self.assertEqual({"SKATE_RHI": "vulkan", "SKATE_VK_VALIDATION": "0"}, res["env"])
        self.assertIn("test environment: SKATE_RHI=vulkan SKATE_VK_VALIDATION=0", builder.format_result(res))

    def test_vulkan_job_with_the_validation_layer_keeps_validation_on(self):
        res, = self.run_all(self.submit("tooling", "gpu", plan=["pass"], rhi="vulkan"))
        self.assertNotIn("SKATE_VK_VALIDATION", self.calls("tooling")[0]["env"])
        self.assertEqual({"SKATE_RHI": "vulkan"}, res["env"])

    def test_only_vulkan_jobs_get_the_validation_switch(self):
        os.environ["SKATE_BUILDER_VK_LAYER"] = "0"
        self.run_all(self.submit("tooling", "gpu", plan=["pass"], rhi="gl"), self.submit("ecs", "gpu", plan=["pass"]))
        self.assertNotIn("SKATE_VK_VALIDATION", self.calls("tooling")[0]["env"])
        self.assertEqual({}, self.calls("ecs")[0]["env"])

    def test_vk_validation_env_keeps_an_explicit_value_and_asks_only_for_vulkan(self):
        asked = []
        def missing():
            asked.append(1)
            return False
        self.assertEqual({}, builder.vk_validation_env({"env": {"SKATE_RHI": "vulkan", "SKATE_VK_VALIDATION": "1"}}, missing))
        self.assertEqual({}, builder.vk_validation_env({"env": {"SKATE_RHI": "opengl"}}, missing))
        self.assertEqual({}, builder.vk_validation_env({}, missing))
        self.assertEqual([], asked)
        self.assertEqual({"SKATE_VK_VALIDATION": "0"}, builder.vk_validation_env({"env": {"SKATE_RHI": "vulkan"}}, missing))
        self.assertEqual({}, builder.vk_validation_env({"env": {"SKATE_RHI": "vulkan"}}, lambda: True))

    def test_validation_layer_detection_reads_the_registry_layer_paths_and_the_override(self):
        registered = "\r\nHKEY_LOCAL_MACHINE\\SOFTWARE\\Khronos\\Vulkan\\ExplicitLayers\r\n" \
                     "    C:\\VulkanSDK\\1.4.304.0\\Bin\\VkLayer_khronos_validation.json    REG_DWORD    0x0\r\n"
        other = "    C:\\Steam\\SteamOverlayVulkanLayer64.json    REG_DWORD    0x0\r\n"
        keys = []
        def query(key):
            keys.append(key)
            return registered if key.startswith("HKCU") else ""
        self.assertTrue(builder.vk_validation_layer_installed({}, query))
        self.assertEqual(list(builder.VK_LAYER_KEYS), keys, "HKLM, then HKCU")
        self.assertFalse(builder.vk_validation_layer_installed({}, lambda k: other))
        self.assertFalse(builder.vk_validation_layer_installed({}, lambda k: ""), "no key, or no reg.exe")
        self.assertTrue(builder.vk_validation_layer_installed({"VK_ADD_LAYER_PATH": "C:\\layers"}, lambda k: ""))
        self.assertFalse(builder.vk_validation_layer_installed({"SKATE_BUILDER_VK_LAYER": "0"}, lambda k: registered))
        self.assertTrue(builder.vk_validation_layer_installed({"SKATE_BUILDER_VK_LAYER": "1"}, lambda k: ""))

    def test_existing_wslenv_entries_are_kept(self):
        env = builder.job_env({"env": {"SKATE_RHI": "vulkan"}}, base={"WSLENV": "USERPROFILE/p:SKATE_RHI/l"})
        self.assertEqual("USERPROFILE/p:SKATE_RHI", env["WSLENV"])

    def test_test_environment_is_part_of_the_request_key(self):
        self.worktree("tooling")
        plain = self.submit("tooling", "gpu")
        self.assertNotEqual(plain, self.submit("tooling", "gpu", rhi="vulkan"))
        self.assertNotEqual(plain, self.submit("tooling", "gpu", ci=True))
        self.assertEqual(self.submit("tooling", "gpu", rhi="vulkan"), self.submit("tooling", "gpu", rhi="vulkan"))

    def test_profile_records_jfr_into_the_job_dir_without_a_daemon_and_reruns(self):
        job = self.submit("tooling", plan=["pass"], tests=["a.SlowTest"], profile=True)
        res, = self.run_all(job)
        call = self.calls("tooling")[0]
        out = self.trees / "tooling" / "build" / "jfr" / job
        self.assertTrue(out.is_dir())
        self.assertEqual(str(out), res["profile"])
        self.assertIn("-XX:StartFlightRecording=filename=", call["env"]["JAVA_TOOL_OPTIONS"])
        self.assertIn("dumponexit=true,settings=profile", call["env"]["JAVA_TOOL_OPTIONS"])
        self.assertIn("JAVA_TOOL_OPTIONS", call["env"]["WSLENV"].split(":"))
        self.assertIn("--no-daemon", call["args"])
        self.assertIn("--rerun", call["args"])
        self.assertIn("JFR recordings (0):", builder.format_result(res))
        with self.assertRaises(ValueError):
            builder.build_request("full", self.worktree("tooling"), profile=True)

    def test_client_parses_lint_and_its_baseline_option(self):
        self.start_server()
        self.worktree("tooling", ["pass", "pass"])
        self.assertEqual(0, self.cli("lint").returncode)
        r = self.cli("lint", "--baseline")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual([["detekt"], ["detektBaseline"]],
                         [[a for a in c["args"] if a.startswith("detekt")] for c in self.calls("tooling")])
        r = self.cli("test", "--baseline")
        self.assertEqual(2, r.returncode)
        self.assertIn("--baseline applies to lint only", r.stdout)

    def test_client_parses_the_test_environment_options(self):
        self.start_server()
        self.worktree("tooling", ["pass"])
        r = self.cli("gpu", "--rhi", "vulkan", "--ci", "--tests", "a.B")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual({"SKATE_RHI": "vulkan", "CI": "true"},
                         {k: v for k, v in self.calls("tooling")[0]["env"].items() if k != "WSLENV"})
        self.assertEqual(2, self.cli("test", "--rhi", "metal").returncode)

    # ---- TLG-127: the test policy
    def test_a_gpu_run_that_names_no_class_is_refused_for_a_domain_agent(self):
        self.start_server()
        for args in (("gpu",), ("gpu", "--module", "engine-runtime"), ("gpu", "--tests", "com.pafoid.skate.*"),
                     ("gpu", "--tests", "com.pafoid.skate.engine.render.*"), ("gpu", "--tests", "*GpuTest"),
                     ("gpu", "--tests", "a.OneGpuTest", "--tests", "a.*")):
            r = self.cli(*args)
            self.assertEqual(2, r.returncode, (args, r.stdout))
            self.assertIn("docs/audit/2026-12-16-testing-load.md §2", r.stdout, args)
            self.assertIn("names each test class", r.stdout, args)
        self.assertEqual([], self.calls("tooling"))
        self.assertEqual([], list((self.spool / "queue").glob("*.json")))

    def test_unfiltered_gpu_refusal_needs_no_running_builder(self):
        r = self.cli("gpu")
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("Test policy", r.stdout)

    def test_a_filtered_gpu_run_from_a_domain_agent_still_runs(self):
        self.start_server()
        self.worktree("tooling", ["pass"])
        r = self.cli("gpu", "--tests", "com.pafoid.skate.engine.render.RuntimeMeshGpuTest")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual(1, len(self.calls("tooling")))

    def test_the_integrator_runs_the_whole_gpu_suite(self):
        self.start_server()
        wt = self.worktree("integration", ["pass"])
        r = self.cli("gpu", cwd=wt)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual(1, len(self.calls("integration")))

    # ---- per-round GPU selection (TLG-128, TLG-175)
    GLES, VULKAN = builder.GPU_COMPARISONS
    ENGINE = "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/"
    SKINNED = "com.pafoid.skate.engine.render.renderer.SkinnedClothesGpuTest"

    def round_repo(self, *changed, text="val changed = 1\n", name="integration"):
        """A checkout holding the GPU classes the selection names and one more, in which [changed] get [text]."""
        wt = self.worktree(name)
        classes = (*builder.GPU_QUICK, *builder.GPU_COMPARISONS, self.SKINNED, "com.x.OtherGpuTest")
        self.write_test_sources(wt, {
            **{f"src/test/kotlin/{c.replace('.', '/')}.kt": f"@GpuTest\nclass {c.split('.')[-1]}\n"
               + ("val before = assumeVulkan()\n" if "Vulkan" in c else "") for c in classes},
            **{f: "val before = 1\n" for f in changed if "Test.kt" not in f}})
        git = ["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t"]
        subprocess.run(git + ["add", "-A"], check=True)
        subprocess.run(git + ["commit", "-qm", "base"], check=True)
        for f in changed:
            with open(wt / f, "a") as out:
                out.write(text)
        return wt

    def test_affected_picks_the_quick_set_and_the_changed_gpu_classes_whatever_else_changed(self):
        wt = self.round_repo("assets/Shaders/water.glsl", self.ENGINE + "render/renderer/passes/WaterPass.kt",
                             self.ENGINE + "render/rhi/gles/GlesDevice.kt", "src/test/kotlin/com/x/OtherGpuTest.kt")
        sel = builder.affected_gpu(wt, "HEAD")
        self.assertEqual({**{c: ["quick set"] for c in builder.GPU_QUICK}, "com.x.OtherGpuTest": ["changed"]}, sel["classes"])
        r = self.cli("gpu", "--affected", "HEAD", "--list", cwd=wt)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertNotIn("omparison", r.stdout)

    def test_the_full_comparison_starts_once_a_day_on_landing_behind_everything_and_nobody_waits(self):
        queued = lambda: [builder.read_json(f) for f in (self.spool / "queue").glob("*.json")]
        wt = self.round_repo(name="integrator")
        git = ["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t"]
        out: list[str] = []
        self.assertEqual(2, builder.run_comparison(self.spool, wt, out.append))
        self.assertIn("runs on landing", out[-1])
        subprocess.run(git + ["branch", "landing"], check=True)
        self.assertEqual(2, builder.run_comparison(self.spool, self.round_repo(name="render"), out.append))
        self.assertIn("skate-integrator's", out[-1])
        with unittest.mock.patch.object(builder, "server_alive", return_value=True):
            self.assertEqual(0, builder.run_comparison(self.spool, wt, out.append))
            jobs = sorted(queued(), key=lambda j: j["tests"])
            self.assertEqual([([self.GLES], {}, True), ([self.VULKAN], {"SKATE_RHI": "vulkan"}, True)],
                             [(j["tests"], j["env"], j["rerun"]) for j in jobs])
            later = {"id": "z", "priority": "normal", "submitted": time.time() + 60}
            self.assertEqual("z", min([*jobs, later], key=builder.queue_order)["id"])
            # The same day again: a failed comparison is a result, not a reason for another run
            for j, status in zip(jobs, ("passed", "failed")):
                (self.spool / "queue" / f"{j['id']}.json").unlink()
                (self.spool / "jobs" / j["id"]).mkdir(parents=True)
                builder.write_json(self.spool / "jobs" / j["id"] / "result.json", {"status": status})
            self.assertEqual(0, builder.run_comparison(self.spool, wt, out.append))
            self.assertEqual(([], f"  {jobs[1]['id']}: failed"), (queued(), out[-1]))
            # A build host failure compared nothing
            builder.write_json(self.spool / "jobs" / jobs[1]["id"] / "result.json", {"status": "infra_failed"})
            self.assertEqual(0, builder.run_comparison(self.spool, wt, out.append))
            self.assertEqual(2, len(queued()))

    def test_the_gpu_selection_names_classes_and_paths_of_this_checkout(self):
        repo = HERE.parent.parent
        files = subprocess.run(["git", "-C", str(repo), "ls-files"], capture_output=True, text=True,
                               check=True).stdout.splitlines()
        self.assertEqual(set(), {*builder.GPU_QUICK, *builder.GPU_COMPARISONS, *builder.GPU_PICTURES}
                         - set(builder.gpu_classes(repo)))
        for p in (p for patterns in builder.GPU_PICTURES.values() for p in patterns):
            self.assertTrue(builder.fnmatch.filter(files, p), f"nothing matches {p}")

    def test_affected_runs_the_vulkan_classes_in_a_job_of_their_own_on_vulkan(self):
        self.start_server()
        wt = self.round_repo(*(f"src/test/kotlin/{c.replace('.', '/')}.kt" for c in (self.GLES, self.VULKAN)))
        self.worktree("integration", ["gpu-classes a.OneGpuTest", f"gpu-classes {self.VULKAN}"])
        r = self.cli("gpu", "--affected", "HEAD", "--tests", "com.x.OtherGpuTest", cwd=wt)
        self.assertEqual(0, r.returncode, r.stdout)

        def tests(call):
            return {call["args"][i + 1] for i, a in enumerate(call["args"]) if a == "--tests"}
        main, vulkan = self.calls("integration")
        self.assertEqual({"com.x.OtherGpuTest", *builder.GPU_QUICK, self.GLES}, tests(main))
        self.assertEqual(({self.VULKAN}, "vulkan"), (tests(vulkan), vulkan["env"]["SKATE_RHI"]))
        self.assertNotIn("SKATE_RHI", main["env"])

    def test_a_named_class_that_skips_every_test_fails_the_run(self):
        one, two = [self.submit("integration", "gpu", plan=[f"gpu-classes a.OneGpuTest {self.VULKAN}"][:n], tests=[t])
                    for n, t in ((1, self.VULKAN), (0, "a.OneGpuTest"))]
        r1, r2 = self.run_all(one, two)
        self.assertEqual((("failed", 1), "passed"), ((r1["status"], r1["exit"]), r2["status"]))
        self.assertIn(f"nothing ran in {self.VULKAN}", r1["note"])

    def test_affected_is_refused_outside_gpu_and_for_an_unknown_base(self):
        wt = self.worktree("integration")
        for args in (("test", "--affected", "master"), ("gpu", "--list")):
            r = self.cli(*args, cwd=wt)
            self.assertEqual(2, r.returncode, (args, r.stdout))
        r = self.cli("gpu", "--affected", "no-such-branch", "--list", cwd=wt)
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("no merge base", r.stdout)

    def test_guards_riding_along_with_a_package_run_get_a_note_and_still_run(self):
        self.start_server()
        self.worktree("tooling", ["pass", "pass", "pass"])
        r = self.cli("test", "--tests", "com.pafoid.skate.engine.ecs.*", "--tests", "com.pafoid.skate.architecture.*")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("note: the architecture guards ride along", r.stdout)
        self.assertIn("docs/audit/2026-12-16-testing-load.md §2", r.stdout)
        for alone in (("--tests", "com.pafoid.skate.architecture.*"), ("--tests", "com.pafoid.skate.engine.ecs.*")):
            r = self.cli("test", *alone)
            self.assertEqual(0, r.returncode, r.stdout)
            self.assertNotIn("note:", r.stdout)
        self.assertEqual(3, len(self.calls("tooling")))

    # ---- guards (TLG-133)
    def guards_repo(self, name="tooling"):
        """A worktree whose branch forked from master at its first commit."""
        wt = self.worktree(name)
        for cmd in (["checkout", "-q", "-B", "work"], ["branch", "-f", "master", "HEAD"]):
            subprocess.run(["git", "-C", str(wt), *cmd], check=True, capture_output=True)
        return wt

    def commit_all(self, wt):
        subprocess.run(["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t", "add", "-A"], check=True)
        subprocess.run(["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "c"],
                       check=True)

    def test_guards_is_every_architecture_guard_rerun_on_the_unit_lane_and_takes_no_options(self):
        wt = self.worktree("tooling")
        req = builder.build_request("guards", wt)
        self.assertEqual(("unit", [":test"], ["com.pafoid.skate.architecture.*"], True),
                         (req["lane"], req["tasks"], req["tests"], req["rerun"]))
        self.assertEqual(req, builder.build_request("test", wt, tests=[builder.GUARDS_PATTERN], rerun=True))
        self.assertTrue(builder.is_guards(req))
        self.assertFalse(builder.is_guards(builder.build_request("test", wt, tests=[builder.GUARDS_PATTERN])))
        self.assertFalse(builder.is_guards(builder.build_request("test", wt, tests=["a.*"], rerun=True)))
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))  # an older builder runs it
        for kw in ({"module": "tools:cli"}, {"module": "root"}, {"tests": ["a.*"]}, {"rerun": True}, {"rhi": "gl"},
                   {"ci": True}, {"profile": True}):
            with self.assertRaises(ValueError, msg=kw):
                builder.build_request("guards", wt, **kw)

    def test_gamejar_packs_and_tests_the_game_jars_on_the_unit_lane(self):
        wt = self.worktree("tooling")
        req = builder.build_request("gamejar", wt, rerun=True)
        self.assertEqual(("unit", [":testGameJar"], [], True), (req["lane"], req["tasks"], req["tests"], req["rerun"]))
        self.assertEqual([":testGameJar", "--rerun"], builder.gradle_args(req, {})[-2:])
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))  # an older builder runs it
        for kw in ({"module": "tools:cli"}, {"module": "root"}, {"tests": ["a.*"]}, {"rhi": "gl"}, {"ci": True}):
            with self.assertRaises(ValueError, msg=kw):
                builder.build_request("gamejar", wt, **kw)

    def test_guards_skippable_paths_are_markdown_under_docs_and_tracker_files(self):
        for p in ("docs/testing/TLG-133.md", "docs/design/QA-67.MD", ".issues/TLG.md", ".issues/x/state.json"):
            self.assertTrue(builder.guards_skippable(p), p)
        for p in ("README.md", "tools/herdr/README.md", "docs/samples.json", "docs/x.kt", "src/main/kotlin/A.kt",
                  "docsx/a.md", "GameEngine.md"):
            self.assertFalse(builder.guards_skippable(p), p)

    def test_guards_selection_skips_only_when_every_change_is_skippable(self):
        wt = self.guards_repo()
        run, why = builder.guards_selection(wt)
        self.assertEqual((False, True), (run, "nothing changed since master" in why), why)
        self.write_test_sources(wt, {"docs/testing/TLG-133.md": "steps\n", ".issues/TLG.md": "x\n"})
        self.commit_all(wt)
        self.write_test_sources(wt, {"docs/design/QA-67.md": "note\n"})  # untracked
        run, why = builder.guards_selection(wt)
        self.assertFalse(run, why)
        self.assertIn("the 3 path(s) changed since master", why)
        (wt / "tracked.txt").write_text("v2\n")  # working tree, not committed
        run, why = builder.guards_selection(wt)
        self.assertTrue(run, why)
        self.assertIn("1 of 4 path(s)", why)
        self.assertIn("tracked.txt", why)

    def test_guards_selection_counts_a_rename_out_of_docs_as_a_change(self):
        wt = self.guards_repo()
        self.write_test_sources(wt, {"docs/a.md": "a\n"})
        self.commit_all(wt)
        subprocess.run(["git", "-C", str(wt), "branch", "-f", "master", "HEAD"], check=True)
        (wt / "src").mkdir()
        subprocess.run(["git", "-C", str(wt), "mv", "docs/a.md", "src/a.md"], check=True)
        run, why = builder.guards_selection(wt)
        self.assertTrue(run, why)
        self.assertIn("src/a.md", why)

    # ---- one check before the commit (TLG-164)
    CHECK_TREE = {
        "src/main/kotlin/a/Main.kt": "package a\n",
        "src/test/kotlin/a/FooTest.kt": "class FooTest { fun works() }\n",
        "src/test/kotlin/com/pafoid/skate/architecture/RootGuardTest.kt": "class RootGuardTest { fun holds() }\n",
        "guards/src/test/kotlin/com/pafoid/skate/architecture/LayerGuardTest.kt": "class LayerGuardTest { fun holds() }\n",
        "engine-runtime/src/main/kotlin/a/Body.kt": "package a\n",
        "engine-runtime/src/test/kotlin/a/BodyTest.kt": "class BodyTest { fun works() }\n",
        "tools/cli/src/test/kotlin/a/cli/CliTest.kt": "class CliTest { fun works() }\n",
        "docs/testing/A-1.md": "steps\n",
    }

    def check_repo(self, name="tooling", changes=None):
        """A branch from master with FAKE_MODEL on; [changes] are its uncommitted edits."""
        os.environ["FAKE_MODEL"] = "1"
        self.saved.setdefault("FAKE_MODEL", None)
        wt = self.worktree(name)
        self.write_test_sources(wt, self.CHECK_TREE)
        self.commit_all(wt)
        subprocess.run(["git", "-C", str(wt), "checkout", "-q", "-B", "work"], check=True)
        subprocess.run(["git", "-C", str(wt), "branch", "-f", "master", "HEAD"], check=True)
        self.write_test_sources(wt, changes or {})
        return wt

    def check(self, wt, *tests, rerun=False):
        job = builder.submit(self.spool, builder.build_request("check", wt, tests=list(tests), rerun=rerun))
        return self.run_all(job)[0]

    @staticmethod
    def statuses(res):
        return {p["name"]: p["status"] for p in res["check"]["parts"]}

    def ran(self, name="tooling"):
        """The Gradle tasks of the last call."""
        return [a for a in self.calls(name)[-1]["args"] if a.startswith(":")]

    def test_check_is_one_job_with_the_tests_the_changed_modules_lint_and_the_guards(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a // v2\n"})
        res = self.check(wt, "a.FooTest", "a.BodyTest", "a.cli.*")
        self.assertEqual("passed", res["status"], res)
        self.assertEqual({"tests": "passed", "guards": "passed", "lint root": "passed"}, self.statuses(res))
        calls = self.calls("tooling")
        self.assertEqual(1, len(calls))
        # Each task has its own filters; only the test tasks holding guards are rerun; the untouched modules are not linted
        guards = ["--tests", "com.pafoid.skate.architecture.*", "--rerun"]
        self.assertEqual(["--continue", ":test", "--tests", "a.FooTest", *guards,
                          ":engine-runtime:test", "--tests", "a.BodyTest", ":tools:cli:test", "--tests", "a.cli.*",
                          ":guards:test", *guards, ":detekt"], calls[0]["args"][2:])
        text = builder.format_result(res)
        self.assertIn(f"DONE line: (tests: a.FooTest a.BodyTest a.cli.*; lint: root; guards: green; check: {res['id']})", text)

    def test_check_says_when_gradle_reused_its_tests(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a // v2\n"})
        self.saved.setdefault("FAKE_UP_TO_DATE", None)
        os.environ["FAKE_UP_TO_DATE"] = ":engine-runtime:test"
        text = builder.format_result(self.check(wt, "a.BodyTest"))
        self.assertIn("  tests: result reused, no test ran", text)
        self.assertNotIn("tests: passed", text)
        text = builder.format_result(self.check(wt, "a.BodyTest", "a.FooTest"))
        self.assertIn("  tests: passed (Gradle reused the result of :engine-runtime:test)", text)

    def test_check_fails_and_lists_all_the_three_jobs_would(self):
        ok = "class T { fun works() }\n"
        faults = {
            "test": {"src/test/kotlin/a/FooTest.kt": "class FooTest { fun works() fun breaksFoo() }\n"},
            "test elsewhere": {"engine-runtime/src/test/kotlin/a/BodyTest.kt": "class BodyTest { fun breaksBody() }\n"},
            "guard": {"guards/src/test/kotlin/com/pafoid/skate/architecture/LayerGuardTest.kt": "fun breaksLayer()\n"},
            "guard in the tests' task": {"src/test/kotlin/com/pafoid/skate/architecture/RootGuardTest.kt": "fun breaksRoot()\n"},
            "lint": {"src/main/kotlin/a/Main.kt": "val x = BAD_STYLE\n"},
            "lint elsewhere": {"engine-runtime/src/main/kotlin/a/Body.kt": "val x = BAD_STYLE\n"},
            "compile": {"src/main/kotlin/a/New.kt": "UNCOMPILABLE\n"},
            "dead fork": {"src/test/kotlin/a/FooTest.kt": "class FooTest { fun works() } // DIES\n"},
            "nothing": {"src/test/kotlin/a/FooTest.kt": ok},
        }
        combined = {"all at once": {k: v for name in ("test", "test elsewhere", "guard", "guard in the tests' task", "lint",
                                                       "lint elsewhere") for k, v in faults[name].items()},
                    "compile and lint": {**faults["compile"], **faults["lint"], **faults["lint elsewhere"]}}
        patterns = ["a.FooTest", "a.BodyTest"]
        for n, (name, changes) in enumerate({**faults, **combined}.items()):
            with self.subTest(name):
                wt = self.check_repo(f"tree{n}", changes)
                tests = self.run_all(self.submit(f"tree{n}", tests=patterns))[0]
                guards = self.run_all(self.submit(f"tree{n}", "guards"))[0]
                modules = {lint_local.module_of(p) for p in changes}
                lints = [self.run_all(self.submit(f"tree{n}", "lint", module=m))[0] for m in sorted(modules)]
                three = [tests, guards, *lints]
                res = self.check(wt, *patterns)
                self.assertEqual("passed" if all(r["status"] == "passed" for r in three) else "failed", res["status"])
                self.assertEqual(res["status"] != "passed", bool(res["exit"]))
                status = self.statuses(res)
                self.assertEqual(tests["status"], status["tests"])
                # A fork that dies in :test leaves the guards of that task without a result: they do not pass
                self.assertEqual("failed" if name == "dead fork" else guards["status"], status["guards"])
                self.assertEqual({f"lint {m}": r["status"] for m, r in zip(sorted(modules), lints)},
                                 {k: v for k, v in status.items() if k.startswith("lint ")})
                self.assertEqual(sorted(f["test"] for f in tests["failed"]), sorted(f["test"] for f in res["failed"]))
                self.assertEqual(sorted(f["test"] for f in guards["failed"]),
                                 sorted(f["test"] for f in res["guard_failures"]))
                self.assertEqual(sorted(f for r in lints for f in r["lint_findings"]), sorted(res["lint_findings"]))
                self.assertEqual(sorted(set(tests["compile_errors"] + guards["compile_errors"])),
                                 sorted(set(res["compile_errors"])))

    def test_a_check_pattern_that_runs_no_test_fails_though_the_guards_share_its_task(self):
        wt = self.check_repo(changes={"src/test/kotlin/a/NewGpuTest.kt": "@GpuTest class NewGpuTest { fun draws() }\n"})
        for pattern in ("a.Typo", "a.FooTest.typo", "a.NewGpuTest"):
            with self.subTest(pattern):
                if pattern == "a.Typo":
                    with self.assertRaises(ValueError):
                        self.submit("tooling", tests=[pattern])
                else:
                    self.assertEqual("failed", self.run_all(self.submit("tooling", tests=[pattern]))[0]["status"])
                res = self.check(wt, pattern)
                self.assertEqual(("failed", 1), (res["status"], res["exit"]))
                self.assertEqual({"tests": "failed", "guards": "passed"},
                                 {k: v.replace("reused", "passed") for k, v in self.statuses(res).items() if k != "lint root"})
                self.assertIn(pattern if "tests: FAILED (no test ran" in builder.format_result(res) else ":test failed",
                              builder.format_result(res))
        self.assertEqual("passed", self.check(wt, "a.FooTest.works")["status"])

    def test_check_result_lists_tests_guards_and_lint_apart(self):
        wt = self.check_repo(changes={
            "src/test/kotlin/a/FooTest.kt": "class FooTest { fun breaksFoo() }\n",
            "guards/src/test/kotlin/com/pafoid/skate/architecture/LayerGuardTest.kt": "fun breaksLayer()\n",
            "engine-runtime/src/main/kotlin/a/Body.kt": "val x = BAD_STYLE\n"})
        text = builder.format_result(self.check(wt, "a.FooTest"))
        for line in ("  tests: FAILED (:test failed)", "  guards: FAILED (:guards:test failed)", "  lint root: passed",
                     "  lint engine-runtime: FAILED (:engine-runtime:detekt failed)",
                     "failed tests (1):\n  FAILED a.FooTest > breaksFoo(): planted",
                     "guard failures (1):\n  FAILED com.pafoid.skate.architecture.LayerGuardTest > breaksLayer(): planted",
                     "lint findings (1;"):
            self.assertIn(line, text)
        self.assertNotIn("DONE line", text)

    def test_a_check_after_a_failure_runs_what_failed_and_what_the_fix_can_reach(self):
        bad = "val x = BAD_STYLE\n"
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": bad, "engine-runtime/src/main/kotlin/a/Body.kt": "package a //\n"})
        first = self.check(wt, "a.FooTest")
        self.assertEqual({"tests": "passed", "guards": "passed", "lint root": "failed", "lint engine-runtime": "passed"},
                         self.statuses(first))
        # Nothing changed: only the failed part
        again = self.check(wt, "a.FooTest")
        self.assertEqual([":detekt"], self.ran())
        self.assertEqual(("failed", {"tests": "reused", "guards": "reused", "lint root": "failed",
                                     "lint engine-runtime": "reused"}), (again["status"], self.statuses(again)))
        # The fix is source code: the tests and guards read it, the other module's lint does not
        self.write_test_sources(wt, {"src/main/kotlin/a/Main.kt": "val y = 1\n"})
        fixed = self.check(wt, "a.FooTest")
        self.assertEqual("passed", fixed["status"])
        self.assertEqual([":test", ":guards:test", ":detekt"], self.ran())
        self.assertEqual("reused", self.statuses(fixed)["lint engine-runtime"])
        self.assertIn(f"lint engine-runtime: passed in job {first['id']}", builder.format_result(fixed))
        # Other patterns are other tests
        self.check(wt, "a.BodyTest")
        self.assertEqual([":engine-runtime:test"], self.ran())
        # --rerun takes nothing for granted
        self.check(wt, "a.FooTest", rerun=True)
        self.assertEqual([":test", ":guards:test", ":detekt", ":engine-runtime:detekt"], self.ran())

    def test_a_part_that_fails_on_a_tree_it_passed_on_is_not_reused(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        self.check(wt, "a.FooTest")
        self.worktree("tooling", ["fail"])  # a flaky test
        self.assertEqual("failed", self.check(wt, "a.FooTest", rerun=True)["status"])
        self.check(wt, "a.FooTest")
        self.assertEqual([":test", ":guards:test", ":detekt"], self.ran())

    def test_a_failure_the_log_does_not_explain_passes_no_part(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        self.worktree("tooling", ["compile-error"])  # no task named, no BUILD FAILED line
        self.assertEqual({"tests": "failed", "guards": "failed", "lint root": "failed"},
                         self.statuses(self.check(wt, "a.FooTest")))
        two = ("> Task :test\n> Task :detekt FAILED\nFAILURE: Build completed with 2 failures.\n"
               "Execution failed for task ':detekt'.\n> Analysis failed\nBUILD FAILED in 1s\n")
        self.assertIsNone(builder.check_task_failures(two))
        self.assertEqual(({":test", ":detekt"}, {":detekt": "Analysis failed"}),
                         builder.check_task_failures(two.replace("completed with 2 failures", "failed with an exception")))

    def test_a_check_on_a_tree_that_passed_returns_without_a_job_or_a_builder(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        job = self.check(wt, "a.FooTest")["id"]
        (self.spool / "state.json").unlink()  # no builder runs from here on

        def again():
            r = self.cli("check", "--tests", "a.FooTest", cwd=wt)
            return r.returncode, r.stdout
        code, text = again()
        self.assertEqual(0, code, text)
        self.assertIn("has not changed since its last green check; no job queued", text)
        self.assertIn(f"DONE line: (tests: a.FooTest; lint: root; guards: green; check: {job})", text)
        self.commit_all(wt)  # the same files, committed
        self.assertEqual(0, again()[0])
        self.write_test_sources(wt, {"docs/testing/A-1.md": "more steps\n", ".issues/A.md": "x\n"})
        self.assertEqual(0, again()[0])
        for path in ("docs/api.md", "assets/a.png", "src/main/kotlin/a/New.kt"):
            self.write_test_sources(wt, {path: "new\n"})
            self.assertEqual(69, again()[0], path)  # it wants a job
            (wt / path).unlink()
        self.assertEqual(0, again()[0])
        self.assertEqual(1, len(self.calls("tooling")))

    def test_a_check_runs_on_the_unit_lane_beside_the_gate_and_joins_no_gpu_job(self):
        # TLG-165: a GPU job of another worktree holds the GPU meanwhile; one of the same worktree waits for the check
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        self.worktree("tooling", ["hold"])
        gpu = self.submit("render", "gpu", plan=["hold"], tests=["a.B"])
        self.run_until(lambda: gpu in self.server.running and self.server.running[gpu].proc)
        check = builder.submit(self.spool, builder.build_request("check", wt, tests=["a.FooTest"]))
        self.run_until(lambda: check in self.server.running and self.server.running[check].proc)
        r = self.server.running[check]
        self.assertFalse(builder.gated(r.job) or builder.gpu_bound(r.job) or r.gate)
        own = self.submit("tooling", "gpu", tests=["a.FooTest"])
        self.server.tick()
        self.assertNotIn(own, self.server.running)
        self.assertEqual([], r.joined)
        self.release()
        results = self.run_all(gpu, check, own)
        self.assertEqual(["", "", ""], [x.get("joined_to", "") for x in results])
        self.assertEqual((0, 0), (results[1]["gate_wait_s"], results[1]["gpu_s"]))
        args = self.calls("tooling")[0]["args"]
        self.assertFalse([a for a in args if a == "-I" or "skate.gate" in a], args)

    def test_status_and_summary_know_checks_and_their_parts(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "val x = BAD_STYLE\n"})
        self.worktree("tooling", ["hold"])
        ask = builder.build_request("check", wt, tests=["a.FooTest"])
        first = builder.submit(self.spool, ask)
        self.server.write_state(time.time())

        def shown(printer, *args):
            lines = []
            printer(self.spool, *args, out=lines.append)
            return "\n".join(lines)
        self.assertIn(f"{first} skate-tooling unit (check)", shown(builder.print_status, None))
        self.run_until(lambda: first in self.server.running and self.server.running[first].proc)
        self.server.write_state(time.time())
        self.assertIn("(check: tests, guards, lint root)", shown(builder.print_status, None))
        self.release()
        self.run_all(first)
        failing = self.check(wt, "a.FooTest", rerun=True)
        self.check(wt, "a.FooTest")                     # the first question on the same tree: a repeat, lint only
        self.check(wt, "a.FooTest")                     # again
        self.write_test_sources(wt, {"src/main/kotlin/a/Main.kt": "val y = 1\n"})
        self.check(wt, "a.FooTest")                     # another tree
        self.check(wt, "a.FooTest")                     # nothing to run: no repeat
        day = time.strftime("%Y-%m-%d")
        history = builder.read_history(self.spool, day)
        self.assertEqual(6, len(history))
        self.assertEqual({"tests": "passed", "guards": "passed", "lint root": "failed"},
                         next(e for e in history if e["id"] == failing["id"])["parts"])
        self.assertEqual(2, len(builder.repeats(history)))
        text = shown(builder.print_summary, day)
        self.assertIn("repeats on an unchanged tree: 2 jobs", text)
        # The first job only slept: no test ran in it, so its tests and guards did not pass
        self.assertIn("checks: 6 jobs; tests 3 run, 1 failed, 3 not run again; guards 3 run, 1 failed, 3 not run again; "
                      "lint 5 run, 3 failed, 1 not run again", text)

    def test_a_check_put_back_in_the_queue_is_still_the_same_request(self):
        wt = self.check_repo()
        ask = builder.build_request("check", wt, tests=["a.FooTest"])
        planned = {**ask, "tasks": [":test"], "check_plan": {"parts": []}, "attempts": 1}  # as recover() re-queues it
        self.assertEqual(builder.request_key(ask), builder.request_key(planned))
        self.assertEqual([], builder.unknown_fields(planned, builder.REQUEST_FIELDS))
        self.assertNotEqual(builder.request_key(ask), builder.request_key({**ask, "check": False}))

    def test_check_with_nothing_to_check_exits_0(self):
        wt = self.check_repo(changes={"docs/testing/A-1.md": "more steps\n"})
        r = self.cli("check", cwd=wt)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("guards skipped (--changed)", r.stdout)
        self.assertIn("no test given, no module to lint and no guard to run", r.stdout)

    def test_check_plans_when_it_starts_and_stores_nothing_for_a_tree_edited_under_it(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        job = builder.submit(self.spool, builder.build_request("check", wt))
        self.write_test_sources(wt, {"engine-runtime/src/main/kotlin/a/Body.kt": "val x = BAD_STYLE\n"})  # while it waits
        res = self.run_all(job)[0]
        self.assertEqual("failed", self.statuses(res)["lint engine-runtime"])
        with unittest.mock.patch.dict(os.environ, {"FAKE_MODEL_EDIT": "engine-runtime/src/main/kotlin/a/Body.kt"}):
            res = self.check(wt, rerun=True)
        self.assertTrue(res["tree_changed"])
        self.assertIn("WARNING: the working tree changed", builder.format_result(res))
        self.check(wt)
        self.assertEqual([":test", ":guards:test", ":engine-runtime:detekt"], self.ran())  # root's files stayed the same

    def test_check_lints_a_module_for_its_kotlin_its_baseline_and_detekts_configuration(self):
        wt = self.check_repo()
        for m in ("android/src/main/kotlin", "services/online/src/main/kotlin"):
            (wt / m).mkdir(parents=True)
        for changed, modules in ((["src/main/kotlin/a/A.kt"], ["root"]), (["src/main/resources/a.json", "README.md"], []),
                                 (["tools/cli/src/test/kotlin/A.kt", "android/src/main/kotlin/B.kt"], ["tools:cli", "android"]),
                                 (["detekt-baseline.xml"], ["root"]),
                                 (["engine-runtime/detekt-baseline.xml"], ["engine-runtime"]),
                                 (["config/detekt/detekt.yml"], ["root", "engine-runtime", "tools:cli", "guards", "services:online"])):
            self.assertEqual(modules, builder.check_lint_modules(wt, changed), changed)

    def test_check_that_lints_android_includes_it_in_the_build(self):
        wt = self.check_repo(changes={"android/src/main/kotlin/a/Player.kt": "package a\n"})
        self.assertEqual("passed", self.check(wt)["status"])
        call = self.calls("tooling")[0]
        self.assertIn("-Pskate.android=true", call["args"])
        self.assertIn(":android:detekt", call["args"])
        self.assertEqual("C:\\Sdk\\", call["env"].get("ANDROID_HOME", "") + "\\")

    def test_check_retries_a_host_failure_and_reruns_everything_after_a_clean(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        self.worktree("tooling", ["stale", "pass"])
        res = self.check(wt, "a.FooTest")
        self.assertEqual(("passed", ["stale_classes"]), (res["status"], res["infra"]))
        self.assertEqual([":clean", ":guards:clean", ":test", ":guards:test", ":detekt"], self.ran())

    def test_check_fixes_the_format_first_then_queues(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a //\n"})
        self.start_server()
        jars = Path(self.tmp.name) / "jars"
        jars.mkdir()
        for name, _, _ in lint_local.JARS.values():
            (jars / name).write_bytes(b"jar")
        java = Path(self.tmp.name) / "java-fake.py"
        java.write_text("import sys\na = open(sys.argv[-1][1:]).read().splitlines()\nif '--auto-correct' in a:\n"
                        "    open(a[a.index('--input') + 1], 'w').write('package a // tidy\\n')\n")
        with unittest.mock.patch.dict(os.environ, {"SKATE_BUILDER_LINT_JAVA": f"{sys.executable} {java}",
                                                   "SKATE_BUILDER_DETEKT_DIR": str(jars)}):
            r = self.cli("check", "--tests", "a.FooTest", cwd=wt)
            self.assertEqual(0, r.returncode, r.stdout)
            self.assertLess(r.stdout.index("fixed: src/main/kotlin/a/Main.kt"), r.stdout.index("submitted"))
            self.assertEqual("package a // tidy\n", (wt / "src/main/kotlin/a/Main.kt").read_text())
            again = self.cli("check", "--tests", "a.FooTest", cwd=wt)  # the job passed the fixed tree
        self.assertIn("no job queued", again.stdout)
        self.assertEqual(1, len(self.calls("tooling")))

    def test_check_queues_nothing_while_the_local_lint_has_findings_left(self):
        wt = self.check_repo(changes={"src/main/kotlin/a/Main.kt": "package a // BAD\n"})
        self.start_server()
        jars = Path(self.tmp.name) / "jars"
        jars.mkdir()
        for name, _, _ in lint_local.JARS.values():
            (jars / name).write_bytes(b"jar")
        java = Path(self.tmp.name) / "java-fake.py"
        java.write_text("import os, sys\na = open(sys.argv[-1][1:]).read().splitlines()\nif '--auto-correct' not in a:\n"
                        "    path = 'src/main/kotlin/a/Main.kt'\n    text = open(path).read()\n"
                        "    if 'BAD' in text:\n"
                        "        print(os.path.abspath(path) + ':1:1: Line too long [MaxLineLength]')\n"
                        "        sys.exit(2)\n"
                        "    if 'CRASH' in text:\n        sys.exit(1)\n")
        ask = ("check", "--tests", "a.FooTest")
        with unittest.mock.patch.dict(os.environ, {"SKATE_BUILDER_LINT_JAVA": f"{sys.executable} {java}",
                                                   "SKATE_BUILDER_DETEKT_DIR": str(jars)}):
            r = self.cli(*ask, cwd=wt)
            self.assertEqual(1, r.returncode, r.stdout)
            self.assertIn("src/main/kotlin/a/Main.kt:1:1: Line too long [MaxLineLength]", r.stdout)
            self.assertIn("check failed: 1 lint finding(s) left (above); no job queued", r.stdout)
            self.assertNotIn("submitted", r.stdout)
            self.assertEqual([], [p for d in ("queue", "running", "jobs") for p in (self.spool / d).glob("*tooling*")])
            for n, text in enumerate(("package a // fixed\n", "package a // CRASH\n"), 1):  # clean; detekt itself failed
                (wt / "src/main/kotlin/a/Main.kt").write_text(text)
                r = self.cli(*ask, cwd=wt)
                self.assertEqual(0, r.returncode, r.stdout)
                self.assertEqual("CRASH" in text, "lint --fix did not run; the job still lints" in r.stdout, r.stdout)
                self.assertEqual(n, len(self.calls("tooling")))
        (wt / "src/main/kotlin/a/Main.kt").write_text("package a // BAD again\n")
        with unittest.mock.patch.object(lint_local, "java_cmd", return_value=None), contextlib.chdir(wt), \
                unittest.mock.patch.object(builder, "queue_request", side_effect=lambda *a, before: before()) as queue:
            out = []
            self.assertEqual(0, builder.run_check(self.spool, builder.build_request("check", wt), 1, out.append))
        self.assertEqual(1, queue.call_count)
        self.assertIn("check: lint --fix did not run; the job still lints", out)

    def test_the_landing_job_is_one_request_every_builder_takes(self):
        wt = self.check_repo()
        req = builder.landing_request(wt, ["a.FooTest"])
        self.assertLessEqual(set(req), builder.LEGACY_REQUEST_FIELDS | {"task_tests"})
        self.assertIn(":compileTestKotlin", req["tasks"])
        self.assertIn("a.FooTest", req["task_tests"][":test"])
        self.assertIn(builder.GUARDS_PATTERN, [t for tests in req["task_tests"].values() for t in tests])
        self.assertTrue(req["rerun"])  # the guards read files that no test task declares

    def test_check_takes_only_tests_and_rerun_and_an_older_builder_refuses_it(self):
        wt = self.check_repo()
        for kw in ({"module": "root"}, {"rhi": "gl"}, {"ci": True}, {"profile": True}, {"tests": ["a; rm"]}):
            with self.assertRaises(ValueError, msg=kw):
                builder.build_request("check", wt, **kw)
        for option in (("--changed",), ("--module", "root"), ("--fix",)):
            self.assertEqual(2, self.cli("check", *option, cwd=wt).returncode, option)
        req = builder.build_request("check", wt)
        self.assertEqual(["check"], builder.unknown_fields(req, builder.REQUEST_FIELDS - {"check"}))

    def test_check_case_matches_as_gradles_filter_does(self):
        cases = ((True, "a.*", "a.b.FooTest", "works()"), (True, "a.FooTest", "a.FooTest$Inner", "works()"),
                 (True, "a.FooTest.works", "a.FooTest", "works(int)[1]"), (True, "FooTest", "a.FooTest", "x()"),
                 (True, "FooTest$Inner.works", "a.FooTest$Inner", "works()"), (True, "a.FooTest.many", "a.FooTest", "[1] x"),
                 (True, "a.FooTest.reads a file", "a.FooTest", "reads a file()"), (False, "a.FooTest.typo", "a.FooTest", "works()"),
                 (False, "FooTest", "a.BarFooTest", "x()"), (False, "a.Foo", "a.FooTest", "x()"),
                 (False, "b.*", "a.b.FooTest", "x()"))
        for expected, pattern, cls, name in cases:
            self.assertEqual(expected, builder.check_case_matches(pattern, cls, name), (pattern, cls, name))

    def test_guards_changed_with_only_docs_changed_exits_0_without_a_builder(self):
        wt = self.guards_repo()
        self.write_test_sources(wt, {"docs/testing/TLG-133.md": "steps\n"})
        r = self.cli("guards", "--changed", cwd=wt)  # no builder running: a skip needs none
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("guards skipped (--changed)", r.stdout)
        self.assertEqual([], list((self.spool / "queue").glob("*.json")))

    def test_guards_changed_with_a_code_change_runs_every_guard(self):
        self.start_server()
        wt = self.guards_repo()
        (self.fake_dir / "tooling").mkdir(parents=True, exist_ok=True)
        self.write_test_sources(wt, {"docs/x.md": "x\n", "src/main/kotlin/A.kt": "class A\n"})
        r = self.cli("guards", "--changed", cwd=wt)
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("1 of 2 path(s)", r.stdout)
        args = self.calls("tooling")[0]["args"]
        self.assertEqual([":test", "--tests", "com.pafoid.skate.architecture.*", "--rerun"], args[-4:])
        r = self.cli("guards", cwd=wt)  # without --changed: no git check, the guards run
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertNotIn("--changed", r.stdout)
        self.assertEqual(2, len(self.calls("tooling")))

    def test_guards_options_are_refused(self):
        wt = self.guards_repo()
        for args in (("test", "--changed"), ("gpu", "--tests", "a.B", "--changed"), ("guards", "--tests", "a.*"),
                     ("guards", "--module", "tools:cli"), ("guards", "--rerun"), ("lint", "--local", "--changed")):
            r = self.cli(*args, cwd=wt)
            self.assertEqual(2, r.returncode, (args, r.stdout))
        r = self.cli("guards", "--changed", cwd=wt)
        self.assertEqual(0, r.returncode, r.stdout)  # nothing changed since master: skipped
        subprocess.run(["git", "-C", str(wt), "branch", "-D", "master"], check=True, capture_output=True)
        r = self.cli("guards", "--changed", cwd=wt)
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("no merge base", r.stdout)

    def test_a_guards_job_starts_gradle_beside_its_start_snapshot(self):
        saved_tree = builder.tree_state
        gate = threading.Event()
        snapshots = []

        def gated_tree_state(wt, *rest):
            snapshots.append(time.time())
            if len(snapshots) == 1:  # the start snapshot waits until Gradle has run
                gate.wait(120)
            return saved_tree(wt, *rest)
        builder.tree_state = gated_tree_state
        try:
            job = self.submit("tooling", "guards", plan=["pass"])
            self.run_until(lambda: self.calls("tooling") and job in self.server.finishing)
            self.assertEqual(1, len(snapshots))  # the end snapshot waits for the start one
            gate.set()
            res, = self.run_all(job)
            other = self.submit("tooling", plan=["pass"], tests=[builder.GUARDS_PATTERN])  # not rerun: waits
            gate.clear()
            snapshots.clear()
            self.server.tick()
            time.sleep(0.3)
            self.server.tick()
            self.assertEqual(1, len(snapshots))
            self.assertEqual(1, len(self.calls("tooling")))  # Gradle waits for the start snapshot
            gate.set()
            self.run_all(other)
        finally:
            gate.set()
            builder.tree_state = saved_tree
        self.assertEqual(("passed", False), (res["status"], res["tree_changed"]))
        self.assertEqual(2, len(self.calls("tooling")))

    # ---- results
    def test_passing_run_reports_totals_from_fresh_junit_xml(self):
        job = self.submit("tooling", plan=["xml-pass"], tests=["a.*"])
        res, = self.run_all(job)
        self.assertEqual(("passed", 0, 1), (res["status"], res["exit"], res["attempts"]))
        self.assertEqual({"tests": 2, "failures": 0, "errors": 0, "skipped": 1}, res["totals"])
        self.assertIn("a.*", self.calls("tooling")[0]["args"])
        self.assertFalse(res["tree_changed"])

    def test_old_junit_xml_from_an_earlier_run_is_not_counted(self):
        self.run_all(self.submit("tooling", plan=["fail"]))
        old = time.time() - 3600
        for f in (self.trees / "tooling" / "build").rglob("*.xml"):
            os.utime(f, (old, old))
        res, = self.run_all(self.submit("tooling", plan=["no-result"]))
        self.assertEqual(("failed", {}), (res["status"], {k: v for k, v in res["totals"].items() if v}))
        self.assertIn("the job wrote no test result", res["note"])

    # ---- a job that executed no test (TLG-180)
    def test_a_job_whose_test_tasks_were_up_to_date_is_reused_not_passed(self):
        res, = self.run_all(self.submit("tooling", "gpu", plan=["reuse :testGpu"], tests=["a.OneGpuTest"], rhi="vulkan"))
        self.assertEqual(("reused", 0), (res["status"], res["exit"]))
        text = builder.format_result(res)
        self.assertIn("NO TEST RAN: Gradle reused the last green result of :testGpu", text)
        self.assertNotIn("passed", text)

    def test_a_job_whose_tests_all_skipped_themselves_fails(self):
        res, = self.run_all(self.submit("tooling", plan=["all-skipped"]))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]))
        self.assertIn("every test skipped itself", res["note"])

    def test_only_test_tasks_that_never_ran_in_the_job_count_as_reused(self):
        log = ("=== attempt 1: x\r\n> Task :compileKotlin UP-TO-DATE\r\n> Task :test\r\n=== attempt 2: x\r\n"
               "> Task :test UP-TO-DATE\r\n> Task :engine-runtime:test FROM-CACHE\r\n> Task :guards:test FAILED2 tests\r\n")
        self.assertEqual([":engine-runtime:test"], builder.reused_tasks(log))

    def test_a_joined_job_whose_task_was_up_to_date_is_reused_beside_one_that_ran(self):
        job = {"tasks": [":engine-desktop:testGpu"], "tests": ["b.TwoGpuTest"], "lane": "gpu"}
        log = "> Task :testGpu\n> Task :engine-desktop:testGpu UP-TO-DATE\n"
        status, _, _ = builder.joined_verdict(job, "passed", [], {"a.OneGpuTest"}, log)
        res = {"status": status, "note": ""}
        builder.settle_unrun(res, job, builder.reused_tasks(log), 0)
        self.assertEqual("reused", res["status"])

    def test_failing_test_is_the_agents_failure_with_the_failed_test_named(self):
        res, = self.run_all(self.submit("tooling", plan=["fail"]))
        self.assertEqual(("failed", 1, 1, []), (res["status"], res["exit"], res["attempts"], res["infra"]))
        self.assertEqual([{"test": "a.FooTest > breaks()", "message": "expected: 1 but was: 2"}], res["failed"])

    def test_compile_errors_are_listed(self):
        res, = self.run_all(self.submit("tooling", "compile", plan=["compile-error"]))
        self.assertEqual("failed", res["status"])
        self.assertEqual(["e: file:///C:/x/Foo.kt:3:5 Unresolved reference: bar"], res["compile_errors"])

    def test_tree_edited_during_the_run_is_flagged(self):
        res, = self.run_all(self.submit("tooling", plan=["touch"]))
        self.assertTrue(res["tree_changed"])
        self.assertIn("WARNING: the working tree changed", builder.format_result(res))

    def test_docs_and_markdown_edited_during_the_run_are_not_flagged(self):
        for path in ("docs/testing/TLG-77.md", "docs/notes.txt", "README.md"):
            res, = self.run_all(self.submit("tooling", plan=[f"touch {path}"]))
            self.assertFalse(res["tree_changed"], path)

    def test_source_edited_during_the_run_is_still_flagged(self):
        res, = self.run_all(self.submit("tooling", plan=["touch src/main/kotlin/Foo.kt"]))
        self.assertTrue(res["tree_changed"])

    def test_baselines_rewritten_by_detekt_baseline_do_not_flag_its_own_run(self):
        res, = self.run_all(self.submit("tooling", "lint", plan=["touch tools/cli/detekt-baseline.xml"], baseline=True))
        self.assertFalse(res["tree_changed"])
        res, = self.run_all(self.submit("tooling", "lint", plan=["touch tools/cli/detekt-baseline.xml"]))
        self.assertTrue(res["tree_changed"])

    def test_changed_paths_reads_rename_sources(self):
        status = b"R  docs/new.md\0src/Old.kt\0 M a.kt\0?? docs/x.md\0"
        self.assertEqual(["docs/new.md", "src/Old.kt", "a.kt", "docs/x.md"], builder.changed_paths(status))
        self.assertTrue(builder.build_relevant("src/Old.kt"))
        self.assertFalse(builder.build_relevant("docs/x.kt"))
        self.assertFalse(builder.build_relevant("tools/herdr/README.MD"))

    # ---- host failures
    def test_foreign_stop_is_retried_and_the_result_is_the_retry(self):
        res, = self.run_all(self.submit("tooling", plan=["stop", "pass"]))
        self.assertEqual(("passed", 2, ["stop_command_received"]), (res["status"], res["attempts"], res["infra"]))

    def test_compile_oom_is_retried_with_a_bigger_heap(self):
        res, = self.run_all(self.submit("tooling", plan=["oom", "pass"]))
        self.assertEqual(("passed", ["compile_oom"]), (res["status"], res["infra"]))
        self.assertIn("-Dorg.gradle.jvmargs=-Xmx6g -Dfile.encoding=UTF-8", self.calls("tooling")[1]["args"])
        # the retry compiles in-process, away from the shared Kotlin daemon that ran out of memory (TLG-105)
        self.assertNotIn("-Pkotlin.compiler.execution.strategy=in-process", self.calls("tooling")[0]["args"])
        self.assertIn("-Pkotlin.compiler.execution.strategy=in-process", self.calls("tooling")[1]["args"])

    def test_broken_compiler_is_retried_without_the_daemon(self):
        res, = self.run_all(self.submit("tooling", plan=["broken", "pass"]))
        self.assertEqual(["compiler_broken"], res["infra"])
        self.assertIn("--no-daemon", self.calls("tooling")[1]["args"])
        self.assertIn("-Pkotlin.compiler.execution.strategy=in-process", self.calls("tooling")[1]["args"])
        self.assertNotIn("--stop", self.calls("tooling")[1]["args"])

    def test_tree_snapshots_never_run_on_the_scheduling_loop(self):
        saved_tree, threads = builder.tree_state, []  # git status on a big /mnt/c worktree takes 3-12 s (TLG-105)

        def tree_state(wt, *rest):
            threads.append(threading.current_thread())
            return saved_tree(wt, *rest)
        with unittest.mock.patch.object(builder, "tree_state", tree_state):
            a, b = self.submit("a", plan=["pass"]), self.submit("b", plan=["pass"])
            self.assertEqual(["passed", "passed"], [r["status"] for r in self.run_all(a, b)])
        self.assertEqual(4, len(threads))
        self.assertNotIn(threading.main_thread(), threads)
        self.assertFalse((self.spool / "running" / f"{a}.json").exists())

    def test_a_worktree_waits_for_its_last_result_before_its_next_job(self):
        saved_tree = builder.tree_state
        gate = threading.Event()

        def gated_tree_state(wt, *rest):
            if self.calls("tooling"):  # the end snapshot of the first job
                gate.wait(120)
            return saved_tree(wt, *rest)
        builder.tree_state = gated_tree_state
        try:
            first = self.submit("tooling", plan=["pass"])
            self.run_until(lambda: first in self.server.finishing)
            second = self.submit("tooling", "compile", plan=["pass"])
            self.server.tick()
            self.assertEqual([], [r.id for r in self.server.running.values()])
            self.assertEqual("running", builder.job_phase(self.spool, first))
            gate.set()
            res = self.run_all(first, second)
        finally:
            gate.set()
            builder.tree_state = saved_tree
        self.assertEqual(["passed", "passed"], [r["status"] for r in res])

    def test_stale_classes_are_retried_after_a_clean_and_a_repeat_is_the_agents_failure(self):
        res, = self.run_all(self.submit("tooling", plan=["stale", "pass"], module="tools:cli"))
        self.assertEqual("passed", res["status"])
        self.assertEqual([":tools:cli:clean", ":tools:cli:test"], [a for a in self.calls("tooling")[1]["args"] if a.startswith(":")])
        # TLG-143: the retry loads nothing from the build cache, which would restore the same stale classes
        self.assertNotIn("--rerun-tasks", self.calls("tooling")[0]["args"])
        self.assertIn("--rerun-tasks", self.calls("tooling")[1]["args"])
        res, = self.run_all(self.submit("tooling", plan=["stale", "stale"]))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]))

    def test_an_abstract_method_error_is_a_stale_class_retried_without_the_build_cache(self):
        res, = self.run_all(self.submit("tooling", plan=["recorded abstract-method-error.txt", "pass"]))
        self.assertEqual(("passed", 2, ["stale_classes"]), (res["status"], res["attempts"], res["infra"]))
        self.assertIn("--rerun-tasks", self.calls("tooling")[1]["args"])
        self.assertNotIn("Deprecated Gradle", builder.format_result(res), "the attempt that counts used none")

    def test_a_gradle_deprecation_in_the_log_is_a_warning_in_the_result(self):
        res, = self.run_all(self.submit("tooling", "compile", plan=["recorded gradle-deprecated.txt"]))
        self.assertEqual("passed", res["status"])
        self.assertIn("WARNING: the log says 'Deprecated Gradle features were used'", builder.format_result(res))
        res, = self.run_all(self.submit("tooling", plan=["recorded abstract-method-error.txt"] * 2))
        self.assertEqual("failed", res["status"])
        self.assertIn("WARNING: the log says 'Deprecated Gradle features were used'", builder.format_result(res))

    def test_a_compiler_crash_cleans_the_module_that_failed_and_is_retried_once(self):
        res, = self.run_all(self.submit("tooling", plan=["recorded kotlin-ir-crash.txt", "pass"]))
        self.assertEqual(("passed", 2, ["compiler_crash"]), (res["status"], res["attempts"], res["infra"]))
        first, second = [[a for a in c["args"] if a.startswith(":")] for c in self.calls("tooling")]
        self.assertEqual([":engine-runtime:clean", *first], second)
        self.assertNotIn("--rerun-tasks", self.calls("tooling")[1]["args"])
        text = builder.format_result(res)
        self.assertIn("the builder ran :engine-runtime:clean and retried once", text)
        self.assertNotIn("BackendException", text, "the first attempt's errors are not the result's")

    def test_a_compile_error_is_not_retried(self):
        res, = self.run_all(self.submit("tooling", plan=["recorded kotlin-compile-error.txt", "pass"]))
        self.assertEqual(("failed", 1, []), (res["status"], res["attempts"], res["infra"]))
        self.assertEqual(1, len(self.calls("tooling")))
        self.assertIn("None of the following candidates is applicable", builder.format_result(res))

    def test_a_second_compiler_crash_fails_the_job(self):
        res, = self.run_all(self.submit("tooling", plan=["recorded kotlin-ir-crash-continue.txt",
                                                         "recorded kotlin-ir-crash.txt", "pass"]))
        self.assertEqual(("failed", 1, 2), (res["status"], res["exit"], res["attempts"]))
        self.assertEqual(2, len(self.calls("tooling")))
        self.assertIn("crashed again after the clean", res["note"])
        self.assertIn("BackendException", builder.format_result(res))

    def test_crashed_modules_are_only_those_with_an_internal_compiler_error(self):
        def failed(task: str, why: str) -> str:
            return (f"Execution failed for task '{task}'.\r\n> A failure occurred while executing x.CompilerWork\r\n"
                    f"   > {why}. See log for more details\r\n\r\n")
        log = ("Exception during IR lowering\r\n" + failed(":compileKotlin", "Internal compiler error") +
               failed(":guards:compileTestKotlin", "Compilation error") +
               failed(":tools:cli:compileKotlin", "Internal compiler error"))
        self.assertEqual(["", ":tools:cli"], builder.crashed_modules(log))
        self.assertEqual("compiler_crash", builder.classify(log))
        self.assertIsNone(builder.classify("Exception during IR lowering\n" + failed(":compileKotlin", "Compilation error")))
        self.assertEqual("compile_oom", builder.classify(log + "java.lang.OutOfMemoryError: Java heap space"))

    def test_clean_before_a_retry_of_an_unqualified_task_cleans_every_project(self):
        wt = self.worktree("tooling")
        tasks = lambda req: [a for a in builder.gradle_args(req, {"clean_first": True}) if not a.startswith("-")]
        self.assertEqual(["clean", "detekt"], tasks(builder.build_request("lint", wt)))
        self.assertEqual(["clean", "test", "testGpu"], tasks(builder.build_request("full", wt)))
        self.assertEqual([":tools:cli:clean", ":tools:cli:detekt"],
                         tasks(builder.build_request("lint", wt, module="tools:cli")))

    def test_locked_results_kill_the_worktrees_processes_before_the_retry(self):
        res, = self.run_all(self.submit("tooling", plan=["locked", "pass"]))
        self.assertEqual("passed", res["status"])
        self.assertIn(str(self.trees / "tooling"), self.kills.read_text())

    def test_unreachable_daemon_is_retried_after_a_delay(self):
        res, = self.run_all(self.submit("tooling", plan=["unreachable", "pass"]))
        first, second = self.calls("tooling")
        self.assertEqual("passed", res["status"])
        self.assertGreaterEqual(second["start"] - first["end"], 0.2)

    def test_smart_app_control_block_is_retried_after_a_delay(self):
        res, = self.run_all(self.submit("tooling", plan=["sac", "pass"]))
        first, second = self.calls("tooling")
        self.assertEqual(("passed", ["smart_app_control"], 2), (res["status"], res["infra"], res["blocked_native_loads"]))
        self.assertGreaterEqual(second["start"] - first["end"], 0.2)

    def test_smart_app_control_block_on_every_attempt_is_a_host_failure_not_the_agents(self):
        res, = self.run_all(self.submit("tooling", plan=["sac", "sac"]))
        self.assertEqual(("infra_failed", 70, ["smart_app_control", "smart_app_control"], 4),
                         (res["status"], res["exit"], res["infra"], res["blocked_native_loads"]))
        self.assertIn("Smart App Control blocked 4 native library loads", builder.format_result(res))
        self.assertIn("not your code", builder.format_result(res))

    def test_smart_app_control_wins_over_the_no_class_def_found_errors_it_causes(self):
        log = "UnsatisfiedLinkError: joltjni.dll: An Application Control policy has blocked this file\n" \
              "java.lang.NoClassDefFoundError: Could not initialize class com.github.stephengold.joltjni.Body"
        self.assertEqual("smart_app_control", builder.classify(log))

    def test_host_failure_on_every_attempt_is_reported_as_infra_failed(self):
        res, = self.run_all(self.submit("tooling", plan=["stop", "oom"]))
        self.assertEqual(("infra_failed", 70, ["stop_command_received", "compile_oom"]),
                         (res["status"], res["exit"], res["infra"]))
        self.assertIn("not your code", builder.format_result(res))

    # ---- run lane (TLG-89)
    def run_job(self, name, plan=("window",), **spec):
        wt = self.worktree(name, plan)
        return builder.submit(self.spool, builder.build_request("run", wt, run={"target": "editor", **spec}))

    def host_calls(self):
        p = self.fake_dir / "runhost" / "calls.txt"
        return p.read_text().splitlines() if p.exists() else []

    def test_run_maps_editor_and_game_to_their_gradle_tasks_with_checked_options(self):
        wt = self.worktree("tooling")
        req = builder.build_request("run", wt, run={"target": "editor"})
        self.assertEqual(("run", [":run"], {"target": "editor", "bin": "", "seconds": 15, "shots": [15], "video": False}),
                         (req["lane"], req["tasks"], req["run"]))
        (wt / "builds").mkdir()
        (wt / "builds" / "game.bin").write_bytes(b"SKATE")
        game = builder.build_request("run", wt, run={"target": "game", "bin": "builds/game.bin", "seconds": 5,
                                                     "shots": [4, 1, 4], "video": True})
        self.assertEqual(([":runGame"], str(wt / "builds" / "game.bin"), [1, 4], True),
                         (game["tasks"], game["run"]["bin"], game["run"]["shots"], game["run"]["video"]))
        args = builder.gradle_args({**game, "id": "x"}, {})
        self.assertEqual(":runGame", args[-2])
        self.assertTrue(args[-1].startswith("-PskateBin=") and args[-1].endswith("game.bin"), args)
        self.assertNotIn("--tests", args)
        self.assertNotIn("--rerun", args)
        self.assertNotEqual(builder.request_key(req), builder.request_key(game))
        bad = [({"target": "editor2"}, {}), ({"target": "game"}, {}), ({"target": "game", "bin": "nope.bin"}, {}),
               ({"target": "editor", "bin": "builds/game.bin"}, {}), ({"target": "editor", "seconds": 0}, {}),
               ({"target": "editor", "seconds": 500}, {}), ({"target": "editor", "seconds": 5, "shots": [6]}, {}),
               ({"target": "editor", "shots": list(range(11))}, {}), ({"target": "editor"}, {"tests": ["a.*"]}),
               ({"target": "editor"}, {"rhi": "vulkan"}), ({"target": "editor"}, {"module": "tools:cli"})]
        for spec, kw in bad:
            with self.assertRaises(ValueError, msg=f"{spec} {kw}"):
                builder.build_request("run", wt, run=spec, **kw)
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, run={"video": True})

    def test_client_parses_the_run_options_and_refuses_bad_ones(self):
        r = self.cli("run")
        self.assertEqual(2, r.returncode)
        self.assertIn("run takes one target", r.stdout)
        for args in (("run", "editor", "--seconds", "soon"), ("run", "editor", "game"), ("run", "editor", "--fps", "9"),
                     ("run", "game"), ("test", "--video")):
            self.assertEqual(2, self.cli(*args).returncode, args)
        self.start_server()
        self.worktree("tooling", ["window"])
        r = self.cli("run", "editor", "--seconds", "2", "--shot", "1", "--shot", "2", "--video")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("app window: 'Skate Editor' (320x200, pid 4242), 2.0 s, closed", r.stdout)
        self.assertEqual(2, r.stdout.count("screenshot: "))
        self.assertIn("video: ", r.stdout)
        for args in (("run", "editor", "--play"), ("run", "editor", "--project", "nope"),
                     ("run", "game", "--project", "x"), ("test", "--play")):
            self.assertEqual(2, self.cli(*args).returncode, args)

    def test_client_sends_the_editor_launch_options(self):
        self.start_server()
        wt = self.worktree("tooling", ["window"])
        (wt / "proj").mkdir()
        (wt / "proj" / "Demo.skateproject").write_text("{}")
        r = self.cli("run", "editor", "--project", "proj", "--scene", "MainScene", "--play", "--seconds", "1")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("screenshot: ", r.stdout)
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(("MainScene", "1"), (env["SKATE_EDITOR_SCENE"], env["SKATE_EDITOR_PLAY"]))

    def test_run_editor_takes_a_project_folder_or_file_a_scene_and_play(self):
        wt = self.worktree("tooling")
        (wt / "templates" / "showcase").mkdir(parents=True)
        proj = wt / "templates" / "showcase" / "FeatureShowcase.skateproject"
        proj.write_text("{}")
        req = builder.build_request("run", wt, run={"target": "editor", "project": "templates/showcase", "play": True})
        self.assertEqual({"target": "editor", "bin": "", "seconds": 15, "shots": [15], "video": False,
                          "project": str(proj.resolve()), "play": True}, req["run"])
        by_file = builder.build_request("run", wt, run={"target": "editor", "project": str(proj), "scene": "MainScene"})
        self.assertEqual((str(proj.resolve()), "MainScene"), (by_file["run"]["project"], by_file["run"]["scene"]))
        self.assertNotIn("play", by_file["run"])
        self.assertNotEqual(builder.request_key(req), builder.request_key(by_file))
        plain = builder.build_request("run", wt, run={"target": "editor", "project": "", "scene": "", "play": False})
        self.assertEqual(set(builder.RUN_BASE_KEYS), set(plain["run"]), "unset launch options add no keys")
        (wt / "two").mkdir()
        (wt / "two" / "a.skateproject").write_text("{}")
        (wt / "two" / "b.skateproject").write_text("{}")
        (wt / "builds").mkdir()
        (wt / "builds" / "game.bin").write_bytes(b"SKATE")
        bad = [{"play": True}, {"scene": "MainScene"}, {"project": "nope"}, {"project": "two"}, {"project": "tracked.txt"},
               {"project": "templates/showcase", "scene": "a;b"},
               {"target": "game", "bin": "builds/game.bin", "project": "templates/showcase"}]
        for spec in bad:
            with self.assertRaises(ValueError, msg=spec):
                builder.build_request("run", wt, run={"target": "editor", **spec})
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, run={"play": True})

    def test_run_editor_passes_the_launch_project_to_the_app_through_wslenv(self):
        wt = self.worktree("tooling", ("window",))
        (wt / "proj").mkdir()
        (wt / "proj" / "Demo.skateproject").write_text("{}")
        res, = self.run_all(builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "project": "proj", "scene": "Main Scene", "play": True, "seconds": 2})))
        self.assertEqual("passed", res["status"], res)
        env = self.calls("tooling")[0]["env"]
        self.assertEqual((str((wt / "proj" / "Demo.skateproject").resolve()), "Main Scene", "1"),
                         (env["SKATE_EDITOR_PROJECT"], env["SKATE_EDITOR_SCENE"], env["SKATE_EDITOR_PLAY"]))
        self.assertTrue({"SKATE_EDITOR_PROJECT", "SKATE_EDITOR_SCENE", "SKATE_EDITOR_PLAY"}
                        <= set(env["WSLENV"].split(":")), env["WSLENV"])
        plain = builder.run_capture_env(Path("/x/job"), {"shots": [1]}, base={})
        self.assertFalse(any(k.startswith("SKATE_EDITOR_") for k in plain), plain)

    def test_run_editor_keeps_its_settings_in_the_job_with_a_copy_of_the_humans_config_and_no_layout(self):
        human = Path(self.tmp.name) / "appdata" / "Skate"
        human.mkdir(parents=True)
        (human / "editor.config").write_text('{"last": "p"}')
        for name in ("imgui.ini", "imgui.windows", "imgui.toolbars"):
            (human / name).write_text("window.project_wizard")
        os.environ["SKATE_BUILDER_EDITOR_USER_DATA"] = str(human)
        job = Path(self.tmp.name) / "job"
        folder = builder.prepare_run_user_data(job, {"target": "editor"})
        self.assertEqual(job / "userdata", folder)
        self.assertEqual(["editor.config"], sorted(p.name for p in folder.iterdir()))
        self.assertEqual('{"last": "p"}', (folder / "editor.config").read_text())
        self.assertIsNone(builder.prepare_run_user_data(Path(self.tmp.name) / "game", {"target": "game"}))
        self.assertFalse((Path(self.tmp.name) / "game").exists())
        env = builder.run_capture_env(job, {"target": "editor", "shots": [1]}, base={"JAVA_TOOL_OPTIONS": "-Xss2m"})
        self.assertEqual(f"-Xss2m -Dskate.userDataDir={folder}", env["JAVA_TOOL_OPTIONS"])
        self.assertIn("JAVA_TOOL_OPTIONS", env["WSLENV"].split(":"))
        game = builder.run_capture_env(job, {"target": "game", "shots": [1]}, base={})
        self.assertNotIn("JAVA_TOOL_OPTIONS", game)
        # Without the human's folder the editor still gets its own, empty one.
        os.environ["SKATE_BUILDER_EDITOR_USER_DATA"] = ""
        empty = builder.prepare_run_user_data(Path(self.tmp.name) / "job2", {"target": "editor"})
        self.assertEqual([], list(empty.iterdir()))

    def test_a_run_editor_session_never_writes_the_humans_user_data(self):
        human = Path(self.tmp.name) / "appdata" / "Skate"
        human.mkdir(parents=True)
        (human / "editor.config").write_text("{}")
        os.environ["SKATE_BUILDER_EDITOR_USER_DATA"] = str(human)
        job_id = self.run_job("tooling", seconds=1, shots=[1])
        res, = self.run_all(job_id)
        self.assertEqual("passed", res["status"], res)
        env = self.calls("tooling")[0]["env"]
        own = self.spool / "jobs" / job_id / "userdata"
        self.assertEqual(f"-Dskate.userDataDir={own}", env["JAVA_TOOL_OPTIONS"])
        self.assertTrue((own / "editor.config").is_file())
        self.assertEqual(["editor.config"], sorted(p.name for p in human.iterdir()))

    def test_a_builder_without_the_launch_fields_refuses_a_run_with_them_but_not_a_plain_run(self):
        wt = self.worktree("tooling")
        (wt / "proj").mkdir()
        (wt / "proj" / "Demo.skateproject").write_text("{}")
        req = builder.build_request("run", wt, run={"target": "editor", "project": "proj", "play": True})
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))
        tlg89 = sorted(builder.REQUEST_FIELDS - {"run.project", "run.scene", "run.play"})
        self.assertIn("would drop run.play, run.project", builder.server_refusal({"fields": tlg89}, req))
        self.assertEqual("", builder.server_refusal({"fields": tlg89},
                                                   builder.build_request("run", wt, run={"target": "editor"})))

    # ---- run editor --script (TLG-132), run game --input (TLG-130)
    def script_file(self, wt, steps=3):
        f = wt / "docs" / "ui.jsonl"
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text("// a comment\n" + "".join('{"op":"wait","seconds":0}\n' for _ in range(steps)))
        return f

    def test_run_editor_script_is_a_checked_file_and_a_new_request_field(self):
        wt = self.worktree("tooling")
        f = self.script_file(wt)
        req = builder.build_request("run", wt, run={"target": "editor", "script": "docs/ui.jsonl"})
        self.assertEqual(str(f.resolve()), req["run"]["script"])
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))
        older = sorted(builder.REQUEST_FIELDS - {"run.script", "run.input"})
        self.assertIn("would drop run.script", builder.server_refusal({"fields": older}, req))
        self.assertNotEqual(builder.request_key(req),
                            builder.request_key(builder.build_request("run", wt, run={"target": "editor"})))
        (wt / "builds").mkdir()
        (wt / "builds" / "game.bin").write_bytes(b"SKATE")
        for spec in ({"script": "nope.jsonl"}, {"script": "docs"},
                     {"target": "game", "bin": "builds/game.bin", "script": "docs/ui.jsonl"}):
            with self.assertRaises(ValueError, msg=spec):
                builder.build_request("run", wt, run={"target": "editor", **spec})
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, run={"script": "docs/ui.jsonl"})

    def test_run_editor_script_plays_the_jobs_copy_and_reports_done(self):
        wt = self.worktree("tooling", ("window",))
        f = self.script_file(wt)
        job_id = builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "script": str(f), "seconds": 1}))
        f.write_text("changed after the request")  # the job plays the file as it was when the session started
        f.write_text("// a comment\n" + '{"op":"wait","seconds":0}\n' * 3)
        res, = self.run_all(job_id)
        self.assertEqual("passed", res["status"], res)
        copy = self.spool / "jobs" / job_id / "script.jsonl"
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(str(copy), env["SKATE_EDITOR_SCRIPT"])
        self.assertIn("SKATE_EDITOR_SCRIPT", env["WSLENV"].split(":"))
        self.assertEqual("done 3/3", res["window"]["script"]["status"])
        text = builder.format_result(res)
        self.assertIn("script: done 3/3\n", text)
        self.assertIn("  ok 3/3 step (2 frames)", text)
        self.assertIn("screenshot: ", text)

    def test_run_editor_script_returns_its_named_shots_after_the_timed_ones(self):
        wt = self.worktree("tooling", ("window",))
        f = wt / "ui.jsonl"
        f.write_text('{"op":"shot","name":"wizard"}\n{"op":"shot","name":"a-scene"}\n')
        res, = self.run_all(builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "script": str(f), "seconds": 1})))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(["shot-1s.png", "shot-wizard.png", "shot-a-scene.png"],
                         [Path(p).name for p in res["screenshots"]])

    def test_run_editor_script_that_fails_fails_the_job(self):
        wt = self.worktree("tooling", ("window",))
        f = self.script_file(wt, steps=4)
        os.environ["FAKE_SCRIPT"] = "fail"
        res, = self.run_all(builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "script": str(f), "seconds": 1})))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]), res)
        text = builder.format_result(res)
        self.assertIn("script: failed at 2/4; the job fails", text)
        self.assertIn("  FAIL 2/4 click x (line 3): not found", text)

    def test_run_editor_script_that_does_not_finish_fails_the_job(self):
        wt = self.worktree("tooling", ("window",))
        f = self.script_file(wt, steps=4)
        os.environ["FAKE_SCRIPT"] = "hang"
        res, = self.run_all(builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "script": str(f), "seconds": 1})))
        self.assertEqual("failed", res["status"], res)
        self.assertIn("script: did not finish", builder.format_result(res))

    def test_run_editor_script_that_fails_closes_the_window_early(self):
        wt = self.worktree("tooling", ("window",))
        f = self.script_file(wt, steps=4)
        self.setenv(FAKE_SCRIPT="fail", FAKE_RUN_HOLD_S="60", SKATE_BUILDER_RUN_FAILED_S="0.1")
        began = time.time()
        res, = self.run_all(builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "script": str(f), "seconds": 60})))
        self.assertLess(time.time() - began, 30)
        self.assertEqual(("failed", 1), (res["status"], res["exit"]), res)
        text = builder.format_result(res)
        self.assertIn("script: failed at 2/4; the job fails", text)
        self.assertNotIn("closed by itself", text)
        self.assertEqual(1, len(res["screenshots"]), "the app writes the shots still due as it closes")
        self.assertEqual(["session 1001 60 4242", "session 1001 0 4242"],
                         [c for c in self.host_calls() if c.startswith("session")])

    def editor_sources(self, wt):
        """This checkout's UiScript.kt and UiKeys.kt in the worktree [wt]."""
        import ui_script
        (wt / ui_script.SOURCES).mkdir(parents=True)
        for name in ("UiScript.kt", "UiKeys.kt"):
            shutil.copy(HERE.parents[1] / ui_script.SOURCES / name, wt / ui_script.SOURCES / name)
        return wt / ui_script.SOURCES

    def test_a_script_the_editor_cannot_play_is_refused_before_it_is_queued(self):
        self.start_server()
        wt = self.worktree("tooling", ["window"])
        sources = self.editor_sources(wt)
        f = wt / "ui.jsonl"
        f.write_text('// fine\n{"op":"key","keys":"Ctrl+Shift+F12"}\n{"op":"click","pth":"a"}\n{"op":"clik"}\n'
                     '{"op":"key","keys":"ctrl+f13"}\n{"op":"click","path":"a","mods":"cmd"}\n{"op":"shot","name":"a"}\n'
                     '{"op":"shot","name":"a"}\n{"op":"wait"\n{"op":"hover","x":5,"y":9}\n')
        r = self.cli("run", "editor", "--script", "ui.jsonl", "--seconds", "1")
        self.assertEqual(2, r.returncode, r.stdout)
        for line in ("line 3: unknown key 'pth' for 'click' (expected op, timeout, path,", "line 4: unknown op 'clik'",
                     "line 5: unknown key 'f13' in 'ctrl+f13' (a-z, 0-9, f1-f12, enter,", "line 6: unknown modifier 'cmd'",
                     "line 8: another shot is already named 'a'", "line 9: not valid JSON",
                     "line 10: missing 'path' for 'hover'"):
            self.assertIn("\n  " + line, r.stdout)
        self.assertNotIn("line 2", r.stdout)
        self.assertNotIn("submitted", r.stdout)
        self.assertEqual([], list((self.spool / "jobs").iterdir()))
        # The editor's own table decides: an operation it learns is taken without a change here
        kt = sources / "UiScript.kt"
        kt.write_text(kt.read_text().replace('"hover" to setOf(', '"clik" to setOf("pth"),\n            "hover" to setOf(', 1))
        f.write_text('{"op":"clik","pth":"a"}\n')
        r = self.cli("run", "editor", "--script", "ui.jsonl", "--seconds", "1")
        self.assertEqual(0, r.returncode, r.stdout)
        kt.write_text("rewritten\n")
        note, = builder.policy_notes("run", builder.build_request("run", wt, run={"target": "editor", "script": "ui.jsonl"}))
        self.assertIn("the UI script was not checked before queueing: UiScript.kt has no COMMON", note)

    def test_the_scripts_of_this_checkout_pass_the_check(self):
        import ui_script
        rules = ui_script.Rules(HERE.parents[1])
        scripts = [f for f in (HERE.parents[1] / "docs").rglob("*.jsonl") if re.match(r'(//.*\n|\s)*\{"op": ?"[a-z]+"[,}]', f.read_text())]
        self.assertGreater(len(scripts), 20)
        self.assertEqual({}, {f.name: p for f in scripts if (p := ui_script.problems(rules, f.read_text()))})

    def test_job_in_a_script_is_a_folder_on_the_windows_disk(self):
        root = Path(self.tmp.name) / "win"
        old = root / "20260101-000000-tooling-aaaa"
        (old / "Project").mkdir(parents=True)
        os.utime(old, (1000, 1000))
        self.setenv(SKATE_BUILDER_RUN_FILES=str(root))
        wt = self.worktree("tooling", ("window",))
        f = wt / "ui.jsonl"
        f.write_bytes('{"op":"type","text":"{job}/é"}\r\n{"op":"wait","seconds":0}'.encode())
        job_id = builder.submit(self.spool, builder.build_request(
            "run", wt, run={"target": "editor", "script": str(f), "seconds": 1}))
        res, = self.run_all(job_id)
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(f'{{"op":"type","text":"{root / job_id}/é"}}\r\n{{"op":"wait","seconds":0}}'.encode(),
                         (self.spool / "jobs" / job_id / "script.jsonl").read_bytes())
        self.assertEqual([job_id], [p.name for p in root.iterdir()], "folders older than a day go")
        self.assertIn(f"files of the script ({{job}}): {root / job_id}", builder.format_result(res))
        with unittest.mock.patch.dict(os.environ, SKATE_BUILDER_RUN_HOST=""), \
                unittest.mock.patch.object(builder, "windows_path", return_value="C:\\run\\x"):
            job = Path(self.tmp.name) / "job"
            builder.prepare_run_automation(job, {"script": str(f)})
        self.assertEqual("C:\\run\\x/é", json.loads((job / "script.jsonl").read_text().splitlines()[0])["text"])

    def test_script_report_reads_the_last_attempt_and_names_a_script_not_run(self):
        log = ("=== attempt 1: x\n[editor-script] done 2/2\n=== attempt 2: y\n"
               "INFO [editor-script] script not run: C:\\s.jsonl: line 2: unknown op 'clik'\n")
        self.assertEqual("not run: C:\\s.jsonl: line 2: unknown op 'clik'", builder.script_report(log)["status"])
        self.assertTrue(builder.script_report("no lines\n")["status"].startswith("no [editor-script] line"))
        many = "".join(f"[editor-script] ok {i}/200 x\n" for i in range(1, 201)) + "[editor-script] done 200/200\n"
        rep = builder.script_report(many)
        self.assertEqual(("done 200/200", builder.SCRIPT_LINES_MAX), (rep["status"], len(rep["lines"])))
        self.assertEqual("done 200/200", rep["lines"][-1])

    def test_client_sends_script_and_input(self):
        self.start_server()
        wt = self.worktree("tooling", ["window"])
        self.script_file(wt, steps=2)
        r = self.cli("run", "editor", "--script", "docs/ui.jsonl", "--seconds", "1")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("script: done 2/2", r.stdout)
        for args in (("run", "editor", "--script", "nope.jsonl"), ("run", "editor", "--input", "docs/ui.jsonl"),
                     ("run", "editor", "--project", "nope", "--input", "docs/ui.jsonl"),
                     ("test", "--script", "docs/ui.jsonl")):
            self.assertEqual(2, self.cli(*args).returncode, args)

    def test_run_game_input_writes_the_play_automation_file(self):
        wt = self.worktree("tooling", ("window Skate Game",))
        (wt / "builds").mkdir()
        (wt / "builds" / "game.bin").write_bytes(b"SKATE")
        (wt / "jump.jsonl").write_text('{"t": 0.5, "action": "Jump", "press": true}\n\n'
                                       '{"t": 0.7, "action": "Jump", "press": false}\n')
        job_id = builder.submit(self.spool, builder.build_request("run", wt, run={
            "target": "game", "bin": "builds/game.bin", "input": "jump.jsonl", "seconds": 2, "shots": [1]}))
        res, = self.run_all(job_id)
        self.assertEqual("passed", res["status"], res)
        job = self.spool / "jobs" / job_id
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(str(job / "automation.json"), env["SKATE_PLAY_AUTOMATION"])
        self.assertIn("SKATE_PLAY_AUTOMATION", env["WSLENV"].split(":"))
        self.assertNotIn("SKATE_EDITOR_SCRIPT", env)
        auto = json.loads((job / "automation.json").read_text())
        self.assertEqual({"version": 1, "seconds": 62, "window": "visible",
                          "input": [{"t": 0.5, "action": "Jump", "press": True},
                                    {"t": 0.7, "action": "Jump", "press": False}],
                          "logFile": str(job / "game-log.txt"), "frameTimesFile": str(job / "frame-times.txt")}, auto)
        self.assertIn("input: 2 events played from the first frame", builder.format_result(res))
        (wt / "array.json").write_text('[{"frame": 0, "action": "Steer", "value": -0.5}]')
        self.assertEqual(1, len(builder.read_timeline(wt / "array.json")))
        (wt / "bad.jsonl").write_text('{"t": 0, "action": "Jump", "tap": true}\nnot json\n')
        for name in ("bad.jsonl", "nope.jsonl"):
            with self.assertRaises(ValueError, msg=name):
                builder.build_request("run", wt, run={"target": "game", "bin": "builds/game.bin", "input": name})
        (wt / "empty.json").write_text("[]")
        with self.assertRaises(ValueError):
            builder.read_timeline(wt / "empty.json")

    # ---- run editor --input (TLG-135)
    def editor_input_files(self, wt):
        (wt / "proj").mkdir(parents=True, exist_ok=True)
        (wt / "proj" / "Demo.skateproject").write_text("{}")
        f = wt / "docs" / "jump.jsonl"
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text('{"t": 1.0, "action": "jump", "press": true}\n{"t": 1.2, "action": "jump", "press": false}\n')
        return f

    def test_run_editor_input_is_a_checked_file_and_its_own_request_field(self):
        wt = self.worktree("tooling")
        f = self.editor_input_files(wt)
        req = builder.build_request("run", wt, run={"target": "editor", "project": "proj", "play": True,
                                                    "input": "docs/jump.jsonl"})
        self.assertEqual(str(f.resolve()), req["run"]["editor_input"])
        self.assertNotIn("input", req["run"], "the game's key is left to run game")
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))
        tlg130 = sorted(builder.REQUEST_FIELDS - {"run.editor_input"})
        self.assertIn("would drop run.editor_input", builder.server_refusal({"fields": tlg130}, req))
        (wt / "bad.jsonl").write_text("not json\n")
        for spec in ({"input": "docs/jump.jsonl"},  # no --project: the editor plays it in the launch project only
                     {"project": "proj", "input": "nope.jsonl"}, {"project": "proj", "input": "bad.jsonl"}):
            with self.assertRaises(ValueError, msg=spec):
                builder.build_request("run", wt, run={"target": "editor", **spec})

    def test_run_editor_input_plays_the_jobs_copy_and_reports_playing(self):
        wt = self.worktree("tooling", ("window",))
        f = self.editor_input_files(wt)
        job_id = builder.submit(self.spool, builder.build_request("run", wt, run={
            "target": "editor", "project": "proj", "play": True, "input": "docs/jump.jsonl", "seconds": 2,
            "shots": [1.5]}))
        f.write_text("changed after the request")  # the job plays the file as it was when the session started
        f.write_text('{"t": 1.0, "action": "jump", "press": true}\n{"t": 1.2, "action": "jump", "press": false}\n')
        res, = self.run_all(job_id)
        self.assertEqual("passed", res["status"], res)
        copy = self.spool / "jobs" / job_id / "input.jsonl"
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(str(copy), env["SKATE_EDITOR_INPUT"])
        self.assertIn("SKATE_EDITOR_INPUT", env["WSLENV"].split(":"))
        self.assertNotIn("SKATE_PLAY_AUTOMATION", env)
        self.assertFalse((self.spool / "jobs" / job_id / "automation.json").exists())
        self.assertEqual("playing (2 events)", res["window"]["input_timeline"]["status"])
        text = builder.format_result(res)
        self.assertIn("input timeline: playing (2 events)\n", text)
        self.assertIn("  input timeline: 2 events from ", text)
        self.assertIn("screenshot: ", text)

    def test_run_editor_input_that_never_plays_fails_the_job(self):
        wt = self.worktree("tooling", ("window",))
        self.editor_input_files(wt)
        res, = self.run_all(builder.submit(self.spool, builder.build_request("run", wt, run={
            "target": "editor", "project": "proj", "input": "docs/jump.jsonl", "seconds": 1})))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]), res)
        self.assertIn("input timeline: read, but Play never started", builder.format_result(res))
        self.assertIn("; the job fails", builder.format_result(res))

    def test_input_timeline_report_reads_the_last_attempt(self):
        log = ("=== attempt 1: x\n[editor-launch] input timeline playing (2 events)\n=== attempt 2: y\n"
               "INFO [editor-launch] project: C:\\p\n"
               "ERROR [editor-launch] input timeline not played: Input timeline: line 1: bad\n")
        rep = builder.input_timeline_report(log)
        self.assertEqual("not played: Input timeline: line 1: bad", rep["status"])
        self.assertEqual(["input timeline not played: Input timeline: line 1: bad"], rep["lines"])
        self.assertTrue(builder.input_timeline_report("nothing\n")["status"].startswith("no [editor-launch] input"))
        warn = ("[editor-launch] input timeline: 1 events from j.jsonl, played when Play starts\n"
                "[editor-launch] input timeline playing (1 events)\n"
                "[editor-launch] the input timeline names actions this game does not define: fly\n")
        rep = builder.input_timeline_report(warn)
        self.assertEqual(("playing (1 events)", 3), (rep["status"], len(rep["lines"])))

    def test_run_session_captures_screenshots_and_a_video_then_closes_the_window(self):
        res, = self.run_all(self.run_job("tooling", seconds=3, shots=[1, 3], video=True))
        self.assertEqual(("passed", 0), (res["status"], res["exit"]), res)
        self.assertEqual(["shot-1s.png", "shot-3s.png"], [Path(p).name for p in res["screenshots"]])
        self.assertTrue(all(Path(p).read_bytes().startswith(b"\x89PNG") for p in res["screenshots"]))
        avi = Path(res["video"]).read_bytes()
        self.assertEqual((b"RIFF", b"AVI "), (avi[:4], avi[8:12]))
        self.assertIn(b"MJPG", avi)
        self.assertFalse((self.spool / "jobs" / res["id"] / "frames").exists(), "frames are packed into the video")
        self.assertEqual(("Skate Editor", "wm_close", "editor", 4),
                         (res["window"]["title"], res["window"]["closed"], res["window"]["target"],
                          res["window"]["frames"]))
        self.assertEqual(["list", "list", "session 1001 3 4242"], self.host_calls()[:2] + [self.host_calls()[-1]])
        call = self.calls("tooling")[0]
        self.assertEqual([":run"], [a for a in call["args"] if a.startswith(":")])
        # REN-103: the app captures itself; the variables reach Windows through WSLENV.
        self.assertEqual((str(self.spool / "jobs" / res["id"]), "1,3", "8"),
                         (call["env"]["SKATE_RUN_CAPTURE_DIR"], call["env"]["SKATE_RUN_CAPTURE_SHOTS"],
                          call["env"]["SKATE_RUN_CAPTURE_FPS"]))
        self.assertTrue({"SKATE_RUN_CAPTURE_DIR", "SKATE_RUN_CAPTURE_SHOTS", "SKATE_RUN_CAPTURE_FPS"}
                        <= set(call["env"]["WSLENV"].split(":")), call["env"]["WSLENV"])
        self.assertEqual((320, 200, [], []), (res["window"]["width"], res["window"]["height"], res["window"]["missing"],
                                              res["black_screenshots"]))

    def test_run_without_video_keeps_only_the_screenshot_at_the_end(self):
        res, = self.run_all(self.run_job("tooling", seconds=2))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(["shot-2s.png"], [Path(p).name for p in res["screenshots"]])
        self.assertNotIn("video", res)
        self.assertEqual("session 1001 2 4242", self.host_calls()[-1])
        env = self.calls("tooling")[0]["env"]
        self.assertEqual(("2", "0"), (env["SKATE_RUN_CAPTURE_SHOTS"], env["SKATE_RUN_CAPTURE_FPS"]))

    def test_png_is_black_reads_every_filter_and_alpha_and_finds_one_lit_pixel(self):
        w = 7
        opaque, clear = b"\0\0\0\xff" * w, bytes(4 * w)
        for filters in ((0,), (1,), (2,), (3,), (4,), (4, 1, 3, 2, 0)):
            self.assertTrue(builder.png_is_black(png_bytes([opaque] * 5, w, filters=filters)), filters)
            self.assertTrue(builder.png_is_black(png_bytes([clear, opaque, clear], w, filters=filters)), filters)
            self.assertTrue(builder.png_is_black(png_bytes([bytes(3 * w)] * 4, w, color=2, filters=filters)), filters)
            lit = bytearray(opaque)
            lit[-2] = 1  # the last pixel's blue
            self.assertFalse(builder.png_is_black(png_bytes([opaque] * 4 + [bytes(lit)], w, filters=filters)), filters)
            grey = b"\x10\x10\x10\xff" * w  # a dark but rendered frame
            self.assertFalse(builder.png_is_black(png_bytes([grey] * 3, w, filters=filters)), filters)
        for bad in (b"\x89PNG fake", b"GIF89a", png_bytes([b"\0" * 9], 3, color=2)[:40]):
            self.assertIsNone(builder.png_is_black(bad))
        grey_png = png_bytes([b"\0" * 9], 3, color=2).replace(b"IHDR" + (3).to_bytes(4, "big") + (1).to_bytes(4, "big")
                                                               + b"\x08\x02", b"IHDR" + (3).to_bytes(4, "big")
                                                               + (1).to_bytes(4, "big") + b"\x08\x00")
        self.assertIsNone(builder.png_is_black(grey_png), "a greyscale PNG is not judged")

    def test_run_whose_every_screenshot_is_black_fails_and_says_so(self):
        os.environ["FAKE_BLACK_PNG"] = png_bytes([b"\0\0\0\xff" * 4] * 2, 4).hex()
        os.environ["FAKE_RUN_BLACK"] = "all"
        res, = self.run_all(self.run_job("tooling", seconds=3, shots=[1, 3]))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]), res)
        self.assertEqual(["shot-1s.png", "shot-3s.png"], [Path(p).name for p in res["black_screenshots"]])
        text = builder.format_result(res)
        self.assertEqual(2, text.count("(ALL BLACK)"), text)
        self.assertIn("every screenshot is all black", text)
        self.assertIn("the job fails", text)

    def test_run_with_one_black_screenshot_passes_with_a_warning(self):
        os.environ["FAKE_BLACK_PNG"] = png_bytes([b"\0\0\0\xff" * 4] * 2, 4).hex()
        os.environ["FAKE_RUN_BLACK"] = "first"
        res, = self.run_all(self.run_job("tooling", seconds=3, shots=[0, 3]))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(["shot-0s.png"], [Path(p).name for p in res["black_screenshots"]])
        text = builder.format_result(res)
        self.assertIn("1 screenshot(s) are all black", text)
        self.assertNotIn("the job fails", text)

    def test_run_whose_app_writes_no_screenshot_fails_and_names_the_missing_times(self):
        os.environ["FAKE_RUN_NO_SHOTS"] = "1"
        res, = self.run_all(self.run_job("tooling", seconds=3, shots=[1, 2.5]))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]), res)
        self.assertEqual(([], [1, 2.5]), (res["screenshots"], res["window"]["missing"]))
        self.assertIn("the app wrote no screenshot at 1, 2.5 s", builder.format_result(res))

    def test_capture_env_uses_bare_wslenv_names_and_keeps_shared_ones(self):
        env = builder.run_capture_env(Path("/x/job"), {"shots": [0.5, 2, 10], "video": False},
                                      base={"WSLENV": "CI:SKATE_RUN_CAPTURE_FPS/u"})
        self.assertEqual(("/x/job", "0.5,2,10", "0"), (env["SKATE_RUN_CAPTURE_DIR"], env["SKATE_RUN_CAPTURE_SHOTS"],
                                                      env["SKATE_RUN_CAPTURE_FPS"]))
        self.assertEqual("CI:SKATE_RUN_CAPTURE_DIR:SKATE_RUN_CAPTURE_FPS:SKATE_RUN_CAPTURE_SHOTS", env["WSLENV"])

    def test_jpeg_size_reads_the_frame_header_after_other_segments(self):
        sof = bytes.fromhex("ffc2001108") + (480).to_bytes(2, "big") + (640).to_bytes(2, "big") + bytes(12)
        self.assertEqual((640, 480), builder.jpeg_size(bytes.fromhex("ffd8ffe00004abcdffdb0003ff") + sof))
        self.assertIsNone(builder.jpeg_size(b"\xff\xd8\xff\xd9"))
        self.assertIsNone(builder.jpeg_size(b"not a jpeg"))

    def test_app_that_never_opens_its_window_fails_with_the_compile_errors(self):
        res, = self.run_all(self.run_job("tooling", plan=["compile-error"]))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]))
        self.assertIn("e: file:///C:/x/Foo.kt:3:5 Unresolved reference: bar", res["compile_errors"])
        self.assertIn("no window: the app exited with code 1", builder.format_result(res))
        self.assertEqual([], [c for c in self.host_calls() if c.startswith("session")])

    def test_window_that_closes_before_the_session_ends_is_a_failure(self):
        os.environ["FAKE_RUN_GONE"] = "1.5"
        res, = self.run_all(self.run_job("tooling", seconds=5))
        self.assertEqual("failed", res["status"])
        self.assertIn("closed by itself after 1.5 s", builder.format_result(res))

    def test_window_helper_failure_is_a_host_failure_not_the_agents(self):
        os.environ["FAKE_RUN_HOST_BROKEN"] = "1"
        res, = self.run_all(self.run_job("tooling"))
        self.assertEqual(("infra_failed", ["run_host_failed", "run_host_failed"]), (res["status"], res["infra"]))
        self.assertEqual([], self.calls("tooling"), "the app never started")

    OTHER_SESSIONS = {
        "windows": [{"hwnd": 7, "pid": 70, "title": "MarbleRun"}, {"hwnd": 8, "pid": 80, "title": "CrashBang"}],
        "processes": [{"pid": 70, "parent": 300, "started": 40, "job": ""},
                      {"pid": 80, "parent": 300, "started": 60, "job": "20261222-172402-gameplay-499a"},
                      {"pid": 300, "parent": 1, "started": 10, "job": ""}]}

    def test_run_follows_only_the_window_of_its_own_app_beside_other_sessions(self):
        self.setenv(FAKE_OTHER_SESSIONS=json.dumps(self.OTHER_SESSIONS))
        for name in ("tooling", "render"):
            res, = self.run_all(self.run_job(name, plan=["window My Game"], seconds=3))
            self.assertEqual(("passed", "My Game", 4242),
                             (res["status"], res["window"]["title"], res["window"]["pid"]), res)
        used = [c for c in self.host_calls() if c != "list"]
        self.assertEqual(["session 1001 3 4242"] * 2, used, "no other window was timed, closed or stopped")

    def test_run_that_opens_no_window_does_not_take_another_sessions(self):
        self.setenv(FAKE_OTHER_SESSIONS=json.dumps(self.OTHER_SESSIONS), SKATE_BUILDER_RUN_STARTUP_S="4",
                    SKATE_BUILDER_RUN_EXIT_S="0.1")
        res, = self.run_all(self.run_job("tooling", plan=["sleep 60"]))
        self.assertEqual("failed", res["status"])
        self.assertIn("no window within", builder.format_result(res))
        self.assertEqual({"list"}, set(self.host_calls()))

    def test_a_jobs_processes_are_the_marked_app_and_what_it_started(self):
        def proc(pid, parent, started, job=""):
            return {"pid": pid, "parent": parent, "started": started, "job": job}
        listed = [proc(300, 1, 1), proc(10, 300, 5, "mine"), proc(11, 10, 6), proc(12, 11, 7), proc(20, 300, 5, "theirs"),
                  proc(21, 20, 6), proc(30, 10, 2), proc(40, 41, 8), proc(41, 40, 8), proc(50, 999, 9)]
        self.assertEqual({10, 11, 12}, builder.job_processes(listed, "mine"), "pid 30 is older than pid 10")
        self.assertEqual(set(), builder.job_processes(listed, "gone"))

    def test_cancelled_run_stops_the_app_it_opened(self):
        self.setenv(FAKE_OTHER_SESSIONS=json.dumps(self.OTHER_SESSIONS), FAKE_RUN_HOLD_S="120")
        os.environ["SKATE_BUILDER_RUN_STARTUP_S"] = "120"
        job = self.run_job("tooling", seconds=60)
        self.run_until(lambda: (self.spool / "jobs" / job / "app.json").exists())
        (self.spool / "cancel" / job).touch()
        res, = self.run_all(job)
        self.assertEqual("cancelled", res["status"])
        self.assertIn("kill 4242", self.host_calls())

    def test_one_window_session_at_a_time_never_beside_the_gpu_or_device_lanes(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        ids = [self.run_job("a", plan=["sleep 0.4"]), self.run_job("b", plan=["sleep 0.4"]),
               self.submit("render", "gpu", plan=["sleep 0.4"]), self.android("android", "device", plan=["sleep 0.4"], tests=["a.B"]),
               self.submit("c", plan=["hold"])]  # a.B: a full device run would run alone (TLG-144)
        self.run_all(*ids[:-1])
        self.release()
        self.run_all(ids[-1])
        self.assertEqual(1, self.max_overlap(self.calls("a") + self.calls("b") + self.calls("render")
                                             + self.calls("android")))
        self.assertEqual(2, self.max_overlap(self.calls("a") + self.calls("b") + self.calls("c")))

    def test_mjpeg_avi_holds_every_frame_with_its_index(self):
        import struct
        path = Path(self.tmp.name) / "v.avi"
        frames = [(b"\xff\xd8" + bytes([i]) * (i + 1) + b"\xff\xd9", 64, 48) for i in range(3)]
        builder.write_mjpeg_avi(path, frames, 7.6)
        data = path.read_bytes()
        self.assertEqual(len(data) - 8, struct.unpack("<I", data[4:8])[0])
        avih = data.index(b"avih") + 8
        usec, _, _, flags, total = struct.unpack("<5I", data[avih:avih + 20])
        self.assertEqual((125000, 0x10, 3), (usec, flags, total))
        self.assertEqual((64, 48), struct.unpack("<2I", data[avih + 32:avih + 40]))
        movi = data.index(b"movi")
        idx = data.index(b"idx1") + 8
        for i, (jpeg, _, _) in enumerate(frames):
            ckid, kflags, off, size = struct.unpack("<4sIII", data[idx + 16 * i: idx + 16 * i + 16])
            self.assertEqual((b"00dc", 0x10, len(jpeg)), (ckid, kflags, size))
            self.assertEqual(jpeg, data[movi + off + 8: movi + off + 8 + size])

    # ---- dist (TLG-109)
    def dist_job(self, name, plan=("install",)):
        return builder.submit(self.spool, builder.build_request("dist", self.worktree(name, plan)))

    def test_dist_runs_install_dist_and_game_jar_on_the_unit_lane_and_takes_no_options(self):
        wt = self.worktree("tooling")
        req = builder.build_request("dist", wt)
        self.assertEqual(("unit", [":installDist", ":gameJar"], True), (req["lane"], req["tasks"], req["dist"]))
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))
        self.assertNotIn("--tests", builder.gradle_args({**req, "id": "x"}, {}))
        compile_ = builder.build_request("compile", wt)
        self.assertNotEqual(builder.request_key(req), builder.request_key(compile_))
        for kw in ({"module": "tools:cli"}, {"tests": ["a.*"]}, {"rerun": True}, {"rhi": "vulkan"}, {"ci": True},
                   {"profile": True}, {"serial": "x"}, {"baseline": True}):
            with self.assertRaises(ValueError, msg=str(kw)):
                builder.build_request("dist", wt, **kw)

    def test_a_builder_without_dist_refuses_it_before_queueing(self):
        req = builder.build_request("dist", self.worktree("tooling"))
        older = sorted(builder.REQUEST_FIELDS - {"dist"})
        self.assertIn("would drop dist", builder.server_refusal({"fields": older}, req))

    def test_dist_installs_into_its_worktrees_folder_with_the_game_jar_and_lists_the_kit(self):
        res, = self.run_all(self.dist_job("tooling"))
        self.assertEqual(("passed", 0), (res["status"], res["exit"]), builder.format_result(res))
        dest = Path(self.env["SKATE_BUILDER_DIST"]) / "tooling"
        dist = res["dist"]
        self.assertEqual(str(dest), dist["dir"])
        self.assertTrue((dest / "bin" / "skate").is_file() and (dest / "bin" / "skate-mcp").is_file())
        self.assertTrue((dest / "lib" / "skate-game.jar").is_file(), "an installed CLI exports with the game jar")
        self.assertFalse((self.trees / "tooling" / "build/install/skate").exists(), "the install is moved, not copied")
        self.assertEqual(("skate v0.46", True), (dist["version"], dist["starts"]))
        self.assertEqual(["AGENTS.md", "skills/scene/SKILL.md"], dist["kit"], "only the engine's jars, no folders")
        self.assertEqual(str(dest / "bin" / "skate"), dist["skate_wsl"])
        self.assertTrue(dist["skate"].endswith("skate.bat") and dist["skate_mcp"].endswith("skate-mcp.bat"), dist)
        self.assertEqual(dist, builder.read_json(dest / "dist.json"), "the install says what it was built from")
        text = builder.format_result(res)
        for line in (f"skate: {dist['skate']}", f"skate-mcp: {dist['skate_mcp']}", "skate --version: skate v0.46",
                     "AI kit (2 files", "  skills/scene/SKILL.md"):
            self.assertIn(line, text)
        self.assertEqual([":installDist", ":gameJar"], [a for a in self.calls("tooling")[0]["args"] if a.startswith(":")])

    def test_dist_replaces_the_last_install_and_each_worktree_has_its_own(self):
        self.run_all(self.dist_job("tooling", ["install v1"]))
        dest = Path(self.env["SKATE_BUILDER_DIST"]) / "tooling"
        (dest / "stale.txt").write_text("from the last run")
        res, other = self.run_all(self.dist_job("tooling", ["install v2"]), self.dist_job("render", ["install v3"]))
        self.assertEqual(("passed", "skate v2"), (res["status"], res["dist"]["version"]))
        self.assertFalse((dest / "stale.txt").exists(), "each run replaces the folder")
        self.assertEqual([], [p.name for p in dest.parent.iterdir() if p.name.startswith(".")], "no staging left")
        self.assertEqual((str(dest.parent / "render"), "skate v3"), (other["dist"]["dir"], other["dist"]["version"]))

    def test_dist_on_a_cli_without_version_passes_with_a_warning(self):
        os.environ["FAKE_SKATE"] = "no-version"
        res, = self.run_all(self.dist_job("tooling"))
        self.assertEqual(("passed", "", True), (res["status"], res["dist"]["version"], res["dist"]["starts"]))
        self.assertIn("this CLI has no 'skate --version'", builder.format_result(res))

    def test_dist_whose_skate_does_not_start_fails(self):
        os.environ["FAKE_SKATE"] = "broken"
        res, = self.run_all(self.dist_job("tooling"))
        self.assertEqual(("failed", 1, False), (res["status"], res["exit"], res["dist"]["starts"]))
        self.assertIn("the installed skate did not start: skate help failed (3)", builder.format_result(res))

    def test_dist_never_runs_a_bin_skate_that_is_not_the_cli(self):
        os.environ["FAKE_SKATE"] = "editor"
        res, = self.run_all(self.dist_job("tooling"))
        self.assertEqual(("failed", False), (res["status"], res["dist"]["starts"]))
        self.assertIn("bin/skate does not start the CLI", builder.format_result(res))

    def test_skate_that_hangs_is_stopped_with_its_windows_jvm(self):
        os.environ["FAKE_SKATE"] = "hangs"
        os.environ["SKATE_BUILDER_DIST_SMOKE_S"] = "0.5"
        self.addCleanup(os.environ.pop, "SKATE_BUILDER_DIST_SMOKE_S", None)
        res, = self.run_all(self.dist_job("tooling"))
        self.assertEqual(("failed", False), (res["status"], res["dist"]["starts"]))
        self.assertIn("no answer within 0.5 s", res["dist"]["start_error"])
        dest = str(Path(self.env["SKATE_BUILDER_DIST"]) / "tooling")
        self.assertEqual([dest, dest], self.kills.read_text().splitlines(), "--version and help, each stopped")

    def test_failed_build_keeps_the_last_install(self):
        self.run_all(self.dist_job("tooling"))
        dest = Path(self.env["SKATE_BUILDER_DIST"]) / "tooling"
        res, = self.run_all(self.dist_job("tooling", ["compile-error"]))
        self.assertEqual("failed", res["status"])
        self.assertNotIn("dist", res)
        self.assertTrue((dest / "bin" / "skate").is_file())

    def test_install_held_open_stays_as_it_was_and_the_job_says_why(self):
        wt = self.worktree("tooling")
        dest = Path(self.tmp.name) / "dist" / "tooling"
        (dest / "bin").mkdir(parents=True)
        (dest / "bin" / "skate").write_text("old")
        for d in ("bin", "lib"):
            (wt / "build/install/skate" / d).mkdir(parents=True, exist_ok=True)
        real = os.rename

        def rename(a, b):
            if Path(a) == dest:
                raise PermissionError(13, "Permission denied")
            return real(a, b)
        with unittest.mock.patch.object(builder.os, "rename", side_effect=rename):
            with self.assertRaises(OSError) as e:
                builder.install_dist(wt, dest)
        self.assertIn("skate-mcp started from it may still run", str(e.exception))
        self.assertEqual("old", (dest / "bin" / "skate").read_text())
        self.assertEqual(["tooling"], [p.name for p in dest.parent.iterdir()], "the new copy is removed")
        report = Path(self.tmp.name) / "job"
        report.mkdir()
        with unittest.mock.patch.object(builder, "install_dist", side_effect=OSError("held open")):
            self.assertEqual(1, builder.dist_install(report, ["true"], wt, say=lambda m: None))
        self.assertIn("held open", builder.format_dist(builder.read_json(report / "dist.json"))[0])

    def test_dist_names_the_program_that_runs_from_the_install_and_does_not_build(self):
        # TLG-199: it used to build for minutes and then fail on the folder, without saying who held it
        wt = self.worktree("tooling")
        report, built = Path(self.tmp.name) / "job", Path(self.tmp.name) / "built"
        report.mkdir()
        holder = {"pid": 57600, "started": "2026-12-30 16:41:22",
                  "command": '"C:\\jdk\\bin\\java.exe"   -classpath "C:\\d\\a b.jar;C:\\d\\c.jar" com.pafoid.skate.cli.SkateCliKt test .'}
        with unittest.mock.patch.object(builder, "install_holders", return_value=[holder]):
            self.assertEqual(1, builder.dist_install(report, ["touch", str(built)], wt, say=lambda m: None))
        self.assertFalse(built.exists(), "it looks before it builds")
        text = builder.format_dist(builder.read_json(report / "dist.json"))[0]
        self.assertIn('PID 57600, started 2026-12-30 16:41:22: "C:\\jdk\\bin\\java.exe" com.pafoid.skate.cli.SkateCliKt test .', text)

    def test_dist_root_is_the_override_else_local_app_data_else_the_spool(self):
        self.assertEqual(Path(self.tmp.name) / "dist" / "my_wt", builder.dist_dir(Path("/x/my wt")))
        os.environ.pop("SKATE_BUILDER_DIST")
        with unittest.mock.patch.object(builder, "local_app_data", return_value="C:\\Users\\me\\AppData\\Local"), \
                unittest.mock.patch.object(builder, "wsl_path", side_effect=lambda w: "/mnt/c/" + w[3:].replace("\\", "/")):
            self.assertEqual(Path("/mnt/c/Users/me/AppData/Local/skate-builder/dist"), builder.dist_root())
        with unittest.mock.patch.object(builder, "local_app_data", return_value=""):
            self.assertEqual(self.spool / "dist", builder.dist_root())

    def test_installed_launchers_run_through_cmd_unless_a_shell_is_set(self):
        self.assertEqual(["bash", "/d/bin/skate"], builder.dist_launcher(Path("/d"), "skate"))
        os.environ.pop("SKATE_BUILDER_DIST_SHELL")
        with unittest.mock.patch.object(builder, "windows_path", side_effect=lambda p: "W:" + p):
            self.assertEqual(["cmd.exe", "/c", "W:/d/bin/skate.bat"], builder.dist_launcher(Path("/d"), "skate"))

    def test_client_runs_dist_and_refuses_its_options(self):
        for args in (("dist", "--module", "tools:cli"), ("dist", "editor"), ("dist", "--rerun")):
            self.assertEqual(2, self.cli(*args).returncode, args)
        self.start_server()
        self.worktree("tooling", ["install"])
        r = self.cli("dist")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("skate --version: skate v0.46", r.stdout)
        self.assertIn("skate-mcp: ", r.stdout)

    # ---- project (TLG-193)
    def test_a_project_of_the_worktrees_build_opens_in_its_run_editor(self):
        self.start_server()
        wt = self.worktree("tooling", ["install"])
        r = self.cli("project", "skate-game")
        self.assertEqual(0, r.returncode, r.stdout)
        folder = wt / "build/projects/skate-game"
        self.assertIn(f"project: {folder}/skate-game.skateproject\n", r.stdout)
        launcher = Path(self.env["SKATE_BUILDER_DIST"]) / "tooling/bin/skate"
        self.assertEqual(str(launcher), (folder / "skate-game.skateproject").read_text().strip(), "this worktree's install")
        self.worktree("tooling", ["window"])
        r = self.cli("run", "editor", "--project", "build/projects/skate-game", "--seconds", "1")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual(str(folder / "skate-game.skateproject"), self.calls("tooling")[-1]["env"]["SKATE_EDITOR_PROJECT"])
        for args, why in ((("skate-game",), "exists already"), ((), "takes a template"), (("a b",), "bad template"),
                          (("skate-game", "C:\\x"), "is a Windows path"), (("skate-game", "build/a b"), "bad project folder")):
            r = self.cli("project", *args)
            self.assertEqual(2, r.returncode, r.stdout)
            self.assertIn(why, r.stdout)
        r = self.cli("run", "editor", "--project", "C:\\x\\X.skateproject")
        self.assertIn("is a Windows path: give the WSL path", r.stdout)

    def test_a_project_skate_does_not_create_fails_the_job(self):
        wt = self.worktree("tooling", ["install"])
        req = builder.build_request("project", wt, create={"template": "nope", "dir": "p/Mine"})
        self.assertNotEqual(builder.request_key(req), builder.request_key(builder.build_request("dist", wt)))
        self.assertIn("would drop create", builder.server_refusal({"fields": sorted(builder.REQUEST_FIELDS - {"create"})}, req))
        res, = self.run_all(builder.submit(self.spool, req))
        self.assertEqual("failed", res["status"])
        self.assertIn("project: skate create failed (1): skate: Unknown template; the job fails", builder.format_result(res))

    # ---- Android lane (AND-1)
    def android(self, name, sub, plan=(), **kw):
        wt = self.worktree(name, plan)
        return builder.submit(self.spool, builder.build_request("android", wt, android=sub, **kw))

    def adb_calls(self):
        p = self.fake_dir / "adb" / "calls.txt"
        return p.read_text().splitlines() if p.exists() else []

    def emulator_starts(self):
        p = self.fake_dir / "adb" / "emulator.txt"
        return p.read_text().splitlines() if p.exists() else []

    def test_android_commands_map_to_the_android_module_on_their_lanes(self):
        wt = self.worktree("android")
        req = lambda sub, **kw: builder.build_request("android", wt, android=sub, **kw)
        self.assertEqual(("android", [":android:testDebugUnitTest"]), (req("test")["lane"], req("test")["tasks"]))
        self.assertEqual("android", req("compile")["lane"])
        self.assertIn(":android:compileDebugAndroidTestKotlin", req("compile")["tasks"])
        self.assertEqual(("apk", [":android:assembleDebug"]), (req("assemble")["lane"], req("assemble")["tasks"]))
        self.assertEqual(("apk", [":android:playerTemplate"]), (req("template")["lane"], req("template")["tasks"]))
        self.assertEqual(("device", [":android:connectedDebugAndroidTest"]), (req("device")["lane"], req("device")["tasks"]))
        for bad in (dict(android="installDebug"), dict(android=""), dict(android="test", module="tools:cli"),
                    dict(android="assemble", tests=["a.B"]), dict(android="device", tests=["a.*"]),
                    dict(android="test", rhi="vulkan"), dict(android="device", ci=True)):
            with self.assertRaises(ValueError, msg=str(bad)):
                builder.build_request("android", wt, **bad)

    def test_android_jobs_include_the_module_and_device_filters_go_to_the_runner(self):
        wt = self.worktree("android")
        unit = builder.gradle_args(builder.build_request("android", wt, android="test", tests=["a.B"], rerun=True), {})
        self.assertIn("-Pskate.android=true", unit)
        self.assertEqual([":android:testDebugUnitTest", "--tests", "a.B", "--rerun"], unit[-4:])
        dev = builder.gradle_args(builder.build_request("android", wt, android="device", tests=["a.B", "a.C#m"]), {})
        self.assertEqual([":android:connectedDebugAndroidTest",
                          "-Pandroid.testInstrumentationRunnerArguments.class=a.B,a.C#m"], dev[-2:])
        self.assertNotIn("--tests", dev)
        self.assertNotIn("-Pskate.android=true", builder.gradle_args(builder.build_request("test", wt), {}))

    def test_android_job_gets_android_home_through_wslenv_and_counts_the_modules_junit_xml(self):
        res, = self.run_all(self.android("android", "test", plan=["android-xml unit"]))
        self.assertEqual("passed", res["status"])
        env = self.calls("android")[0]["env"]
        self.assertEqual("C:\\Sdk", env["ANDROID_HOME"])
        self.assertIn("ANDROID_HOME", env["WSLENV"].split(":"))
        self.assertEqual(1, res["totals"]["tests"])
        self.assertNotIn("ANDROID_HOME", builder.android_env({"lane": "unit", "env": {}}, sdk=lambda: "C:\\Sdk"))

    def test_lint_module_android_runs_detekt_on_the_android_lane_with_the_module_and_the_sdk(self):
        # TLG-111: --module android lints :android only; the android lane includes it and gives the job ANDROID_HOME.
        wt = self.worktree("android")
        req = builder.build_request("lint", wt, module="android")
        self.assertEqual(("android", [":android:detekt"]), (req["lane"], req["tasks"]))
        self.assertNotIn("task_tests", req)
        self.assertEqual([":android:detektBaseline"],
                         builder.build_request("lint", wt, module="android", baseline=True)["tasks"])
        args = builder.gradle_args(req, {})
        self.assertIn("-Pskate.android=true", args)
        self.assertIn("--continue", args)
        self.assertEqual(":android:detekt", args[-1])
        self.assertEqual([":android:clean", ":android:detekt"], builder.gradle_args(req, {"clean_first": True})[-2:])
        # Plain lint still leaves :android out: no android lane, no -Pskate.android, so Gradle does not include it.
        plain = builder.build_request("lint", wt)
        self.assertEqual(("unit", ["detekt"]), (plain["lane"], plain["tasks"]))
        self.assertNotIn("-Pskate.android=true", builder.gradle_args(plain, {}))
        for verb in ("test", "gpu", "compile", "clean"):
            with self.assertRaisesRegex(ValueError, "lint only", msg=verb):
                builder.build_request(verb, wt, module="android")
        for kw in ({"tests": ["a.*"]}, {"rerun": True}, {"rhi": "gl"}, {"ci": True}, {"profile": True}):
            with self.assertRaises(ValueError, msg=str(kw)):
                builder.build_request("lint", wt, module="android", **kw)
        with self.assertRaisesRegex(ValueError, "android \\(lint only\\)"):
            builder.build_request("lint", wt, module="nope")
        res, = self.run_all(builder.submit(self.spool, req))
        self.assertEqual("passed", res["status"])
        call, = self.calls("android")
        self.assertEqual("C:\\Sdk", call["env"]["ANDROID_HOME"])
        self.assertEqual(":android:detekt", call["args"][-1])

    def test_lint_module_android_failure_lists_the_findings(self):
        res, = self.run_all(self.submit("android", "lint", plan=["lint-fail"], module="android"))
        self.assertEqual(("failed", 1, 3), (res["status"], res["exit"], res["lint_count"]))

    def test_android_job_without_an_sdk_is_a_host_failure(self):
        self.assertEqual({}, builder.android_env({"lane": "apk", "env": {}}, sdk=lambda: ""))
        orig, builder.android_sdk = builder.android_sdk, lambda: ""
        try:
            res, = self.run_all(self.android("android", "assemble", plan=["apk"]))
        finally:
            builder.android_sdk = orig
        self.assertEqual(("infra_failed", 70), (res["status"], res["exit"]))
        self.assertIn("no Android SDK", res["note"])
        self.assertEqual([], self.calls("android"))

    def test_assemble_reports_the_fresh_apk(self):
        res, = self.run_all(self.android("android", "assemble", plan=["apk"]))
        self.assertEqual("passed", res["status"])
        self.assertEqual(1, len(res["apks"]))
        self.assertTrue(res["apks"][0].endswith("android/build/outputs/apk/debug/android-debug.apk"))
        self.assertIn("apk: ", builder.format_result(res))

    def test_template_reports_the_release_apk_and_the_export_template(self):
        res, = self.run_all(self.android("android", "template", plan=["template"]))
        self.assertEqual("passed", res["status"])
        self.assertEqual(2, len(res["apks"]))
        self.assertTrue(res["apks"][0].endswith("android/build/outputs/apk/release/android-release-unsigned.apk"))
        self.assertTrue(res["apks"][1].endswith("build/libs/skate-player.apk"))

    def test_device_boots_the_emulator_reports_gles_runs_the_connected_tests_and_keeps_logcat_and_a_screenshot(self):
        res, = self.run_all(self.android("android", "device", plan=["android-xml connected"], tests=["a.GlTest"]))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(1, len(self.emulator_starts()))
        self.assertEqual("Medium_Phone_API_37.0", self.emulator_starts()[0])
        dev = res["device"]
        self.assertEqual(("emulator-5554", "37", "x86_64", "3.2", "3.2", "3.2", True),
                         (dev["serial"], dev["sdk"], dev["abi"], dev["gles"], dev["gles_prop"], dev["gles_driver"],
                          dev["booted"]))
        call = self.calls("android")[0]
        self.assertEqual("emulator-5554", call["env"]["ANDROID_SERIAL"])
        self.assertIn("ANDROID_SERIAL", call["env"]["WSLENV"].split(":"))
        self.assertIn("-Pandroid.testInstrumentationRunnerArguments.class=a.GlTest", call["args"])
        self.assertEqual(1, res["totals"]["tests"])
        self.assertTrue(Path(res["logcat"]).read_text().startswith("I SkateGles"))
        self.assertTrue(Path(res["screenshot"]).read_bytes().startswith(b"\x89PNG"))
        self.assertIn("-s emulator-5554 logcat -c", self.adb_calls())
        text = builder.format_result(res)
        self.assertIn("android device: emulator-5554 (sdk_gphone64_x86_64), API 37, x86_64, GL ES 3.2 (Google (Google Inc.)", text)
        self.assertIn("booted by this job", text)
        self.assertIn("screenshot: ", text)

    def test_device_uses_the_emulator_by_default_even_with_a_phone_connected(self):
        os.environ["FAKE_PHONES"] = "FAKEPHONE00001"
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(1, len(self.emulator_starts()))
        self.assertEqual(("emulator-5554", "emulator"), (res["device"]["serial"], res["device"]["kind"]))
        self.assertEqual("emulator-5554", self.calls("android")[0]["env"]["ANDROID_SERIAL"])

    def test_device_serial_picks_a_connected_phone(self):
        os.environ["FAKE_PHONES"] = "FAKEPHONE00001"
        res, = self.run_all(self.android("android", "device", plan=["android-xml connected"], serial="FAKEPHONE00001"))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual([], self.emulator_starts(), "no emulator boot for a phone run")
        dev = res["device"]
        self.assertEqual(("FAKEPHONE00001", "phone", "Pixel 8 Pro", False), (dev["serial"], dev["kind"], dev["model"],
                                                                         dev["booted"]))
        self.assertNotIn("avd", dev)
        self.assertEqual("FAKEPHONE00001", self.calls("android")[0]["env"]["ANDROID_SERIAL"])
        self.assertIn("-s FAKEPHONE00001 logcat -c", self.adb_calls())
        self.assertIn("android device: FAKEPHONE00001 (Pixel 8 Pro), API 37", builder.format_result(res))

    def test_device_serial_names_the_emulator_to_boot(self):
        os.environ["FAKE_PHONES"] = "FAKEPHONE00001"
        res, = self.run_all(self.android("android", "device", plan=["pass"], serial="emulator-5554"))
        self.assertEqual("passed", res["status"], res)
        self.assertEqual(1, len(self.emulator_starts()))
        self.assertEqual(("emulator-5554", "emulator", True), (res["device"]["serial"], res["device"]["kind"],
                                                              res["device"]["booted"]))
        self.assertEqual("emulator-5554", self.calls("android")[0]["env"]["ANDROID_SERIAL"])

    def test_device_serial_that_is_not_connected_fails_without_running_or_retrying(self):
        os.environ["FAKE_PHONES"] = "FAKEPHONE00001"
        res, = self.run_all(self.android("android", "device", plan=["pass"], serial="UNAUTH1"))
        self.assertEqual(("failed", 1, []), (res["status"], res["exit"], res["infra"]))
        self.assertIn("device UNAUTH1 is not connected (online: FAKEPHONE00001)", res["device"]["error"])
        self.assertEqual([], self.calls("android"))

    def test_serial_applies_to_android_device_only(self):
        wt = self.worktree("android")
        for bad in (dict(verb="test"), dict(verb="android", android="test"), dict(verb="android", android="device",
                                                                                  serial="a;b")):
            verb = bad.pop("verb")
            with self.assertRaises(ValueError, msg=str(bad)):
                builder.build_request(verb, wt, serial=bad.pop("serial", "S1"), **bad)
        req = builder.build_request("android", wt, android="device", serial="FAKEPHONE00001")
        self.assertEqual({"ANDROID_SERIAL": "FAKEPHONE00001"}, req["env"])

    def test_device_reuses_a_running_emulator(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual("passed", res["status"])
        self.assertEqual([], self.emulator_starts())
        self.assertFalse(res["device"]["booted"])

    def emulator_up(self, packages=True):
        (self.fake_dir / "adb").mkdir(parents=True, exist_ok=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        if not packages:
            (self.fake_dir / "adb" / "no-packages").write_text("1")

    def is_emulator_up(self):
        return (self.fake_dir / "adb" / "up").exists()

    def test_emulator_with_a_dead_package_service_is_restarted_before_the_job(self):
        self.emulator_up(packages=False)
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual("passed", res["status"], res)
        self.assertIn("-s emulator-5554 emu kill", self.adb_calls())
        self.assertEqual(1, len(self.emulator_starts()))
        self.assertTrue(res["device"]["booted"])

    def test_emulator_with_a_window_is_never_restarted(self):
        os.environ["FAKE_WINDOWED"] = "1"
        self.emulator_up(packages=False)
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual("infra_failed", res["status"])
        self.assertNotIn("-s emulator-5554 emu kill", self.adb_calls())
        self.assertTrue(self.is_emulator_up())

    def test_idle_emulator_stops_and_the_next_device_job_boots_it_again(self):
        self.emulator_up()
        os.environ.update(SKATE_BUILDER_EMULATOR_IDLE_S="0.2", SKATE_BUILDER_EMULATOR_CHECK_S="0.05")
        self.run_until(lambda: not self.is_emulator_up())
        os.environ["SKATE_BUILDER_EMULATOR_IDLE_S"] = "60"
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual(("passed", True), (res["status"], res["device"]["booted"]))

    def test_emulator_stays_up_while_a_device_job_runs_or_waits(self):
        self.emulator_up()
        clock = iter(range(int(time.time()) + 36_000, 2 ** 40, 36_000))  # ten hours between two looks

        def stops():
            self.server.step_emulator(next(clock))
            return self.server.emulator_stop is not None
        device = self.android("android", "device", plan=["hold"], tests=["a.B"])
        self.server.write_state(time.time())
        self.assertFalse(stops(), "a device job waits")
        self.run_until(lambda: self.started(device))
        self.server.write_state(time.time())
        self.assertFalse(stops(), "a device job runs")
        self.release()
        self.run_all(device)
        self.assertEqual([], self.emulator_starts())
        self.assertTrue(stops())
        self.run_until(lambda: not self.is_emulator_up())

    def test_idle_emulator_with_a_window_or_a_zero_limit_stays_up(self):
        self.emulator_up()
        os.environ["SKATE_BUILDER_EMULATOR_CHECK_S"] = "0"
        for env in ({"FAKE_WINDOWED": "1", "SKATE_BUILDER_EMULATOR_IDLE_S": "0.01"},
                    {"FAKE_WINDOWED": "", "SKATE_BUILDER_EMULATOR_IDLE_S": "0"}):
            os.environ.update(env)
            end = time.time() + 0.6
            self.run_until(lambda: time.time() > end)
            self.assertTrue(self.is_emulator_up(), env)

    def test_device_reports_the_driver_version_when_it_is_below_3_2(self):
        os.environ["FAKE_GLES_PROP"] = str(3 << 16 | 1)
        os.environ["FAKE_GLES_DRIVER"] = "OpenGL ES 3.1"
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual(("3.1", "3.1"), (res["device"]["gles"], res["device"]["gles_prop"]))

    def test_emulator_that_never_boots_is_a_host_failure_after_one_retry(self):
        os.environ["FAKE_NO_BOOT"] = "1"
        os.environ["SKATE_BUILDER_EMULATOR_BOOT_S"] = "0.3"
        res, = self.run_all(self.android("android", "device", plan=["pass"]))
        self.assertEqual(("infra_failed", 70), (res["status"], res["exit"]))
        self.assertEqual(["emulator_down", "emulator_down"], res["infra"])
        self.assertIn("did not boot", builder.format_result(res))
        self.assertEqual([], self.calls("android"), "the connected tests never ran")

    def test_device_never_runs_beside_the_gpu_lane_or_another_device_job_and_apk_runs_one_at_a_time(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        ids = [self.submit("render", "gpu", plan=["sleep 0.4"]), self.android("android", "device", plan=["sleep 0.4"]),
               self.android("vulkan", "device", plan=["sleep 0.4"])]
        self.run_all(*ids)
        self.assertEqual(1, self.max_overlap(self.calls("render") + self.calls("android") + self.calls("vulkan")))
        ids = [self.android("a", "assemble", plan=["sleep 0.4"]), self.android("b", "assemble", plan=["sleep 0.4"]),
               self.android("c", "test", plan=["hold"])]
        self.run_all(*ids[:-1])
        self.release()
        self.run_all(ids[-1])
        self.assertEqual(1, self.max_overlap(self.calls("a") + self.calls("b")))
        self.assertEqual(2, self.max_overlap(self.calls("a") + self.calls("b") + self.calls("c")))

    # ---- full device runs and device scenarios (TLG-144)
    def test_full_device_run_runs_alone_and_later_jobs_do_not_overtake_it(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        a = self.submit("a", plan=["sleep 0.4"])
        self.server.tick()
        device = self.android("android", "device", plan=["sleep 0.4"])
        b = self.submit("b", plan=["sleep 0.1"])
        self.run_all(a, device, b)
        fa, fd, fb = self.calls("a")[0], self.calls("android")[0], self.calls("b")[0]
        self.assertGreaterEqual(fd["start"], fa["end"])
        self.assertGreaterEqual(fb["start"], fd["end"])

    def test_device_run_with_tests_or_a_scenario_still_runs_beside_unit_jobs(self):
        wt = self.worktree("android")
        filtered = builder.build_request("android", wt, android="device", tests=["a.B"])
        self.assertFalse(builder.runs_alone(filtered))
        self.assertTrue(builder.runs_alone(builder.build_request("android", wt, android="device")))
        self.assertTrue(builder.runs_alone(builder.build_request("full", wt)))
        self.assertFalse(builder.runs_alone(builder.build_request("android", wt, android="test")))
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        unit = self.submit("a", plan=["hold"])
        self.run_all(self.android("android", "device", plan=["pass"], tests=["a.B"]))
        self.release()
        self.run_all(unit)
        self.assertEqual(2, self.max_overlap(self.calls("android") + self.calls("a")))

    def test_full_device_run_gets_its_own_limit(self):
        wt = self.worktree("android")
        full = builder.build_request("android", wt, android="device")
        filtered = builder.build_request("android", wt, android="device", tests=["a.B"])
        self.assertEqual((4800, 2400), (builder.job_limit(full), builder.job_limit(filtered)))
        os.environ["SKATE_BUILDER_TIMEOUT_DEVICE_FULL"] = "7"
        self.assertEqual((7, 2400), (builder.job_limit(full), builder.job_limit(filtered)))
        self.assertEqual(7200, builder.job_limit(builder.build_request("full", wt)))

    def test_device_run_at_its_limit_names_the_test_the_device_was_running(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        os.environ["FAKE_TESTRUNNER"] = (
            "12-17 10:00:00.000  1  2 I TestRunner: run started: 3 tests\n"
            "12-17 10:00:01.000  1  2 I TestRunner: started: fast(com.pafoid.skate.android.ATest)\n"
            "12-17 10:00:02.000  1  2 I TestRunner: finished: fast(com.pafoid.skate.android.ATest)\n"
            "12-17 10:00:03.000  1  2 I TestRunner: started: waitsForFrames(com.pafoid.skate.android.BTest)\n")
        job = self.android("android", "device", plan=["sleep 300"])
        self.run_until(lambda: (self.spool / "jobs" / job / "device.json").exists())
        self.server.running[job].started -= 4800
        res, = self.run_all(job)
        self.assertEqual(("timed_out", 1), (res["status"], res["exit"]))
        self.assertIn("no result after 4800 s", res["note"])
        self.assertIn("test running at the limit: com.pafoid.skate.android.BTest#waitsForFrames (1 tests finished "
                      "before it)", res["note"])

    def test_running_test_reads_testrunner_lines(self):
        line = "I TestRunner: {}: {}(a.B)\n".format
        self.assertEqual(("", 0), builder.running_test(""))
        self.assertEqual(("a.B#m", 0), builder.running_test(line("started", "m")))
        self.assertEqual(("", 1), builder.running_test(line("started", "m") + line("finished", "m")))
        self.assertEqual(("a.B#n", 1), builder.running_test(line("started", "m") + line("finished", "m")
                                                            + line("started", "n")))
        self.assertEqual(("", 2), builder.running_test(
            "12-17 10:00:00.000 1 2 I TestRunner: started: m(a.B)\r\n12-17 I TestRunner: finished: m(a.B)\r\n"
            "I TestRunner: started: n(a.B)\nI TestRunner: finished: n(a.B)\nI TestRunner: run finished: 2 tests\n"))

    def scenario_files(self, wt, inline=False):
        (wt / "s").mkdir(exist_ok=True)
        scen = wt / "s" / "jump.scenario.json"
        scen.write_text(json.dumps({"seconds": 5, "input": [] if inline else "jump.jsonl", "expect": {"noErrors": True}}))
        if not inline:
            (wt / "s" / "jump.jsonl").write_text('{"t": 1, "action": "jump"}\n')
        return scen

    def test_device_scenario_request_runs_the_scenario_test_on_the_pushed_file(self):
        wt = self.worktree("android")
        scen = self.scenario_files(wt)
        req = builder.build_request("android", wt, android="device", device_scenario="s/jump.scenario.json")
        self.assertEqual([builder.DEVICE_SCENARIO_TEST], req["tests"])
        self.assertEqual({"file": str(scen.resolve()), "input": str((wt / "s" / "jump.jsonl").resolve())},
                         req["device_scenario"])
        self.assertFalse(builder.runs_alone(req))
        self.assertEqual(2400, builder.job_limit(req))
        args = builder.gradle_args(req, {})
        self.assertEqual([":android:connectedDebugAndroidTest",
                          "-Pandroid.testInstrumentationRunnerArguments.class=com.pafoid.skate.android.DeviceScenarioTest",
                          "-Pandroid.testInstrumentationRunnerArguments.scenario=/data/local/tmp/skate-scenario/"
                          "jump.scenario.json"], args[-3:])
        inline = builder.build_request("android", wt, android="device",
                                       device_scenario=str(self.scenario_files(wt, inline=True)))
        self.assertEqual("", inline["device_scenario"]["input"])
        self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS))

    def test_device_scenario_is_refused_off_the_device_with_tests_or_a_missing_file(self):
        wt = self.worktree("android")
        scen = self.scenario_files(wt)
        for verb, kw in (("test", {}), ("android", {"android": "test"}), ("scenario", {}),
                         ("android", {"android": "device", "tests": ["a.B"]})):
            with self.assertRaises(ValueError, msg=f"{verb} {kw}"):
                builder.build_request(verb, wt, device_scenario=str(scen), **kw)
        with self.assertRaisesRegex(ValueError, "no scenario file"):
            builder.build_request("android", wt, android="device", device_scenario="s/none.scenario.json")
        (wt / "s" / "jump.jsonl").unlink()
        with self.assertRaisesRegex(ValueError, "no input timeline jump.jsonl next to it"):
            builder.build_request("android", wt, android="device", device_scenario=str(scen))
        (wt / "s" / "bad.scenario.json").write_text("{nope")
        with self.assertRaisesRegex(ValueError, "not a JSON scenario file"):
            builder.build_request("android", wt, android="device", device_scenario="s/bad.scenario.json")

    def test_device_scenario_pushes_the_files_and_lifts_the_report_into_the_result(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        os.environ["FAKE_LOGCAT"] = (
            "12-17 10:00:00.000  1  2 I SkatePlayer: [device-scenario] Showcase on the device (jump): PASS\r\n"
            "12-17 10:00:00.000  1  2 I SkateGles: unrelated\n"
            "12-17 10:00:00.000  1  2 I SkatePlayer: [device-scenario] check noErrors: pass\n")
        wt = self.worktree("android", ["android-xml connected"])
        scen = self.scenario_files(wt)
        res, = self.run_all(self.android("android", "device", device_scenario=str(scen)))
        self.assertEqual("passed", res["status"], res)
        calls = self.adb_calls()
        dest = "/data/local/tmp/skate-scenario"
        self.assertIn(f"-s emulator-5554 shell rm -rf {dest}", calls)
        self.assertIn(f"-s emulator-5554 shell mkdir -p {dest}", calls)
        pushes = [c for c in calls if " push " in c]
        self.assertEqual([f"{dest}/jump.scenario.json", f"{dest}/jump.jsonl"], [c.split()[-1] for c in pushes])
        self.assertLess(calls.index("-s emulator-5554 logcat -c"), calls.index(pushes[0]))
        self.assertIn(f"-Pandroid.testInstrumentationRunnerArguments.scenario={dest}/jump.scenario.json",
                      self.calls("android")[0]["args"])
        self.assertEqual(["[device-scenario] Showcase on the device (jump): PASS", "[device-scenario] check noErrors: pass"],
                         res["device_scenario"])
        text = builder.format_result(res)
        self.assertIn("\n[device-scenario] check noErrors: pass", text)

    def test_device_scenario_without_a_report_says_so_and_plain_device_runs_have_none(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        wt = self.worktree("android", ["pass"])
        res, = self.run_all(self.android("android", "device", device_scenario=str(self.scenario_files(wt, inline=True))))
        self.assertEqual([], res["device_scenario"])
        self.assertIn("[device-scenario] no report in logcat", builder.format_result(res))
        self.assertEqual(1, len([c for c in self.adb_calls() if " push " in c]))
        res, = self.run_all(self.android("android", "device", plan=["pass"], tests=["a.B"]))
        self.assertNotIn("device_scenario", res)

    def test_client_scenario_applies_to_android_device_only(self):
        self.start_server()
        r = self.cli("test", "--scenario", "x.scenario.json")
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("--scenario applies to android device only", r.stdout)
        r = self.cli("android", "device", "--scenario", "missing.scenario.json")
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("no scenario file", r.stdout)

    def test_gles_parsers(self):
        self.assertEqual("3.2", builder.gles_version("196610\n"))
        self.assertEqual("3.1", builder.gles_version("196609"))
        self.assertEqual("", builder.gles_version(""))
        self.assertEqual("Google, ANGLE, OpenGL ES 3.2", builder.gles_line("x\n  GLES: Google, ANGLE, OpenGL ES 3.2\n"))
        self.assertEqual("", builder.gles_line("no gles here"))

    def test_client_android_takes_one_command(self):
        self.start_server()
        r = self.cli("android")
        self.assertEqual(2, r.returncode)
        self.assertIn("android takes one command", r.stdout)
        self.assertEqual(2, self.cli("android", "installDebug").returncode)
        self.assertEqual(2, self.cli("android", "assemble", "extra").returncode)
        self.worktree("tooling", ["apk"])
        r = self.cli("android", "assemble")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("apk: ", r.stdout)

    # ---- scheduling
    def test_at_most_three_unit_jobs_run_at_once(self):
        names = ["a", "b", "c", "d", "e"]
        ids = [self.submit(n, plan=["hold"]) for n in names]
        self.run_until(lambda: sum(self.started(i) for i in ids) == 3)
        self.server.tick()
        self.assertEqual(3, len(self.server.running))
        self.release()
        self.run_all(*ids)
        self.assertLessEqual(self.max_overlap([c for n in names for c in self.calls(n)]), 3)

    def test_one_job_per_requester_at_a_time(self):
        first = self.submit("tooling", plan=["sleep 0.4", "sleep 0.4"])
        second = self.submit("tooling", "compile")
        self.run_all(first, second)
        self.assertEqual(1, self.max_overlap(self.calls("tooling")))

    # ---- the GPU gate (TLG-165)
    def setenv(self, **kw):
        for k, v in kw.items():
            self.saved.setdefault(k, None)
            os.environ[k] = v

    def prepares(self, name):
        p = self.fake_dir / name / "prepare.jsonl"
        return [json.loads(x) for x in p.read_text().splitlines()] if p.exists() else []

    def gate_of(self, job_id):
        return self.server.running[job_id].gate if job_id in self.server.running else None

    def test_with_the_gate_off_the_gpu_slot_covers_the_whole_job(self):
        self.setenv(FAKE_COMPILE="0.3", SKATE_BUILDER_GATE="0")
        self.run_all(*[self.submit(n, "gpu", plan=["sleep 0.3"]) for n in ("a", "b")])
        calls = [{"start": c["launched"], "end": c["end"]} for c in self.calls("a") + self.calls("b")]
        self.assertEqual(1, self.max_overlap(calls))
        self.assertFalse(any(a.startswith("-Pskate.gate") for a in self.calls("a")[0]["args"]))

    def test_only_two_jobs_compile_ahead_and_a_waiting_one_takes_no_slot(self):
        ids = [self.submit(n, "gpu", plan=["hold"]) for n in ("a", "b", "c", "d")]
        self.run_until(lambda: sorted(str(self.gate_of(i)) for i in ids[:3]) == ["hold", "ready", "ready"])
        self.assertNotIn(ids[3], self.server.running, "one uses the GPU, two are ahead")
        units = [self.submit(n, plan=["sleep 0.1"]) for n in ("u1", "u2")]
        self.server.tick()
        self.assertTrue(set(units) <= set(self.server.running), "3 slots: the GPU user and two unit jobs")
        self.server.write_state(time.time())
        lines = []
        builder.print_status(self.spool, None, lines.append)
        self.assertIn("(has the GPU)", "\n".join(lines))
        self.assertIn("(compiled, in line for the GPU)", "\n".join(lines))
        self.release()
        waited = self.run_all(*ids, *units)[1]
        self.assertIn("for the GPU and held it", builder.format_result(waited))
        self.assertEqual(1, self.max_overlap([c for n in "abcd" for c in self.calls(n)]))

    def test_the_gpu_goes_to_the_compiled_job_first_in_queue_order(self):
        a = self.submit("a", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        b, lead = self.submit("b", "gpu", plan=["pass"]), self.submit("integration", "gpu", plan=["pass"])
        self.run_until(lambda: self.gate_of(b) == "ready" and self.gate_of(lead) == "ready")
        self.release()
        self.run_all(a, b, lead)
        self.assertLess(self.calls("integration")[0]["start"], self.calls("b")[0]["start"])

    def test_a_rendering_scenario_that_came_first_gets_the_gpu_before_a_compiled_job(self):
        self.setenv(FAKE_SCENARIO_SLEEP="0.3")
        a = self.submit("a", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        scenario = self.scenario_job("s", "Scenarios/b.scenario.json")
        b = self.submit("b", "gpu", plan=["sleep 0.2"])
        self.run_until(lambda: self.gate_of(b) == "ready")
        self.release()
        self.run_all(a, b, scenario)
        self.assertLess(self.skate_calls("s")[0]["start"], self.calls("b")[0]["start"])
        self.assertEqual(1, self.max_overlap(self.calls("a") + self.calls("b") + self.skate_calls("s")))

    def test_a_full_suite_ahead_of_a_scenario_does_not_block_the_compiled_job(self):
        a = self.submit("a", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        b = self.submit("b", "gpu", plan=["sleep 0.2"])
        self.run_until(lambda: self.gate_of(b) == "ready")
        full = self.submit("integration", "full", plan=["sleep 0.2"])
        scenario = self.scenario_job("s", "Scenarios/b.scenario.json")
        self.release()
        self.run_all(a, b, full, scenario)
        self.assertGreaterEqual(self.calls("integration")[0]["start"], self.calls("b")[0]["end"])

    def test_the_wait_for_the_gpu_does_not_count_against_the_limit(self):
        a = self.submit("a", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        b = self.submit("b", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(b) == "ready")
        waiting = self.server.running[b]
        now = waiting.gate_since + 36_000
        self.server.step_running(waiting, now)
        self.assertEqual("ready", self.gate_of(b), "still in line after ten hours")
        self.assertEqual(36_000, waiting.gate_wait(now))
        waiting.started -= 1801
        self.server.step_running(waiting, now)
        self.assertNotIn(b, self.server.running, "its own time ran out")
        self.release()
        self.assertEqual(["passed", "timed_out"], [r["status"] for r in self.run_all(a, b)])

    def test_an_agents_gpu_run_stops_at_its_limit_with_the_results_of_the_finished_classes(self):
        plan = "gpu-classes a.OneGpuTest a.TwoGpuTest! a.ThreeGpuTest... 300"
        tests = ["a.OneGpuTest", "a.TwoGpuTest", "a.ThreeGpuTest", "a.FourGpuTest"]
        job = self.submit("render", "gpu", plan=[plan], tests=tests)
        progress = self.spool / "jobs" / job / "gate-1"
        self.run_until(lambda: builder.gpu_progress(progress)[2] == "a.ThreeGpuTest")
        self.server.running[job].gate_since -= 600
        res, = self.run_all(job)
        self.assertEqual(("timed_out", 1), (res["status"], res["exit"]))
        self.assertEqual((2, 1), (res["totals"]["tests"], res["totals"]["failures"]))
        text = builder.format_result(res)
        for line in ("the tests held the GPU for 600 s", "finished before the stop: 2 test classes",
                     "a.OneGpuTest: passed (1 tests)", "a.TwoGpuTest: 1 of 1 tests FAILED", "stopped in a.ThreeGpuTest",
                     "not finished: a.ThreeGpuTest, a.FourGpuTest", "FAILED a.TwoGpuTest > draws(): black"):
            self.assertIn(line, text)
        integrator = builder.build_request("gpu", self.worktree("integration"), tests=tests)
        self.assertEqual((float("inf"), 1800), (builder.gpu_tests_limit(integrator), builder.job_limit(integrator)))

    def test_a_compile_error_never_takes_the_gpu(self):
        a = self.submit("a", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        res, = self.run_all(self.submit("b", "gpu", plan=["compile-error"]))
        self.assertEqual(("failed", 0), (res["status"], res["gpu_s"]))
        self.assertIsNone(self.result(a), "it did not wait for the job on the GPU")

    def test_a_retry_gives_the_gpu_back_and_compiles_again(self):
        self.setenv(SKATE_BUILDER_RETRY_DELAY="3600")
        a = self.submit("a", "gpu", plan=["unreachable", "sleep 0.1"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        b = self.submit("b", "gpu", plan=["sleep 0.2"])
        self.run_all(b)
        self.server.running[a].not_before = 0
        ra, = self.run_all(a)
        self.assertEqual(("passed", 2), (ra["status"], ra["attempts"]))
        self.assertLess(self.calls("b")[0]["start"], self.calls("a")[1]["start"])
        self.assertEqual(1, self.max_overlap(self.calls("a") + self.calls("b")))

    def test_cancelling_a_waiting_job_ends_its_gradle_and_leaves_the_gpu_user_alone(self):
        a = self.submit("a", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(a) == "hold")
        b = self.submit("b", "gpu", plan=["pass"])
        self.run_until(lambda: self.gate_of(b) == "ready")
        (self.spool / "cancel" / b).touch()
        rb, = self.run_all(b)
        self.assertEqual("hold", self.gate_of(a), "the GPU user still runs")
        self.release()
        ra, = self.run_all(a)
        self.assertEqual(("cancelled", "passed"), (rb["status"], ra["status"]))
        self.assertTrue((self.spool / "jobs" / b / "gate-1.cancelled").exists())
        self.assertEqual([], self.calls("b"))

    def test_a_restart_never_grants_the_gpu_to_the_attempt_the_old_builder_left(self):
        job = self.submit("a", "gpu", plan=["pass"])
        self.leave_running(job)
        old = self.spool / "jobs" / job
        old.mkdir(parents=True)
        (old / "gate-1.ready").write_text("")
        self.server.recover()
        self.assertTrue((old / "gate-1.cancelled").exists())
        res, = self.run_all(job)
        self.assertEqual("passed", res["status"])
        self.assertFalse((old / "gate-1.grant").exists())
        self.assertTrue((old / "gate-2.grant").exists())

    def test_a_draining_builder_still_grants_the_gpu_to_its_running_jobs(self):
        ids = [self.submit(n, "gpu", plan=["hold"]) for n in ("a", "b")]
        self.run_until(lambda: sorted(str(self.gate_of(i)) for i in ids) == ["hold", "ready"])
        (self.spool / builder.RESTART_MARKER).write_text("")
        self.release()
        self.assertEqual(["passed", "passed"], [r["status"] for r in self.run_all(*ids)])

    def test_two_window_sessions_build_beside_each_other_and_open_one_after_the_other(self):
        first, second = self.run_job("a", plan=["window A"]), self.run_job("b", plan=["window B"])
        self.run_until(lambda: self.gate_of(first) == self.gate_of(second) == "prep")
        res = self.run_all(first, second)
        self.assertEqual(["passed", "passed"], [r["status"] for r in res], res)
        calls = self.calls("a") + self.calls("b")
        self.assertEqual(1, self.max_overlap(calls))

    def test_a_device_job_builds_its_apks_before_it_touches_the_device(self):
        (self.fake_dir / "adb").mkdir(parents=True)
        (self.fake_dir / "adb" / "up").write_text("1")
        gpu = self.submit("render", "gpu", plan=["hold"])
        self.run_until(lambda: self.gate_of(gpu) == "hold")
        device = self.android("android", "device", plan=["android-xml connected"], tests=["a.GlTest"])
        self.run_until(lambda: self.gate_of(device) == "ready")
        self.assertFalse((self.fake_dir / "adb" / "calls.txt").exists(), "no adb call before its turn")
        self.release()
        res, _ = self.run_all(device, gpu)
        self.assertEqual("passed", res["status"], res)
        self.assertEqual([":android:assembleDebug", ":android:assembleDebugAndroidTest"],
                         self.prepares("android")[0]["args"][-2:])
        self.assertGreaterEqual(self.calls("android")[0]["start"], self.calls("render")[0]["end"])

    def test_a_device_job_whose_apks_do_not_build_never_takes_the_device(self):
        res, = self.run_all(self.android("android", "device", plan=["prepare-fail"], tests=["a.GlTest"]))
        self.assertEqual(("failed", 0), (res["status"], res["gpu_s"]))
        self.assertEqual(1, len(res["compile_errors"]))
        self.assertEqual([], self.emulator_starts())

    def test_a_full_device_run_has_no_gate(self):
        wt = self.worktree("android")
        self.assertFalse(builder.gated(builder.build_request("android", wt, android="device")))
        self.assertTrue(builder.gated(builder.build_request("android", wt, android="device", tests=["a.B"])))
        self.assertTrue(builder.gated(builder.build_request("gpu", wt, tests=["a.B"])))
        self.assertFalse(builder.gated(builder.build_request("full", wt)))

    # ---- waits per lane and the daily summary (TLG-165)
    def test_summary_counts_run_and_wait_per_lane_and_repeats_on_an_unchanged_tree(self):
        first = self.submit("a", tests=["a.B"])
        self.run_all(first)
        self.run_all(self.submit("a", tests=["a.B"]))      # same request, same tree: a repeat
        self.run_all(self.submit("a", tests=["a.C"]))      # another request
        (self.trees / "a" / "tracked.txt").write_text("v2\n")
        self.run_all(self.submit("a", tests=["a.B"]))      # another tree
        one = self.submit("a", "gpu", plan=["sleep 0.4"], tests=["a.One"])
        two = self.submit("a", "gpu", tests=["a.Two"])
        self.run_all(one, two)
        today = time.strftime("%Y-%m-%d")
        entries = {e["id"]: e for e in builder.read_history(self.spool, today)}
        self.assertEqual(6, len(entries))
        self.assertEqual((one, 0, 0), (entries[two]["joined_to"], entries[two]["run_s"], entries[two]["gpu_s"]))
        self.assertGreater(entries[one]["gpu_s"], 0)
        self.assertEqual(1, len(builder.repeats(list(entries.values()))))
        lines = []
        self.assertEqual(0, builder.client(["summary"], out=lines.append))
        text = "\n".join(lines)
        self.assertIn(f"skate-builder {today}: 6 jobs", text)
        self.assertRegex(text, r"\n  unit +4 +4 +0 .* 1\n  gpu +2 +2 +0 .* 0\n  total +6 +6 +0 ")
        self.assertIn("repeats on an unchanged tree: 1 jobs", text)
        self.assertIn("1 GPU job(s) ran inside another one's Gradle job", text)

    def test_summary_reads_results_from_before_the_history_and_refuses_a_bad_day(self):
        job = self.submit("a")
        self.run_all(job)
        shutil.rmtree(self.spool / builder.HISTORY_DIR)
        lines = []
        builder.client(["summary"], out=lines.append)
        self.assertIn("1 of these jobs ended before the builder kept a history", lines[-1])
        self.assertEqual(2, builder.client(["summary", "yesterday"], out=lines.append))
        lines.clear()
        self.assertEqual(0, builder.client(["summary", "2020-01-01"], out=lines.append))
        self.assertEqual(["no finished jobs on 2020-01-01"], lines)

    def test_repeats_need_an_earlier_verdict_on_the_same_tree(self):
        def run(finished, **kw):
            return {"id": str(finished), "finished": finished, "request": "r", "tree": "t", "status": "passed", **kw}
        self.assertEqual([], builder.repeats([run(1, status="infra_failed"), run(2)]))
        self.assertEqual([], builder.repeats([run(1, tree=""), run(2, tree="")]))
        self.assertEqual(["2", "3"], [e["id"] for e in builder.repeats([run(3), run(1, status="failed"), run(2)])])

    def test_status_shows_the_queue_and_todays_wait_of_each_lane(self):
        now = 10_000.0
        state = {"running": [{"lane": "gpu", "gate": "hold"}, {"lane": "gpu", "gate": "ready"}],
                 "queue": [{"lane": "gpu", "submitted": now - 300}, {"lane": "unit", "submitted": now - 5}]}
        history = [{"lane": "gpu", "queued_s": 60, "gate_wait_s": 20}, {"lane": "gpu", "queued_s": 0, "gate_wait_s": 0}]
        self.assertEqual(["  lane unit: 0 running, 1 queued (longest 5 s)",
                          "  lane gpu: 2 running (1 in line for the GPU), 1 queued (longest 5 min); today 2 jobs, "
                          "waited 40 s on average, 80 s at most"], builder.lane_lines(state, history, now))

    # ---- queued GPU jobs of one worktree run together (TLG-165)
    def test_queued_gpu_jobs_of_a_worktree_run_in_one_gradle_job_with_their_own_results(self):
        one = self.submit("a", "gpu", plan=["gpu-xml a.OneGpuTest a.TwoGpuTest!"], tests=["a.OneGpuTest"])
        two = self.submit("a", "gpu", tests=["a.TwoGpuTest"], rerun=True)
        r1, r2 = self.run_all(one, two)
        call, = self.calls("a")
        self.assertEqual([":testGpu", "--tests", "a.OneGpuTest", "--tests", "a.TwoGpuTest", "--rerun"], call["args"][-6:])
        self.assertEqual(("passed", 0, []), (r1["status"], r1["exit"], r1["failed"]), "the other job's failure is not its own")
        self.assertEqual(("failed", 1, ["a.TwoGpuTest > draws()"]),
                         (r2["status"], r2["exit"], [f["test"] for f in r2["failed"]]))
        self.assertIn(f"ran in one Gradle job with {two}", r1["note"])
        self.assertEqual((["a.OneGpuTest"], ["a.TwoGpuTest"]), (r1["tests"], r2["tests"]))
        self.assertEqual([], list((self.spool / "running").glob("*.json")))
        lines = []
        self.assertEqual(0, builder.print_log(self.spool, two, False, lines.append))
        self.assertIn("a.OneGpuTest", lines[0], "the log of the job that ran it")

    def test_a_joined_job_keeps_the_failure_when_the_test_jvm_died_or_its_tests_never_ran(self):
        one = self.submit("a", "gpu", plan=["gpu-xml a.OneGpuTest a.TwoGpuTest! crash"], tests=["a.OneGpuTest"])
        two = self.submit("a", "gpu", tests=["a.TwoGpuTest"])
        self.assertEqual(["failed", "failed"], [r["status"] for r in self.run_all(one, two)])
        one = self.submit("b", "gpu", plan=["gpu-xml a.OneGpuTest"], tests=["a.OneGpuTest"])
        two = self.submit("b", "gpu", tests=["a.GoneGpuTest"])
        r1, r2 = self.run_all(one, two)
        self.assertEqual(("passed", "failed"), (r1["status"], r2["status"]))
        self.assertIn("no test matched a.GoneGpuTest", r2["note"])

    def test_only_gpu_jobs_of_the_same_worktree_and_environment_join(self):
        wt = self.worktree("a")

        def job(verb="gpu", tree=wt, **kw):
            return {**builder.build_request(verb, tree, **{"tests": ["a.B"], **kw}), "id": os.urandom(4).hex()}
        self.assertTrue(builder.can_join(job(), job(tests=["a.C"])))
        self.assertTrue(builder.can_join(job(rhi="vulkan"), job(rhi="vulkan")))
        for other in (job(rhi="vulkan"), job(profile=True), job("test"), job(tree=self.worktree("b")),
                      {**job(), "v": 0}, {**job(), "new_field": 1}):
            self.assertFalse(builder.can_join(job(), other), other)

    def test_joined_request_puts_the_filters_of_each_task_together(self):
        base = {"tasks": [":testGpu"], "tests": ["a.A"], "rerun": False}
        routed = {"tasks": [":engine-runtime:testGpu", ":testGpu"], "tests": ["a.A", "r.R"], "rerun": False,
                  "task_tests": {":engine-runtime:testGpu": ["r.R"], ":testGpu": ["a.A"]}}
        merged = builder.joined_request([base, routed, {**base, "tests": ["a.B"]}])
        self.assertEqual({":testGpu": ["a.A", "a.B"], ":engine-runtime:testGpu": ["r.R"]}, merged["task_tests"])
        whole = builder.joined_request([base, {**base, "tests": []}, {**base, "tests": ["a.B"]}])
        self.assertEqual({":testGpu": []}, whole["task_tests"])
        self.assertIs(base, builder.joined_request([base]))

    def test_cancelling_a_joined_job_keeps_the_run_and_cancelling_the_run_requeues_the_joined_ones(self):
        one = self.submit("a", "gpu", plan=["hold"], tests=["a.One"])
        two = self.submit("a", "gpu", tests=["a.Two"])
        self.run_until(lambda: self.gate_of(one) == "hold")
        self.assertEqual("running", builder.job_phase(self.spool, two))
        (self.spool / "cancel" / two).touch()
        self.run_until(lambda: self.result(two))
        self.release()
        r1, r2 = self.run_all(one, two)
        self.assertEqual(("passed", "cancelled"), (r1["status"], r2["status"]))
        one = self.submit("b", "gpu", plan=["sleep 30", "pass"], tests=["a.One"])
        two = self.submit("b", "gpu", tests=["a.Two"])
        self.run_until(lambda: self.gate_of(one) == "hold")
        (self.spool / "cancel" / one).touch()
        r1, r2 = self.run_all(one, two)
        self.assertEqual(("cancelled", "passed"), (r1["status"], r2["status"]))
        self.assertEqual(["a.Two"], [a for a in self.calls("b")[-1]["args"] if a.startswith("a.")])

    def test_a_restart_puts_joined_jobs_back_in_the_queue(self):
        one, two = self.submit("a", "gpu", tests=["a.One"]), self.submit("a", "gpu", tests=["a.Two"])
        self.leave_running(one)
        self.leave_running(two)
        f = self.spool / "running" / f"{two}.json"
        f.write_text(json.dumps({**json.loads(f.read_text()), "joined_to": one}))
        self.server.recover()
        self.assertNotIn("joined_to", json.loads((self.spool / "queue" / f"{two}.json").read_text()))
        self.assertEqual(["passed", "passed"], [r["status"] for r in self.run_all(one, two)])
        self.assertEqual(1, len(self.calls("a")))

    def test_full_suite_runs_alone_and_later_jobs_do_not_overtake_it(self):
        a = self.submit("a", plan=["sleep 0.4"])
        self.server.tick()
        full = self.submit("integration", "full", plan=["sleep 0.4"])
        b = self.submit("b", plan=["sleep 0.1"])
        self.run_all(a, full, b)
        fa, ff, fb = self.calls("a")[0], self.calls("integration")[0], self.calls("b")[0]
        self.assertGreaterEqual(ff["start"], fa["end"])
        self.assertGreaterEqual(fb["start"], ff["end"])

    def test_identical_queued_request_shares_one_job(self):
        self.worktree("tooling")
        self.assertEqual(self.submit("tooling", tests=["a.*"]), self.submit("tooling", tests=["a.*"]))
        self.assertNotEqual(self.submit("tooling", tests=["a.*"]), self.submit("tooling", tests=["b.*"]))

    def test_cancel_removes_a_queued_job_and_stops_a_running_one(self):
        running = self.submit("a", plan=["sleep 30"])
        self.server.tick()
        queued = self.submit("a", "compile")
        for j in (running, queued):
            (self.spool / "cancel" / j).touch()
        self.run_all(running, queued)
        self.assertEqual(["cancelled", "cancelled"], [self.result(j)["status"] for j in (running, queued)])
        self.assertIn(str(self.trees / "a"), self.kills.read_text())

    def test_run_over_the_lane_limit_is_stopped_and_reported(self):
        os.environ["SKATE_BUILDER_TIMEOUT_UNIT"] = "0.3"
        try:
            res, = self.run_all(self.submit("a", plan=["sleep 30"]))
        finally:
            os.environ.pop("SKATE_BUILDER_TIMEOUT_UNIT")
        self.assertEqual(("timed_out", 1), (res["status"], res["exit"]))

    def leave_running(self, job, attempts=1):
        """[job] as a stopped builder leaves it: in running/, its interrupted run counted by launch()."""
        src = next(p for p in (self.spool / "queue" / f"{job}.json", self.spool / "running" / f"{job}.json") if p.exists())
        data = json.loads(src.read_text())
        data["attempts"] = attempts
        (self.spool / "running" / f"{job}.json").write_text(json.dumps(data))
        if src.parent.name == "queue":
            src.unlink()

    def test_job_left_running_by_a_crashed_builder_is_requeued_once(self):
        job = self.submit("a", plan=["pass"])
        self.leave_running(job)
        self.server.recover()
        self.assertTrue((self.spool / "queue" / f"{job}.json").exists(), "one restart re-queues the running job")
        res, = self.run_all(job)
        self.assertEqual(("passed", ["builder_restarted"]), (res["status"], res["infra"]))
        self.assertIn(str(self.trees / "a"), self.kills.read_text())

    def test_job_interrupted_by_two_builder_restarts_fails(self):
        job = self.submit("a", plan=["pass"])
        self.leave_running(job)
        self.server.recover()
        queued = self.spool / "queue" / f"{job}.json"
        os.replace(queued, self.spool / "running" / f"{job}.json")
        self.leave_running(job, attempts=2)  # re-launched after the first restart, interrupted again
        self.server.recover()
        res = self.result(job)
        self.assertEqual(("infra_failed", ["builder_restarted", "builder_restarted"]), (res["status"], res["infra"]))
        self.assertIn("restarted mid-run twice", res.get("note", ""))
        self.assertFalse(queued.exists())

    def test_job_phase_never_loses_a_job_that_moves_on_between_its_checks(self):
        # TLG-98: the client said "unknown job" when the server moved a job between two of job_phase()'s checks.
        job = self.submit("a", plan=["pass"])
        stages = [self.spool / "queue" / f"{job}.json", self.spool / "running" / f"{job}.json",
                  self.spool / "jobs" / job / "result.json"]
        (self.spool / "jobs" / job).mkdir(parents=True, exist_ok=True)
        real_exists = Path.exists
        for stage in range(2):
            for after in range(1, 4):
                for i, f in enumerate(stages):  # the job at [stage]
                    if i == stage:
                        f.write_text("{}")
                    else:
                        f.unlink(missing_ok=True)
                calls = {"n": 0}

                def exists(path, *a, **kw):
                    calls["n"] += 1
                    if calls["n"] == after + 1:  # the server moves the job on, right after the check number [after]
                        stages[stage + 1].write_text("{}")
                        stages[stage].unlink(missing_ok=True)
                    return real_exists(path, *a, **kw)
                with unittest.mock.patch.object(Path, "exists", exists):
                    phase = builder.job_phase(self.spool, job, looks=1)
                self.assertNotEqual("unknown", phase, f"stage {stage}, moved after check {after}")

    def test_job_phase_says_unknown_only_for_a_job_that_is_nowhere(self):
        self.assertEqual("unknown", builder.job_phase(self.spool, "20990101-000000-nobody-0000", settle=0))

    def test_refused_job_has_its_result_before_it_leaves_the_queue(self):
        job = self.submit("a", plan=["pass"])
        queued = self.spool / "queue" / f"{job}.json"
        data = json.loads(queued.read_text())
        data["v"] = -1
        queued.write_text(json.dumps(data))
        seen = []
        real = self.server.finish_record
        self.server.finish_record = lambda j, *a, **kw: (seen.append(queued.exists()), real(j, *a, **kw))
        res, = self.run_all(job)
        self.assertEqual(("refused", [True]), (res["status"], seen))
        self.assertFalse(queued.exists())

    def test_request_from_another_protocol_version_is_refused(self):
        job = self.submit("a")
        p = self.spool / "queue" / f"{job}.json"
        data = json.loads(p.read_text())
        data["v"] = 99
        p.write_text(json.dumps(data))
        res, = self.run_all(job)
        self.assertEqual(("refused", 2), (res["status"], res["exit"]))
        self.assertIn("merge master", res["note"])

    def test_request_for_a_lane_this_builder_does_not_know_asks_for_a_restart(self):
        job = self.submit("a")
        p = self.spool / "queue" / f"{job}.json"
        data = json.loads(p.read_text())
        data["lane"] = "hologram"
        p.write_text(json.dumps(data))
        res, = self.run_all(job)
        self.assertEqual(("refused", 2), (res["status"], res["exit"]))
        self.assertIn("lane 'hologram' is unknown to this builder", res["note"])
        self.assertNotIn("merge master", res["note"])

    # ---- stale builder (TLG-78: report and refuse a server older than master's builder.py)
    def test_state_publishes_the_code_hash_read_at_start_and_the_request_fields(self):
        self.server.write_state(time.time())
        st = builder.read_json(self.spool / "state.json")
        self.assertEqual(builder.code_sha256(), st["code_sha256"])
        self.assertEqual(sorted(builder.REQUEST_FIELDS), st["fields"])
        self.assertLessEqual(st["started"], time.time())

    def test_every_field_of_a_request_is_one_the_server_reads(self):
        wt = self.worktree("tooling")
        reqs = [builder.build_request("test", wt, tests=["a.*"], rerun=True, rhi="vulkan", ci=True),
                builder.build_request("test", wt, profile=True),
                builder.build_request("android", wt, android="device", serial="emulator-5554")]
        for req in reqs:
            self.assertEqual([], builder.unknown_fields(req, builder.REQUEST_FIELDS), req)
            self.assertEqual([], builder.unknown_fields(req, builder.LEGACY_REQUEST_FIELDS), req)

    def test_hash_mismatch_with_master_warns_and_names_the_restart(self):
        state = {"code_sha256": "a" * 64}
        self.assertEqual("", builder.server_drift(state, "a" * 64))
        self.assertEqual("", builder.server_drift(state, ""))  # no master ref: nothing to compare
        warn = builder.server_drift(state, "b" * 64)
        self.assertIn("aaaaaaaaaaaa", warn)
        self.assertIn("bbbbbbbbbbbb", warn)
        self.assertIn("builder.sh serve", warn)
        self.assertIn("older than TLG-78", builder.server_drift({}, "b" * 64))

    def test_master_code_sha_reads_masters_builder_py(self):
        repo = Path(self.tmp.name) / "repo"
        git = ["git", "-C", str(repo), "-c", "user.name=t", "-c", "user.email=t@t"]
        subprocess.run(["git", "init", "-q", str(repo)], check=True)
        (repo / "tools" / "herdr").mkdir(parents=True)
        (repo / "tools" / "herdr" / "builder.py").write_bytes(b"print('master')\n")
        subprocess.run(git + ["add", "-A"], check=True)
        subprocess.run(git + ["commit", "-qm", "init"], check=True)
        subprocess.run(git + ["branch", "-M", "master"], check=True)
        self.assertEqual(builder.code_sha256(b"print('master')\n"), builder.master_code_sha(repo))
        self.assertEqual("", builder.master_code_sha(self.worktree("tooling")))  # no master branch with the file

    def test_client_refuses_a_field_the_running_builder_does_not_read(self):
        req = builder.build_request("test", self.worktree("tooling"), rhi="vulkan")
        req["shiny"] = {"x": 1}  # a field from newer code
        self.assertEqual("", builder.server_refusal({"fields": sorted(builder.REQUEST_FIELDS)},
                                                   {**req, "shiny": {}}))  # an empty value drops nothing
        note = builder.server_refusal({"fields": sorted(builder.REQUEST_FIELDS)}, req)
        self.assertIn("would drop shiny", note)
        self.assertIn("builder.sh serve", note)
        self.assertIn("shiny", builder.server_refusal({}, req))  # a pre-TLG-78 builder reads the legacy set
        old = sorted(builder.REQUEST_FIELDS - {"env"})
        self.assertIn("would drop env", builder.server_refusal({"fields": old}, {**req, "shiny": None}))
        self.assertEqual("", builder.server_refusal({"fields": old}, builder.build_request("test", self.worktree("tooling"))))

    def test_client_refuses_before_queueing_when_the_builder_cannot_apply_the_test_environment(self):
        builder.write_json(self.spool / "state.json", {"v": 1, "pid": os.getpid(), "heartbeat": time.time(),
                                                       "slots": 3, "running": [], "queue": [],
                                                       "fields": sorted(builder.REQUEST_FIELDS - {"env"})})
        r = self.cli("test", "--rhi", "vulkan")
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("would drop env", r.stdout)
        self.assertEqual([], list((self.spool / "queue").glob("*.json")))

    def test_server_refuses_a_queued_request_with_a_field_it_does_not_read(self):
        job = self.submit("a")
        p = self.spool / "queue" / f"{job}.json"
        data = json.loads(p.read_text())
        data["shiny"] = True
        p.write_text(json.dumps(data))
        res, = self.run_all(job)
        self.assertEqual(("refused", 2), (res["status"], res["exit"]))
        self.assertIn("would drop shiny", res["note"])
        self.assertEqual([], self.calls("a"))

    def test_status_shows_the_drift(self):
        self.server.write_state(time.time())
        out = []
        self.assertEqual(0, builder.print_status(self.spool, None, out.append, master_sha="c" * 64))
        self.assertIn("not master's (cccccccccccc)", out[-1])
        out.clear()
        builder.print_status(self.spool, None, out.append, master_sha=builder.code_sha256())
        self.assertNotIn("warning", "\n".join(out))

    # ---- liveness (TLG-38: a busy builder is not a dead one)
    def write_state(self, pid, age):
        builder.write_json(self.spool / "state.json", {"v": 1, "pid": pid, "heartbeat": time.time() - age,
                                                       "slots": 3, "running": [], "queue": []})

    def dead_pid(self):
        p = subprocess.Popen(["true"])
        p.wait()
        return p.pid

    def test_heartbeat_goes_on_while_the_loop_is_busy(self):
        self.setenv(SKATE_BUILDER_HEARTBEAT="0.05")
        stop = {"flag": False}
        thread = self.server.start_heartbeat(stop)  # nothing below calls tick()
        first = builder.read_json(self.spool / "state.json")["heartbeat"]
        try:
            self.wait_until(lambda: builder.read_json(self.spool / "state.json")["heartbeat"] > first, "no heartbeat")
        finally:
            stop["flag"] = True
            thread.join()

    def test_stale_heartbeat_with_a_live_pid_is_busy_not_down(self):
        self.write_state(os.getpid(), age=60)
        self.assertEqual("busy", builder.server_health(self.spool))
        job = self.submit("tooling")
        out = []
        self.assertEqual(75, builder.wait_for(self.spool, job, 0.3, out.append), out)
        self.assertEqual(0, builder.print_status(self.spool, None, out.append))
        self.assertRegex("\n".join(out), r"busy: heartbeat 6\d s old")
        self.assertEqual(0, builder.print_status(self.spool, job, out.append))

    def test_dead_builder_gives_69_and_its_jobs_show_as_lost(self):
        running = self.submit("a")
        os.replace(self.spool / "queue" / f"{running}.json", self.spool / "running" / f"{running}.json")
        queued = self.submit("b")
        for state in ((self.dead_pid(), 0), (os.getpid(), builder.HEARTBEAT_DEAD_S + 1)):
            self.write_state(*state)
            self.assertEqual("down", builder.server_health(self.spool))
            out = []
            self.assertEqual(69, builder.wait_for(self.spool, running, 5, out.append))
            self.assertIn(f"job {running} lost", out[-1])
            self.assertEqual(69, builder.print_status(self.spool, queued, out.append))
            self.assertEqual(f"{queued}: lost (was queued; skate-builder is not running)", out[-1])
            self.assertEqual(69, builder.print_status(self.spool, None, out.append))

    def test_heartbeat_thread_keeps_the_last_snapshot(self):
        self.server.write_state(time.time())
        before = builder.read_json(self.spool / "state.json")
        time.sleep(0.05)
        self.server.beat()
        after = builder.read_json(self.spool / "state.json")
        self.assertGreater(after["heartbeat"], before["heartbeat"])
        self.assertEqual({k: v for k, v in before.items() if k != "heartbeat"},
                         {k: v for k, v in after.items() if k != "heartbeat"})

    # ---- scenario lane (TLG-131)
    FAKE_SKATE_TEST = textwrap.dedent(r"""
        #!/usr/bin/env bash
        # com.pafoid.skate.cli.SkateCliKt
        mkdir -p "$FAKE_DIR"
        log="$FAKE_DIR/skate-test-$(basename "$(dirname "$(dirname "$0")")").jsonl"
        start=$(python3 -c 'import time; print(time.time())')
        sleep "${FAKE_SCENARIO_SLEEP:-0}"
        case "${FAKE_SCENARIO:-pass}" in
          pass) echo "loading project"
                echo '{"passed":2,"failed":0,"skipped":1,"scenarios":[{"path":"Scenarios/a.scenario.json","name":"a","mode":"headless","status":"pass","checks":[]},{"path":"Scenarios/c.scenario.json","name":"c","mode":"windowed","status":"skipped","note":"windowed scenario: run with windowed","checks":[]}],"errors":[]}'
                code=0 ;;
          fail) echo '{"passed":0,"failed":1,"skipped":0,"scenarios":[{"path":"Scenarios/a.scenario.json","name":"a","mode":"headless","status":"fail","checks":[]}],"errors":[{"path":"Scenarios/a.scenario.json","line":7,"message":"positions.Ball: y 0.2 not in [1, -]"}]}'
                echo "skate: scenario.run: errors were logged" >&2
                code=1 ;;
          *) echo "Exception in thread main"; code=1 ;;
        esac
        python3 -c 'import json, sys, time; print(json.dumps({"args": sys.argv[2:], "start": float(sys.argv[1]), "end": time.time()}))' "$start" "$@" >> "$log"
        exit $code
    """).lstrip()

    def scenario_project(self, name, files=None):
        """A project with a headless, an images and a windowed scenario, and a dist install whose skate answers test."""
        wt = self.worktree(name)
        proj = wt / "proj"
        (proj / "Scenarios").mkdir(parents=True, exist_ok=True)
        (proj / "Demo.skateproject").write_text("{}")
        for f, body in (files or {"a": {"frames": 10, "expect": {"noErrors": True}},
                                   "b": {"frames": 10, "expect": {"images": {"frames": [5]}}},
                                   "c": {"seconds": 3, "expect": {"noErrors": True}}}).items():
            (proj / "Scenarios" / f"{f}.scenario.json").write_text(json.dumps(body))
        dest = builder.dist_dir(wt)
        (dest / "bin").mkdir(parents=True, exist_ok=True)
        (dest / "bin" / "skate").write_text(self.FAKE_SKATE_TEST)
        builder.write_json(dest / "dist.json", {"head": builder.head_of(str(wt)), "installed": "2026-12-17 10:00:00"})
        return wt

    def scenario_job(self, name, *files, **spec):
        wt = self.worktree(name) if (self.trees / name / "proj").exists() else self.scenario_project(name)
        req = builder.build_request("scenario", wt, scenario={"project": "proj", "files": list(files), **spec})
        return builder.submit(self.spool, req)

    def skate_calls(self, name):
        p = self.fake_dir / f"skate-test-{name}.jsonl"
        return [json.loads(x) for x in p.read_text().splitlines()] if p.exists() else []

    def test_scenario_request_runs_no_gradle_and_is_gpu_serial_only_when_a_scenario_renders(self):
        wt = self.scenario_project("tooling")
        proj = (wt / "proj").resolve()

        def req(*files, **spec):
            return builder.build_request("scenario", wt, scenario={"project": "proj", "files": list(files), **spec})
        every = req()
        self.assertEqual(("scenario", [], []), (every["lane"], every["tasks"], every["tests"]))
        self.assertEqual([], builder.unknown_fields(every, builder.REQUEST_FIELDS))
        sc = every["scenario"]
        self.assertEqual((str(proj), [], 3, True, ["b.scenario.json"], str(builder.dist_dir(wt))),
                         (sc["project"], sc["files"], sc["count"], sc["gpu"], sc["rendering"], sc["dist"]))
        headless = req("proj/Scenarios/a.scenario.json")["scenario"]
        self.assertEqual(([str(proj / "Scenarios/a.scenario.json")], False), (headless["files"], headless["gpu"]))
        self.assertFalse(req("Scenarios/c.scenario.json")["scenario"]["gpu"], "a windowed scenario is skipped")
        self.assertTrue(req("Scenarios/c.scenario.json", windowed=True)["scenario"]["gpu"])
        self.assertNotEqual(builder.request_key(req("Scenarios/a.scenario.json")), builder.request_key(every))
        self.assertTrue(builder.gpu_bound(every) and not builder.gpu_bound({"lane": "scenario", "scenario": headless}))
        older = sorted(builder.REQUEST_FIELDS - {"scenario"})
        self.assertIn("would drop scenario", builder.server_refusal({"fields": older}, every))

    def test_scenario_request_refuses_what_it_cannot_run(self):
        wt = self.scenario_project("tooling")
        for spec, why in (({"project": "nope"}, "no project at"), ({"project": "proj", "files": ["x.scenario.json"]},
                                                                    "no scenario file x.scenario.json")):
            with self.assertRaises(ValueError) as e:
                builder.build_request("scenario", wt, scenario=spec)
            self.assertIn(why, str(e.exception))
        for kw in ({"module": "tools:cli"}, {"tests": ["a.*"]}, {"rerun": True}, {"rhi": "gl"}, {"run": {"video": True}}):
            with self.assertRaises(ValueError, msg=str(kw)):
                builder.build_request("scenario", wt, scenario={"project": "proj"}, **kw)
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, scenario={"windowed": True})
        for f in (wt / "proj/Scenarios").iterdir():
            f.unlink()
        with self.assertRaises(ValueError) as e:
            builder.build_request("scenario", wt, scenario={"project": "proj"})
        self.assertIn("has no Scenarios/**/*.scenario.json", str(e.exception))
        empty = self.worktree("render")
        (empty / "p").mkdir()
        (empty / "p/P.skateproject").write_text("{}")
        (empty / "p/Scenarios").mkdir()
        (empty / "p/Scenarios/a.scenario.json").write_text("{}")
        with self.assertRaises(ValueError) as e:
            builder.build_request("scenario", empty, scenario={"project": "p"})
        self.assertIn("run build.sh dist first", str(e.exception))

    def test_scenario_job_runs_skate_test_from_the_dist_install_and_reports_each_scenario(self):
        res, = self.run_all(self.scenario_job("tooling", "Scenarios/a.scenario.json", windowed=True))
        self.assertEqual(("passed", 0, 1), (res["status"], res["exit"], res["attempts"]), builder.format_result(res))
        self.assertEqual([], self.calls("tooling"), "no Gradle")
        proj = str((self.trees / "tooling/proj").resolve())
        call, = self.skate_calls("tooling")
        self.assertEqual(["test", proj, "Scenarios/a.scenario.json", "--windowed"], call["args"])
        rep = res["scenario"]
        self.assertEqual((2, 0, 1, False), (rep["passed"], rep["failed"], rep["skipped"], rep["gpu"]))
        self.assertEqual(rep["dist_head"], rep["worktree_head"])
        text = builder.format_result(res)
        for line in (f"scenarios: 2 passed, 0 failed, 1 skipped in", "  pass headless Scenarios/a.scenario.json",
                     "  skipped windowed Scenarios/c.scenario.json  (windowed scenario: run with windowed)",
                     "GPU-serial: no (nothing renders)", "(built from "):
            self.assertIn(line, text)
        self.assertNotIn("WARNING", text)
        self.assertIn("loading project", (self.spool / "jobs" / res["id"] / "log.txt").read_text())

    def test_nine_scenario_files_run_in_one_call_and_a_longer_list_in_several(self):
        names = [f"{'x' * 60}{i}" for i in range(9)]
        wt = self.scenario_project("tooling", {n: {"frames": 1} for n in names})
        res, = self.run_all(self.scenario_job("tooling", *(str(wt / f"proj/Scenarios/{n}.scenario.json") for n in names)))
        self.assertEqual("passed", res["status"], builder.format_result(res))
        call, = self.skate_calls("tooling")
        self.assertEqual([f"Scenarios/{n}.scenario.json" for n in names], call["args"][2:])
        with unittest.mock.patch.object(builder, "SCENARIO_ARGS_MAX", 400):
            commands = builder.scenario_commands({**self.nine_request(), "windowed": True})
        self.assertEqual([4, 4, 1], [len(c) - 5 for c in commands])  # bash skate test <project> ... --windowed
        self.assertEqual(call["args"][2:], [a for c in commands for a in c[4:-1]])
        self.setenv(FAKE_SCENARIO="fail")
        spec = self.nine_request()
        job = Path(self.tmp.name) / "job"
        job.mkdir()
        with unittest.mock.patch.object(builder, "SCENARIO_ARGS_MAX", 400), contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(1, builder.scenario_run(job, spec, wt, say=lambda m: None))
        rep = builder.read_json(job / "scenario.json")
        self.assertEqual((0, 3, 3, 3), (rep["passed"], rep["failed"], len(rep["errors"]), len(rep["scenarios"])))

    def nine_request(self):
        wt = self.trees / "tooling"
        files = [str(f) for f in sorted((wt / "proj/Scenarios").iterdir())]
        return builder.build_request("scenario", wt, scenario={"project": "proj", "files": files})["scenario"]

    def test_failed_scenario_fails_the_job_once_with_its_line_and_no_retry(self):
        os.environ["FAKE_SCENARIO"] = "fail"
        self.addCleanup(os.environ.pop, "FAKE_SCENARIO", None)
        res, = self.run_all(self.scenario_job("tooling", update_baselines=True))
        self.assertEqual(("failed", 1, 1, []), (res["status"], res["exit"], res["attempts"], res["infra"]))
        self.assertEqual("--update-baselines", self.skate_calls("tooling")[0]["args"][-1])
        text = builder.format_result(res)
        self.assertIn("FAILED Scenarios/a.scenario.json:7: positions.Ball: y 0.2 not in [1, -]", text)
        self.assertIn("GPU-serial: b.scenario.json render", text)

    def test_skate_test_without_results_fails_with_its_last_lines(self):
        os.environ["FAKE_SCENARIO"] = "crash"
        self.addCleanup(os.environ.pop, "FAKE_SCENARIO", None)
        res, = self.run_all(self.scenario_job("tooling"))
        self.assertEqual("failed", res["status"])
        self.assertIn("scenario: skate test exited with 1 and printed no scenario results: Exception in thread main",
                      builder.format_result(res))

    def test_scenario_warns_when_the_dist_is_older_than_the_worktree(self):
        wt = self.scenario_project("tooling")
        subprocess.run(["git", "-C", str(wt), "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "next",
                        "--allow-empty"], check=True)
        res, = self.run_all(self.scenario_job("tooling"))
        self.assertIn("WARNING: the dist install is from", builder.format_result(res))
        self.assertIn("run build.sh dist to test your latest commits", builder.format_result(res))

    def test_install_gone_by_the_time_the_job_runs_fails_it(self):
        job = self.scenario_job("tooling")
        shutil.rmtree(builder.dist_dir(self.trees / "tooling"))
        res, = self.run_all(job)
        self.assertEqual("failed", res["status"])
        self.assertIn("no skate CLI installed at", builder.format_result(res))

    def test_scenario_jobs_run_beside_the_gradle_slots_and_render_one_at_a_time_with_the_gpu(self):
        os.environ["FAKE_SCENARIO_SLEEP"] = "0.6"
        self.addCleanup(os.environ.pop, "FAKE_SCENARIO_SLEEP", None)
        units = [self.submit(n, plan=["hold"]) for n in ("u1", "u2", "u3")]  # every Gradle slot (3)
        headless = [self.scenario_job(n, "Scenarios/a.scenario.json") for n in ("s1", "s2", "s3")]
        self.run_until(lambda: sum(self.started(j) for j in headless) == 2)  # beside the three held unit jobs
        self.run_all(*headless)
        self.assertTrue(all(map(self.started, units)))
        self.release()
        self.run_all(*units)
        heads = [c for n in ("s1", "s2", "s3") for c in self.skate_calls(n)]
        self.assertLessEqual(self.max_overlap(heads), 2, "two scenario slots, none taken from Gradle")
        gpu = self.submit("render", "gpu", plan=["sleep 0.6"])
        rendering = self.scenario_job("r1", "Scenarios/b.scenario.json")
        self.run_all(gpu, rendering)
        self.assertEqual(1, self.max_overlap(self.calls("render") + self.skate_calls("r1")))

    def test_cancelled_scenario_job_stops_the_skate_jvm_of_its_install(self):
        os.environ["FAKE_SCENARIO_SLEEP"] = "30"
        self.addCleanup(os.environ.pop, "FAKE_SCENARIO_SLEEP", None)
        job = self.scenario_job("tooling")
        self.run_until(lambda: job in self.server.running and self.server.running[job].proc is not None)
        (self.spool / "cancel" / job).touch()
        res, = self.run_all(job)
        self.assertEqual("cancelled", res["status"])
        self.assertEqual([str(builder.dist_dir(self.trees / "tooling"))], self.kills.read_text().splitlines())

    def test_client_runs_scenarios_and_refuses_their_flags_elsewhere(self):
        self.scenario_project("tooling")
        self.assertEqual(2, self.cli("scenario").returncode)
        self.assertEqual(2, self.cli("test", "--windowed").returncode)
        r = self.cli("scenario", "nope")
        self.assertEqual(2, r.returncode)
        self.assertIn("no project at", r.stdout)
        self.start_server()
        r = self.cli("scenario", "proj", "Scenarios/a.scenario.json")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertIn("scenarios: 2 passed, 0 failed, 1 skipped", r.stdout)

    # ---- client and server processes
    def cli(self, *args, cwd=None, timeout=120):
        return subprocess.run(["bash", str(HERE / "build.sh"), *args], cwd=cwd or self.worktree("tooling"),
                              capture_output=True, text=True, timeout=timeout)

    def start_server(self):
        proc = subprocess.Popen(["bash", str(HERE / "builder.sh"), "serve"], stdout=subprocess.DEVNULL,
                                stderr=subprocess.STDOUT)
        self.addCleanup(lambda: (proc.terminate(), proc.wait()))
        self.wait_until(lambda: builder.server_alive(self.spool), "builder did not start")
        return proc

    def test_client_exits_69_when_no_builder_runs_and_queues_nothing(self):
        r = self.cli("test")
        self.assertEqual(69, r.returncode)
        self.assertIn("not running", r.stdout)
        self.assertEqual([], list((self.spool / "queue").glob("*.json")))

    def test_client_refuses_gradle_flags_and_raw_tasks(self):
        self.assertEqual(2, self.cli("test", "--stop").returncode)
        self.assertEqual(2, self.cli("test", "--no-daemon").returncode)
        r = self.cli("runGame")
        self.assertEqual(2, r.returncode)
        self.assertIn("build.sh run editor|game", r.stdout)

    def test_client_runs_a_job_end_to_end_through_the_server(self):
        self.start_server()
        self.worktree("tooling", ["fail"])
        r = self.cli("test", "--tests", "a.*")
        self.assertEqual(1, r.returncode, r.stdout)
        self.assertIn("FAILED a.FooTest > breaks(): expected: 1 but was: 2", r.stdout)
        self.assertEqual(0, self.cli("ping").returncode)
        self.assertEqual(0, self.cli("status").returncode)

    def test_client_stops_waiting_at_wait_max_and_wait_picks_the_result_up(self):
        self.start_server()
        self.worktree("tooling", ["hold"])
        r = self.cli("test", "--wait-max", "0.3")
        self.assertEqual(75, r.returncode, r.stdout)
        job = r.stdout.split()[1]
        self.assertIn(f"tools/herdr/build.sh wait {job}", r.stdout)
        self.release()
        w = self.cli("wait", job)
        self.assertEqual(0, w.returncode, w.stdout)
        self.assertIn("passed", w.stdout)

    # ---- drain and restart (TLG-126)
    def test_restart_drains_the_running_jobs_and_keeps_the_queue(self):
        first = self.submit("a", plan=["hold"])
        self.run_until(lambda: first in self.server.running)
        (self.spool / builder.RESTART_MARKER).touch()
        queued = self.submit("b")
        for _ in range(5):
            self.server.tick()
            time.sleep(0.02)
        self.assertNotIn(queued, self.server.running, "a job started while the builder drained")
        out = []
        builder.print_status(self.spool, None, out.append)
        self.assertIn("restarting", "\n".join(out))
        self.release()
        self.run_until(lambda: self.server.restart_due)
        self.assertEqual("passed", self.result(first)["status"])
        self.assertEqual("queued", builder.job_phase(self.spool, queued))
        self.assertFalse((self.spool / builder.RESTART_MARKER).exists())

    def test_request_arriving_after_the_drain_ends_waits_for_the_exec(self):
        # TLG-134: the marker is spent once the running jobs end; a request landing between that and the exec must
        # stay queued, and status must keep saying 'restarting'.
        first = self.submit("a", plan=["sleep 0.3"])
        self.run_until(lambda: first in self.server.running)
        (self.spool / builder.RESTART_MARKER).touch()
        self.run_until(lambda: self.server.restart_due)
        late = self.submit("b")
        for _ in range(3):
            self.server.tick()
        self.assertFalse((self.spool / builder.RESTART_MARKER).exists())
        self.assertEqual("queued", builder.job_phase(self.spool, late))
        self.assertTrue(builder.read_json(self.spool / "state.json")["draining"])

    def test_failed_exec_resumes_serving_and_forgets_the_restart(self):
        self.server.restart_due = True
        with unittest.mock.patch.object(builder.os, "execv", side_effect=OSError("no exec")):
            self.server.reexec()
        self.assertFalse(self.server.restart_due)
        self.assertNotIn(builder.RESTART_ENV, os.environ)
        job = self.submit("a")
        self.run_until(lambda: builder.job_phase(self.spool, job) == "done")

    def test_status_names_the_code_and_the_re_exec(self):
        state = {"pid": 7, "code_sha256": "b" * 64, "started": time.time(), "restarted": None}
        self.assertNotIn("re-exec", builder.serving_line(state))
        state["restarted"] = {"at": time.time(), "from": "a" * 64, "to": "b" * 64, "count": 2}
        line = builder.serving_line(state)
        self.assertIn("serving builder.py bbbbbbbbbbbb", line)
        self.assertIn("re-exec #2 in pid 7, from builder.py aaaaaaaaaaaa", line)
        with unittest.mock.patch.dict(os.environ, {builder.RESTART_ENV: "not json"}):
            self.assertIsNone(builder.take_restart_record())
            self.assertNotIn(builder.RESTART_ENV, os.environ)

    def test_restart_re_execs_on_the_new_builder_py_and_runs_the_kept_queue(self):
        code = Path(self.tmp.name) / "code"
        code.mkdir()
        for name in ("builder.py", "builder.sh"):
            (code / name).write_bytes((HERE / name).read_bytes())
        proc = subprocess.Popen(["bash", str(code / "builder.sh"), "serve"], stdout=subprocess.DEVNULL,
                                stderr=subprocess.STDOUT)
        self.addCleanup(lambda: (proc.terminate(), proc.wait()))
        self.wait_until(lambda: builder.server_alive(self.spool), "builder did not start")
        old = builder.read_json(self.spool / "state.json")
        first = self.submit("a", plan=["hold"])
        self.wait_until(lambda: builder.job_phase(self.spool, first) == "running", "the first job did not start")
        queued = [self.submit("a", "compile"), self.submit("a", "clean")]  # one worktree: they wait behind it
        r = subprocess.run(["bash", str(code / "builder.sh"), "restart"], capture_output=True, text=True)
        self.assertEqual(0, r.returncode, r.stdout + r.stderr)
        self.assertIn("2 queued job(s) are kept", r.stdout)
        new_code = (code / "builder.py").read_bytes() + b"\n# TLG-126: master moved on\n"
        (code / "builder.py").write_bytes(new_code)
        # TLG-134: a request arriving while the builder drains is queued, not started, and survives the exec.
        self.wait_until(lambda: (builder.read_json(self.spool / "state.json") or {}).get("draining"),
                        "the builder did not start draining")
        late = self.submit("b", "compile")
        time.sleep(0.3)
        self.assertEqual("queued", builder.job_phase(self.spool, late), "a job started while the builder drained")
        queued.append(late)
        self.release()

        def on_new_code():
            self.assertIsNone(proc.poll(), "the builder exited instead of re-executing")
            return (builder.read_json(self.spool / "state.json") or {}).get("code_sha256") == builder.code_sha256(new_code)
        self.wait_until(on_new_code, "the builder did not re-exec on the new builder.py")
        self.assertEqual("passed", self.result(first)["status"], "the restart did not wait for the running job")
        state = builder.read_json(self.spool / "state.json")
        self.assertEqual(old["pid"], state["pid"])  # exec keeps the process: herdr's builder tab stays attached
        self.assertGreater(state["started"], old["started"])
        self.assertFalse(state["draining"])
        self.assertEqual({"from": old["code_sha256"], "to": builder.code_sha256(new_code), "count": 1},
                         {k: state["restarted"][k] for k in ("from", "to", "count")})
        self.assertIn("re-exec #1", (self.spool / builder.RESTART_LOG).read_text())
        out = []
        builder.print_status(self.spool, None, out.append)
        self.assertIn(f"serving builder.py {builder.code_sha256(new_code)[:12]}", "\n".join(out))
        self.assertIn("re-exec #1", "\n".join(out))
        out = []
        for job in queued:
            self.assertEqual(0, builder.wait_for(self.spool, job, 120, out.append), out)
        self.assertFalse((self.spool / builder.RESTART_MARKER).exists())

    def test_restart_is_lead_only_and_needs_a_running_builder(self):
        r = self.cli("restart")
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("only skate-lead", r.stdout)
        r = subprocess.run(["bash", str(HERE / "builder.sh"), "restart"], capture_output=True, text=True)
        self.assertEqual(69, r.returncode, r.stdout)
        self.assertFalse((self.spool / builder.RESTART_MARKER).exists())
        self.write_state(os.getpid(), age=0)  # a builder older than TLG-126 publishes no "draining"
        r = subprocess.run(["bash", str(HERE / "builder.sh"), "restart"], capture_output=True, text=True)
        self.assertEqual(2, r.returncode, r.stdout)
        self.assertIn("predates TLG-126", r.stdout)
        self.assertFalse((self.spool / builder.RESTART_MARKER).exists())

    def test_a_restart_marker_left_from_before_a_start_is_spent(self):
        (self.spool / builder.RESTART_MARKER).touch()
        self.start_server()
        self.assertFalse((self.spool / builder.RESTART_MARKER).exists())
        self.assertEqual(0, self.cli("test").returncode)

    def test_second_builder_on_the_same_spool_refuses_to_start(self):
        self.start_server()
        r = subprocess.run(["bash", str(HERE / "builder.sh"), "serve"], capture_output=True, text=True)
        self.assertEqual(1, r.returncode)
        self.assertIn("already running", r.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
