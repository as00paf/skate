package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptReplayVideo
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScriptReplayTest {
    private class Director : Script, ScriptHost {
        lateinit var ctx: ScriptContext
        var updates = 0

        override val language = ScriptLanguage.KOTLIN
        override val fileExtensions = setOf("kts")

        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = this@Director
        })

        override fun onCreate(ctx: ScriptContext) {
            this.ctx = ctx
        }

        override fun onUpdate(ctx: ScriptContext, dt: Float) {
            updates++
        }
    }

    private val director = Director()
    private val rig by lazy { ReplayRig(director, "Director.kts", "") }
    private val replay get() = director.ctx.replay
    private val results = ArrayList<ScriptReplayVideo>()
    private val codes get() = results.map { it.code }

    @AfterTest
    fun cleanUp() = rig.close()

    private fun export(start: Float = 0f) = replay.export(start = start) { results += it }

    @Test
    fun Kotlin_ExportsCancelsAndOpensTheReplay() =
        ReplayScriptScenario(KotlinScriptHost(), "Director.kts", ReplayScriptScenario.KOTLIN).run()

    @Test
    fun Lua_ExportsCancelsAndOpensTheReplay() =
        ReplayScriptScenario(LuaScriptHost(), "Director.lua", ReplayScriptScenario.LUA).run()

    @Test
    fun ASceneWithoutAReplay_AnswersClearly() {
        ReplayRig(director, "Director.kts", "", records = false).use { silent ->
            silent.run(60)
            assertFalse(replay.isAvailable)
            assertEquals(0f, replay.seconds)
            assertFalse(replay.open())
            assertFalse(replay.cancel())
            export()
            assertEquals(emptyList(), codes, "the answer comes later")
            silent.run(1)
            assertEquals(listOf("no_replay"), codes)
        }
    }

    @Test
    fun APlatformWithoutAnEncoder_StillOpensTheScreen() {
        rig.passes.isAvailable = false
        rig.run(60)
        assertFalse(replay.canExport)
        export()
        rig.run(1)
        assertEquals(listOf("unsupported"), codes)
        assertNull(rig.scene.replay)
        assertTrue(replay.open())
        rig.run(1)
        assertTrue(rig.screen.isOpen)
        assertTrue(replay.isOpen)
    }

    @Test
    fun ASecondExport_OrOneOverTheReplayScreen_IsBusy() {
        rig.run(60)
        export()
        export()
        assertFalse(replay.open(), "no screen over an export")
        rig.run(2)
        assertEquals(listOf("busy"), codes)
        rig.run(20)
        assertEquals(listOf("busy", "saved"), codes)

        replay.open()
        rig.run(2)
        export()
        rig.run(1)
        assertEquals(listOf("busy", "saved", "busy"), codes)
    }

    @Test
    fun AFullDisk_SaysHowMuchSpaceIsMissing() {
        rig.run(60)
        rig.freeBytes = 3_500_000
        export()
        rig.run(10)
        val video = results.single()
        assertEquals("not_enough_space", video.code)
        assertFalse(video.ok)
        assertEquals(3, video.freeMegabytes)
        assertTrue(video.neededMegabytes > 3)
        assertNull(rig.scene.replay, "the game goes on")
    }

    @Test
    fun ADiskThatFillsUp_AndAnyOtherFailure_HaveTheirCodes() {
        rig.run(60)
        rig.passes.onStep = {
            if (rig.freeBytes == 0L) throw IOException("no space left")
            rig.freeBytes = 0
        }
        export()
        rig.run(10)
        rig.freeBytes = Long.MAX_VALUE
        rig.passes.onStep = { error("the encoder stopped") }
        export()
        rig.run(10)
        assertEquals(listOf("disk_full", "failed"), codes)
        assertEquals(emptyList(), rig.videos)
    }

    @Test
    fun ScriptsStandStill_WhileAReplayShows_AndTheScreenReturnsToTheGame() {
        rig.run(60)
        val live = rig.walked.translation.x
        replay.open()
        rig.run(1)
        val updates = director.updates
        rig.run(10)
        assertEquals(updates, director.updates)

        rig.screen.close()
        rig.run(3)
        assertFalse(rig.pause.isOpen, "it was not opened from the pause menu")
        assertFalse(rig.manager.paused)
        assertTrue(director.updates > updates)
        assertTrue(rig.walked.translation.x > live)
    }

    @Test
    fun OpeningFromTheGamesOwnPause_KeepsItPaused() {
        rig.run(60)
        rig.manager.paused = true
        replay.open()
        rig.run(2)
        assertTrue(rig.screen.isOpen)
        rig.screen.close()
        rig.run(2)
        assertTrue(rig.manager.paused)
        assertFalse(rig.pause.isOpen)
    }

    @Test
    fun ThePauseMenu_CannotOpenTheReplay_DuringAnExport() {
        rig.run(60)
        export()
        rig.run(2)
        assertTrue(rig.video.isRunning)
        assertFalse(rig.screen.isAvailable)
        rig.screen.open()
        assertFalse(rig.screen.isOpen)
        assertTrue(replay.isExporting)
    }

    @Test
    fun LeavingTheScene_StopsTheExport_AndLeavesNoFile() {
        rig.run(60)
        export()
        rig.run(3)
        assertNotNull(rig.scene.replay)
        rig.manager.loadScene(rig.level("Director.kts"))
        rig.run(2)
        assertFalse(rig.video.isRunning)
        assertFalse(rig.requests.isExporting)
        assertNull(rig.scene.replay)
        assertEquals(emptyList(), rig.videos)
        assertEquals(emptyList(), codes, "the script that asked is gone")
    }

    @Test
    fun StoppingPlay_StopsTheExport() {
        rig.run(60)
        export()
        rig.run(3)
        rig.scene.isRunning = false
        rig.run(2)
        assertFalse(rig.requests.isExporting)
        assertNull(rig.scene.replay)
        assertEquals(emptyList(), rig.videos)
    }
}
