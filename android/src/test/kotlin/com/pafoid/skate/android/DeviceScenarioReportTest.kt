package com.pafoid.skate.android

import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.input.TimelineAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceScenarioReportTest {
    private val ready = DeviceConditions(thermalStatus = 0, powerSave = false, charging = false, foreground = OWN)

    @Test
    fun aRunWhileCharging_isMarkedFpsNotValid_andItsFpsCheckIsSkipped() {
        val report = report(scenario("""{"seconds": 15, "expect": {"fpsLow1": 30}}"""), ready.copy(charging = true))
        assertFalse(report.fpsValid)
        assertTrue("skipped, not failed", report.passed)
        val lines = report.lines
        assertTrue(lines[1], lines[1].contains("charging yes"))
        assertTrue(lines[2], lines[2].endsWith("fps not valid: ${FpsPreconditions.CHARGING}"))
        assertEquals("$TAG check fpsLow1 >= 30.0: skipped (fps not valid)", lines[3])
    }

    @Test
    fun aQuietPhone_checksItsLowFps() {
        val scenario = scenario("""{"seconds": 15, "expect": {"fpsLow1": 30}}""")
        val pass = report(scenario, ready, rates(60.0))
        assertTrue(pass.fpsValid)
        assertTrue(pass.passed)
        assertTrue(pass.lines[2], pass.lines[2].endsWith("fps valid"))
        val device = "charging no, thermal status max 0, battery saver off, in front $OWN"
        assertTrue(pass.lines[1], pass.lines[1].contains(device))
        val fail = report(scenario, ready, rates(20.0))
        assertFalse(fail.passed)
        assertEquals("$TAG check fpsLow1 >= 30.0: FAIL: fps.low1 20.0 < 30.0", fail.lines[3])
        assertTrue(fail.lines[0], fail.lines[0].endsWith(": FAIL"))
    }

    @Test
    fun eachBusyState_isAReasonTheFpsIsNotValid() {
        val scenario = scenario("""{"seconds": 1}""")
        val busy = ready.copy(thermalStatus = 2, powerSave = true, foreground = OTHER)
        val report = report(scenario, busy)
        assertEquals(3, report.fpsInvalidReasons.size)
        assertTrue(report.lines[1], report.lines[1].contains("thermal status max 2, battery saver on, in front $OTHER"))
        val emulator = report(scenario, ready, gles32 = false)
        assertEquals(listOf("GL ES 3.0 (not 3.2 hardware)"), emulator.fpsInvalidReasons)
    }

    @Test
    fun logs_failNoErrorsAndAnswerPassTexts() {
        val scenario = scenario("""{"seconds": 1, "expect": {"pass": ["TEST Jump", "TEST Land"]}}""")
        val logs = listOf(
            LogEntry("TEST Jump: PASS"),
            LogEntry("Script crashed\n  at Foo", LogLevel.ERROR),
            LogEntry("TEST Land: FAIL"),
        )
        val report = report(scenario, ready, logs = logs)
        assertFalse(report.passed)
        val checks = report.checks.associate { it.label to it.status }
        assertEquals(DeviceScenarioReport.Status.FAIL, checks["noErrors"])
        assertEquals(DeviceScenarioReport.Status.PASS, checks["pass \"TEST Jump\""])
        assertEquals(DeviceScenarioReport.Status.FAIL, checks["pass \"TEST Land\""])
        assertTrue(report.lines.contains("$TAG check noErrors: FAIL: 2 error line(s), first: Script crashed"))
        val quiet = scenario("""{"seconds": 1, "expect": {"noErrors": false}}""")
        assertTrue(report(quiet, ready, logs = logs).passed)
    }

    @Test
    fun aRunThatDidNotPlay_fails() {
        val scenario = scenario("""{"seconds": 1, "expect": {"fpsLow1": 30}}""")
        val report = DeviceScenarioReport(
            scenario, FILE, FpsPreconditions(OWN).run(), null, "3.2", true, emptyList(), "no frame within 300 s",
        )
        assertFalse(report.passed)
        assertTrue(report.lines.contains("$TAG check play: FAIL: no frame within 300 s"))
        assertTrue(report.lines.contains("$TAG check fpsLow1 >= 30.0: FAIL: no frames recorded"))
        assertTrue(report.lines[2], report.lines[2].contains("the device state was not sampled"))
    }

    @Test
    fun unknownActions_failTheRun() {
        val run = FpsPreconditions(OWN).run().apply { sample(ready) }
        val scenario = scenario("""{"seconds": 1}""")
        val report =
            DeviceScenarioReport(scenario, FILE, run, rates(45.0), "3.2", true, emptyList(), null, listOf("Jupm"))
        assertFalse(report.passed)
        assertTrue(report.lines.contains("$TAG check input: FAIL: unknown actions: Jupm"))
    }

    @Test
    fun aScenario_readsItsWindowedKeys_andListsItsHeadlessOnes() {
        val text = """
            {"name": "Jump", "scene": "Park", "seconds": 4, "dt": 0.016, "track": ["Player"], "input": "jump.jsonl",
             "expect": {"fpsLow1": 25, "noErrors": false, "pass": ["TEST Jump"], "positions": {}, "images": {}}}
        """.trimIndent()
        val scenario = DeviceScenario.parse(text, "Scenarios/jump.scenario.json") {
            if (it == "jump.jsonl") """{"t": 0.5, "action": "Jump", "tap": true}""" else null
        }
        assertEquals("Jump", scenario.name)
        assertEquals("Park", scenario.scene)
        assertEquals(4.0, scenario.seconds, 0.0)
        assertEquals(TimelineAt.Seconds(0.5f), scenario.input!!.events.single().at)
        assertEquals(25.0, scenario.fpsLow1!!, 0.0)
        assertFalse(scenario.noErrors)
        assertEquals(listOf("TEST Jump"), scenario.pass)
        assertEquals(listOf("dt", "track", "expect.positions", "expect.images"), scenario.skipped)
        val lines = report(scenario, ready).lines
        assertTrue(lines.contains("$TAG skipped expect.images: headless only"))
    }

    @Test
    fun aScenario_defaultsItsNameAndChecks_andTakesAnInlineTimeline() {
        val scenario = DeviceScenario.parse(
            """{"seconds": 2, "input": [{"t": 1, "action": "Jump", "press": true}]}""",
            "Scenarios/idle.scenario.json",
        ) { null }
        assertEquals("idle", scenario.name)
        assertNull(scenario.scene)
        assertTrue(scenario.noErrors)
        assertNull(scenario.fpsLow1)
        assertEquals(1, scenario.input!!.events.size)
    }

    @Test
    fun scenariosADeviceCannotPlay_nameTheKey() {
        fun error(text: String) = assertThrows(DeviceScenarioException::class.java) {
            DeviceScenario.parse(text, FILE) { null }
        }.message!!
        assertTrue(error("""{"frames": 60}""").contains("'frames' is a headless scenario"))
        assertTrue(error("""{"frames": 60, "seconds": 1}""").contains("exclude each other"))
        assertTrue(error("""{"seconds": 0}""").contains("'seconds' must be above 0"))
        assertTrue(error("""{"seconds": 121}""").contains("at most 120"))
        assertTrue(error("""{"seconds": 1, "secnds": 2}""").contains("unknown key 'secnds'"))
        assertTrue(error("""{"seconds": 1, "expect": {"fps": 2}}""").contains("unknown expectation 'fps'"))
        assertTrue(error("""{"seconds": 1, "input": "missing.jsonl"}""").contains("no input timeline 'missing.jsonl'"))
        val byFrame = """{"seconds": 1, "input": [{"frame": 3, "action": "Jump", "tap": true}]}"""
        assertTrue(error(byFrame).contains("in seconds"))
        assertTrue(error("""{"seconds": "1"}""").contains("'seconds' is a number"))
        assertTrue(error("""[1]""").contains("a JSON object"))
        assertTrue(error("""{""").contains("not valid JSON"))
    }

    @Test
    fun frameRates_areTheAverageAndTheSlowestPercent() {
        // 99 frames of 10 ms and one of 50 ms: 1% of 100 intervals is the one slow frame
        val times = LongArray(101)
        for (i in 1..100) times[i] = times[i - 1] + if (i == 50) 50_000_000L else 10_000_000L
        val rates = FrameRates.of(times, 101)!!
        assertEquals(100, rates.frames)
        assertEquals(1.04, rates.seconds, 1e-9)
        assertEquals(100 / 1.04, rates.avg, 1e-9)
        assertEquals(20.0, rates.low1, 1e-9)
        assertNull(FrameRates.of(times, 1))
    }

    private fun scenario(text: String) = DeviceScenario.parse(text, FILE) { null }

    private fun rates(low1: Double) = FrameRates(60.0, low1, 900, 15.0)

    private fun report(
        scenario: DeviceScenario,
        conditions: DeviceConditions,
        rates: FrameRates = rates(45.0),
        gles32: Boolean = true,
        logs: List<LogEntry> = emptyList(),
    ): DeviceScenarioReport {
        val run = FpsPreconditions(OWN).run()
        run.sample(conditions)
        return DeviceScenarioReport(scenario, FILE, run, rates, if (gles32) "3.2" else "3.0", gles32, logs)
    }

    private companion object {
        const val OWN = "com.pafoid.skate.player"
        const val OTHER = "com.google.android.youtube"
        const val FILE = "Scenarios/test.scenario.json"
        const val TAG = DeviceScenarioReport.TAG
    }
}
