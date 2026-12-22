package com.pafoid.skate.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FpsPreconditionsTest {
    private val preconditions = FpsPreconditions(OWN)
    private val ready = DeviceConditions(thermalStatus = 0, powerSave = false, charging = false, foreground = OWN)

    @Test
    fun coolPhoneWithoutPowerSaveAndOurAppInFront_hasNoProblem() {
        assertEquals(emptyList<String>(), preconditions.problems(ready))
        assertEquals(emptyList<String>(), preconditions.problems(ready.copy(foreground = null)))
    }

    @Test
    fun aChargingPhone_isBusy() {
        assertEquals(listOf(FpsPreconditions.CHARGING), preconditions.problems(ready.copy(charging = true)))
    }

    @Test
    fun eachPrecondition_isReportedWithItsReason() {
        val hot = DeviceConditions(thermalStatus = 1, powerSave = true, charging = true, foreground = OTHER)
        val problems = preconditions.problems(hot)
        assertEquals(4, problems.size)
        assertTrue(problems[0], problems[0].startsWith("thermal status 1"))
        assertEquals("battery saver on", problems[1])
        assertEquals(FpsPreconditions.CHARGING, problems[2])
        assertEquals("$OTHER in front instead of $OWN", problems[3])
    }

    @Test
    fun awaitReady_waitsForThePhoneToCool() {
        val clock = Clock()
        val readings = ArrayDeque(listOf(2, 1, 0))
        val problems = clock.awaitReady(60_000) { ready.copy(thermalStatus = readings.removeFirst()) }
        assertEquals(emptyList<String>(), problems)
        assertEquals(10_000L, clock.time)
    }

    @Test
    fun awaitReady_givesUpAfterTheTimeout_withTheReason() {
        val clock = Clock()
        val problems = clock.awaitReady(12_000) { ready.copy(thermalStatus = 1) }
        assertEquals(1, problems.size)
        assertTrue(problems[0], problems[0].startsWith("thermal status 1"))
        assertEquals(15_000L, clock.time)
    }

    @Test
    fun awaitReady_doesNotWaitOnBatterySaver() {
        val clock = Clock()
        val problems = clock.awaitReady(60_000) { ready.copy(thermalStatus = 1, powerSave = true) }
        assertEquals(2, problems.size)
        assertEquals(0L, clock.time)
    }

    @Test
    fun awaitReady_doesNotWaitOnCharging() {
        val clock = Clock()
        val problems = clock.awaitReady(60_000) { ready.copy(charging = true) }
        assertEquals(listOf(FpsPreconditions.CHARGING), problems)
        assertEquals(0L, clock.time)
    }

    @Test
    fun aRunWhereEverySampleIsReady_isValid() {
        val run = preconditions.run()
        repeat(3) { run.sample(ready.copy(foreground = if (it == 1) null else OWN)) }
        assertTrue(run.valid)
        assertEquals(emptyList<String>(), run.invalidReasons)
        assertEquals(3, run.samples)
    }

    @Test
    fun aRunThatWarmsUp_isInvalid_andReportsItsHottestStatusOnce() {
        val run = preconditions.run()
        listOf(0, 1, 2, 1).forEach { run.sample(ready.copy(thermalStatus = it, charging = it == 2)) }
        assertFalse(run.valid)
        val expected = listOf("thermal status reached 2 (throttled; 0 needed)", FpsPreconditions.CHARGING)
        assertEquals(expected, run.invalidReasons)
        assertTrue("charging during the run is recorded", run.charging)
        assertEquals(2, run.maxThermalStatus)
    }

    @Test
    fun aRunWhileCharging_isInvalid_evenWhenEverythingElseIsReady() {
        val run = preconditions.run()
        repeat(3) { run.sample(ready.copy(charging = it == 1)) }
        assertFalse(run.valid)
        assertEquals(listOf(FpsPreconditions.CHARGING), run.invalidReasons)
    }

    @Test
    fun aRunWithAnotherAppInFront_isInvalid() {
        val run = preconditions.run()
        run.sample(ready)
        run.sample(ready.copy(foreground = OTHER))
        run.sample(ready.copy(foreground = null))
        assertEquals(listOf("$OTHER in front instead of $OWN"), run.invalidReasons)
        assertEquals("the last package read", OTHER, run.foreground)
    }

    @Test
    fun aRunWithoutSamples_isInvalid() {
        val run = preconditions.run()
        assertFalse(run.valid)
        assertEquals(listOf("the device state was not sampled"), run.invalidReasons)
    }

    @Test
    fun foregroundPackage_readsTheTopResumedActivity() {
        val dumpsys = """
            ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
            Display #0 (activities from top to bottom):
              * Task{9f1c2 #42 type=standard A=10234:com.pafoid.skate.android}
                  * ActivityRecord{1a2b3c u0 com.pafoid.skate.android/.PlayerActivity t42}
              * Task{77aa1 #1 type=home}
                  * ActivityRecord{4d5e6f u0 com.google.android.apps.nexuslauncher/.NexusLauncherActivity t1}
              ResumedActivity: ActivityRecord{1a2b3c u0 com.pafoid.skate.android/.PlayerActivity t42}
              topResumedActivity=ActivityRecord{1a2b3c u0 com.pafoid.skate.android/.PlayerActivity t42}
        """.trimIndent()
        assertEquals(OWN, FpsPreconditions.foregroundPackage(dumpsys))
    }

    @Test
    fun foregroundPackage_fallsBackToTheResumedActivityLine() {
        val record = "ActivityRecord{abc u0 $OTHER/.Main t3}"
        assertEquals(OTHER, FpsPreconditions.foregroundPackage("  mResumedActivity: $record\n"))
        assertEquals(OTHER, FpsPreconditions.foregroundPackage("  ResumedActivity: $record\n"))
    }

    @Test
    fun foregroundPackage_isNothingResumed_whenNoneIsOrTheFormatIsUnknown() {
        val none = FpsPreconditions.foregroundPackage(
            "Display #0 (activities from top to bottom):\n  topResumedActivity=null\n",
        )
        assertEquals(FpsPreconditions.NOTHING_RESUMED, none)
        assertEquals(FpsPreconditions.NOTHING_RESUMED, FpsPreconditions.foregroundPackage("some future format"))
        val expected = listOf("no activity in front (expected $OWN)")
        assertEquals(expected, preconditions.problems(ready.copy(foreground = none)))
    }

    @Test
    fun aRunWithAVideoInPictureInPicture_isInvalid_thoughOurAppIsInFront() {
        val run = preconditions.run()
        run.sample(ready.copy(pinned = listOf(OTHER)))
        run.sample(ready)
        assertEquals(listOf("$OTHER in picture-in-picture over $OWN"), run.invalidReasons)
    }

    @Test
    fun pinnedPackages_readsTasksInPinnedMode() {
        val shown = "visible=true visibleRequested=true"
        val dumpsys = """
            Display #0 (activities from top to bottom):
              * Task{ddbca42 #51047 type=standard A=10209:$OTHER U=0 $shown mode=pinned translucent=false sz=1}
              * Task{9f1c2 #42 type=standard A=10234:$OWN U=0 $shown mode=fullscreen translucent=false sz=1}
              topResumedActivity=ActivityRecord{1a2b3c u0 $OWN/.PlayerActivity t42}
        """.trimIndent()
        assertEquals(listOf(OTHER), FpsPreconditions.pinnedPackages(dumpsys))
        assertEquals(OWN, FpsPreconditions.foregroundPackage(dumpsys))
        val unpinned = dumpsys.replace("mode=pinned", "mode=fullscreen")
        assertEquals(emptyList<String>(), FpsPreconditions.pinnedPackages(unpinned))
    }

    private class Clock {
        var time = 0L
        fun now() = time
        fun sleep(ms: Long) { time += ms }
    }

    private fun Clock.awaitReady(timeoutMs: Long, read: () -> DeviceConditions) =
        preconditions.awaitReady(read, timeoutMs, 5_000, this::now, this::sleep)

    private companion object {
        const val OWN = "com.pafoid.skate.android"
        const val OTHER = "com.google.android.youtube"
    }
}
