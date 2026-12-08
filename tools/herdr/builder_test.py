#!/usr/bin/env python3
"""Offline tests of skate-builder (TLG-33) against a fake Gradle. Run: tools/herdr/builder.test.sh"""
import json
import os
import subprocess
import sys
import tempfile
import textwrap
import threading
import time
import unittest
from pathlib import Path

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import builder  # noqa: E402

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
    plan.write_text("\n".join(lines[1:]))
    start = time.time()
    def record():
        with open(state / "calls.jsonl", "a") as f:
            env = {k: os.environ[k] for k in ("SKATE_RHI", "SKATE_VK_VALIDATION", "CI", "JAVA_TOOL_OPTIONS", "WSLENV") if k in os.environ}
            f.write(json.dumps({"args": sys.argv[1:], "start": start, "end": time.time(), "action": action,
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
    }
    kind, _, arg = action.partition(" ")
    if kind == "sleep":
        time.sleep(float(arg)); record(); sys.exit(0)
    if kind == "touch":
        (wt / "tracked.txt").write_text("changed\n"); record(); sys.exit(0)
    if kind == "xml-pass":
        xml(False); record(); sys.exit(0)
    if kind == "fail":
        xml(True); print("FooTest > breaks() FAILED"); record(); sys.exit(1)
    if kind == "compile-error":
        print("e: file:///C:/x/Foo.kt:3:5 Unresolved reference: bar"); record(); sys.exit(1)
    if kind in signatures:
        print(signatures[kind]); record(); sys.exit(1)
    record(); sys.exit(0)
''').lstrip()


class BuilderTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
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
        self.env = {
            "SKATE_BUILDER_HOME": str(self.spool), "SKATE_BUILDER_GRADLE": f"{sys.executable} {fake}",
            "SKATE_BUILDER_KILL": str(kill), "FAKE_DIR": str(self.fake_dir), "SKATE_BUILDER_POLL": "0.05",
            "SKATE_BUILDER_CLIENT_POLL": "0.05", "SKATE_BUILDER_RETRY_DELAY": "0.2", "SKATE_BUILDER_SLOTS": "3",
            # The host's Vulkan layers must not change the other tests: the TLG-49 tests set it themselves.
            "SKATE_BUILDER_VK_LAYER": "1",
        }
        self.saved = {k: os.environ.get(k) for k in self.env}
        os.environ.update(self.env)
        os.environ.pop("SKATE_BUILDER_REQUESTER", None)
        for k in ("SKATE_RHI", "SKATE_VK_VALIDATION", "CI", "JAVA_TOOL_OPTIONS", "WSLENV", "VK_ADD_LAYER_PATH", "VK_LAYER_PATH"):
            if k in os.environ:
                self.saved.setdefault(k, os.environ.pop(k))
        self.server = builder.Server(self.spool, log=lambda m: None)

    def tearDown(self):
        for r in list(self.server.running.values()):
            if r.proc:
                r.proc.kill()
                r.proc.wait()
        for k, v in self.saved.items():
            if v is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = v
        self.tmp.cleanup()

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

    def run_until(self, done, timeout=20.0):
        end = time.time() + timeout
        while time.time() < end:
            self.server.tick()
            if done():
                return
            time.sleep(0.02)
        self.fail("timed out waiting for the builder")

    def run_all(self, *ids, timeout=20.0):
        self.run_until(lambda: all(self.result(i) for i in ids), timeout)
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
        for verb in ("run", "runGame", "--stop", "installDist"):
            with self.assertRaises(ValueError):
                builder.build_request(verb, wt)
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, module="app")
        with self.assertRaises(ValueError):
            builder.build_request("compile", wt, tests=["a.*"])
        with self.assertRaises(ValueError):
            builder.build_request("test", wt, tests=["a.*; rm -rf /"])

    def test_requester_and_priority_come_from_the_worktree(self):
        self.assertEqual("skate-tooling", builder.build_request("test", self.worktree("tooling"))["requester"])
        integ = builder.build_request("full", self.worktree("integration"))
        self.assertEqual(("skate-integrator", "high"), (integ["requester"], integ["priority"]))
        main = self.trees.parent / "skate"
        main.mkdir()
        self.assertEqual(("skate-lead", "high"), (builder.build_request("test", main)["requester"],
                                                  builder.build_request("test", main)["priority"]))

    def test_gradle_args_set_heap_in_process_kotlin_and_two_forks_except_for_the_full_suite(self):
        wt = self.worktree("tooling")
        args = builder.gradle_args(builder.build_request("test", wt, tests=["a.B"], rerun=True), {})
        self.assertEqual(["-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8",
                          "-Pkotlin.compiler.execution.strategy=in-process", "-Pskate.testForks=2",
                          ":test", "--tests", "a.B", "--rerun"], args)
        full = builder.gradle_args(builder.build_request("full", wt), {})
        self.assertNotIn("-Pskate.testForks=2", full)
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

    def test_client_parses_the_test_environment_options(self):
        self.start_server()
        self.worktree("tooling", ["pass"])
        r = self.cli("gpu", "--rhi", "vulkan", "--ci", "--tests", "a.*")
        self.assertEqual(0, r.returncode, r.stdout)
        self.assertEqual({"SKATE_RHI": "vulkan", "CI": "true"},
                         {k: v for k, v in self.calls("tooling")[0]["env"].items() if k != "WSLENV"})
        self.assertEqual(2, self.cli("test", "--rhi", "metal").returncode)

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
        res, = self.run_all(self.submit("tooling", plan=["pass"]))
        self.assertEqual(("passed", {}), (res["status"], {k: v for k, v in res["totals"].items() if v}))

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

    # ---- host failures
    def test_foreign_stop_is_retried_and_the_result_is_the_retry(self):
        res, = self.run_all(self.submit("tooling", plan=["stop", "pass"]))
        self.assertEqual(("passed", 2, ["stop_command_received"]), (res["status"], res["attempts"], res["infra"]))

    def test_compile_oom_is_retried_with_a_bigger_heap(self):
        res, = self.run_all(self.submit("tooling", plan=["oom", "pass"]))
        self.assertEqual(("passed", ["compile_oom"]), (res["status"], res["infra"]))
        self.assertIn("-Dorg.gradle.jvmargs=-Xmx6g -Dfile.encoding=UTF-8", self.calls("tooling")[1]["args"])

    def test_broken_compiler_is_retried_without_the_daemon(self):
        res, = self.run_all(self.submit("tooling", plan=["broken", "pass"]))
        self.assertEqual(["compiler_broken"], res["infra"])
        self.assertIn("--no-daemon", self.calls("tooling")[1]["args"])
        self.assertNotIn("--stop", self.calls("tooling")[1]["args"])

    def test_stale_classes_are_retried_after_a_clean_and_a_repeat_is_the_agents_failure(self):
        res, = self.run_all(self.submit("tooling", plan=["stale", "pass"], module="tools:cli"))
        self.assertEqual("passed", res["status"])
        self.assertEqual([":tools:cli:clean", ":tools:cli:test"], [a for a in self.calls("tooling")[1]["args"] if a.startswith(":")])
        res, = self.run_all(self.submit("tooling", plan=["stale", "stale"]))
        self.assertEqual(("failed", 1), (res["status"], res["exit"]))

    def test_locked_results_kill_the_worktrees_processes_before_the_retry(self):
        res, = self.run_all(self.submit("tooling", plan=["locked", "pass"]))
        self.assertEqual("passed", res["status"])
        self.assertIn(str(self.trees / "tooling"), self.kills.read_text())

    def test_unreachable_daemon_is_retried_after_a_delay(self):
        res, = self.run_all(self.submit("tooling", plan=["unreachable", "pass"]))
        first, second = self.calls("tooling")
        self.assertEqual("passed", res["status"])
        self.assertGreaterEqual(second["start"] - first["end"], 0.2)

    def test_host_failure_on_every_attempt_is_reported_as_infra_failed(self):
        res, = self.run_all(self.submit("tooling", plan=["stop", "oom"]))
        self.assertEqual(("infra_failed", 70, ["stop_command_received", "compile_oom"]),
                         (res["status"], res["exit"], res["infra"]))
        self.assertIn("not your code", builder.format_result(res))

    # ---- scheduling
    def test_at_most_three_unit_jobs_run_at_once(self):
        names = ["a", "b", "c", "d", "e"]
        ids = [self.submit(n, plan=["sleep 0.6"]) for n in names]
        self.run_all(*ids)
        self.assertEqual(3, self.max_overlap([c for n in names for c in self.calls(n)]))

    def test_one_job_per_requester_at_a_time(self):
        first = self.submit("tooling", plan=["sleep 0.4", "sleep 0.4"])
        second = self.submit("tooling", "compile")
        self.run_all(first, second)
        self.assertEqual(1, self.max_overlap(self.calls("tooling")))

    def test_gpu_jobs_run_one_at_a_time(self):
        ids = [self.submit(n, "gpu", plan=["sleep 0.4"]) for n in ("a", "b")]
        self.run_all(*ids)
        self.assertEqual(1, self.max_overlap(self.calls("a") + self.calls("b")))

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
        self.run_all(running, queued, timeout=10)
        self.assertEqual(["cancelled", "cancelled"], [self.result(j)["status"] for j in (running, queued)])
        self.assertIn(str(self.trees / "a"), self.kills.read_text())

    def test_run_over_the_lane_limit_is_stopped_and_reported(self):
        os.environ["SKATE_BUILDER_TIMEOUT_UNIT"] = "0.3"
        try:
            res, = self.run_all(self.submit("a", plan=["sleep 30"]), timeout=10)
        finally:
            os.environ.pop("SKATE_BUILDER_TIMEOUT_UNIT")
        self.assertEqual(("timed_out", 1), (res["status"], res["exit"]))

    def test_job_left_running_by_a_crashed_builder_is_requeued_once(self):
        job = self.submit("a", plan=["pass"])
        os.replace(self.spool / "queue" / f"{job}.json", self.spool / "running" / f"{job}.json")
        self.server.recover()
        res, = self.run_all(job)
        self.assertEqual(("passed", ["builder_restarted"]), (res["status"], res["infra"]))
        self.assertIn(str(self.trees / "a"), self.kills.read_text())

    def test_request_from_another_protocol_version_is_refused(self):
        job = self.submit("a")
        p = self.spool / "queue" / f"{job}.json"
        data = json.loads(p.read_text())
        data["v"] = 99
        p.write_text(json.dumps(data))
        res, = self.run_all(job)
        self.assertEqual(("refused", 2), (res["status"], res["exit"]))
        self.assertIn("merge master", res["note"])

    # ---- liveness (TLG-38: a busy builder is not a dead one)
    def write_state(self, pid, age):
        builder.write_json(self.spool / "state.json", {"v": 1, "pid": pid, "heartbeat": time.time() - age,
                                                       "slots": 3, "running": [], "queue": []})

    def dead_pid(self):
        p = subprocess.Popen(["true"])
        p.wait()
        return p.pid

    def test_heartbeat_stays_fresh_and_the_client_keeps_waiting_during_a_slow_tick(self):
        os.environ["SKATE_BUILDER_HEARTBEAT"] = "0.05"
        saved_stale, saved_tree = builder.HEARTBEAT_STALE_S, builder.tree_state
        builder.HEARTBEAT_STALE_S = 0.5

        def slow_tree_state(wt):  # git status on a big /mnt/c worktree
            time.sleep(1.5)
            return saved_tree(wt)
        builder.tree_state = slow_tree_state
        stop = {"flag": False}
        try:
            self.server.start_heartbeat(stop)
            job = self.submit("tooling", plan=["pass"])
            ages, codes, out = [], [], []
            sampler_stop = threading.Event()

            def sample():
                while not sampler_stop.is_set():
                    st = builder.read_json(self.spool / "state.json")
                    if st:
                        ages.append(time.time() - st["heartbeat"])
                    time.sleep(0.05)
            client = threading.Thread(target=lambda: codes.append(builder.wait_for(self.spool, job, 20, out.append)))
            sampler = threading.Thread(target=sample)
            client.start(); sampler.start()
            self.run_all(job, timeout=20)  # the main thread ticks; each tree_state call blocks it 1.5 s
            client.join(10)
            sampler_stop.set(); sampler.join()
        finally:
            stop["flag"] = True
            builder.HEARTBEAT_STALE_S, builder.tree_state = saved_stale, saved_tree
            os.environ.pop("SKATE_BUILDER_HEARTBEAT")
        self.assertEqual([0], codes, out)
        self.assertLess(max(ages), 0.5, "the heartbeat went stale while tick() was blocked")

    def test_stale_heartbeat_with_a_live_pid_is_busy_not_down(self):
        self.write_state(os.getpid(), age=60)
        self.assertEqual("busy", builder.server_health(self.spool))
        job = self.submit("tooling")
        out = []
        self.assertEqual(75, builder.wait_for(self.spool, job, 0.3, out.append), out)
        self.assertEqual(0, builder.print_status(self.spool, None, out.append))
        self.assertIn("busy: heartbeat 60 s old", out[-1])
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

    # ---- client and server processes
    def cli(self, *args, cwd=None, timeout=30):
        return subprocess.run(["bash", str(HERE / "build.sh"), *args], cwd=cwd or self.worktree("tooling"),
                              capture_output=True, text=True, timeout=timeout)

    def start_server(self):
        proc = subprocess.Popen(["bash", str(HERE / "builder.sh"), "serve"], stdout=subprocess.DEVNULL,
                                stderr=subprocess.STDOUT)
        self.addCleanup(lambda: (proc.terminate(), proc.wait()))
        end = time.time() + 10
        while not builder.server_alive(self.spool):
            self.assertLess(time.time(), end, "builder did not start")
            time.sleep(0.05)
        return proc

    def test_client_exits_69_when_no_builder_runs_and_queues_nothing(self):
        r = self.cli("test")
        self.assertEqual(69, r.returncode)
        self.assertIn("not running", r.stdout)
        self.assertEqual([], list((self.spool / "queue").glob("*.json")))

    def test_client_refuses_gradle_flags_and_raw_tasks(self):
        self.assertEqual(2, self.cli("test", "--stop").returncode)
        self.assertEqual(2, self.cli("test", "--no-daemon").returncode)
        r = self.cli("run")
        self.assertEqual(2, r.returncode)
        self.assertIn("never launch the editor", r.stdout)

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
        self.worktree("tooling", ["sleep 1.5"])
        r = self.cli("test", "--wait-max", "0.3")
        self.assertEqual(75, r.returncode, r.stdout)
        job = r.stdout.split()[1]
        self.assertIn(f"tools/herdr/build.sh wait {job}", r.stdout)
        w = self.cli("wait", job)
        self.assertEqual(0, w.returncode, w.stdout)
        self.assertIn("passed", w.stdout)

    def test_second_builder_on_the_same_spool_refuses_to_start(self):
        self.start_server()
        r = subprocess.run(["bash", str(HERE / "builder.sh"), "serve"], capture_output=True, text=True, timeout=10)
        self.assertEqual(1, r.returncode)
        self.assertIn("already running", r.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
