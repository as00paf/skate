package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.scripting.ReplayRig
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayReplayTest {
    private val rig = ReplayRig(LuaScriptHost(), "idle.lua", "")
    private val notices = ArrayList<PlayReplay.Notice>()
    private var playing = true
    private val options = ReplayOptions(exportSeconds = 2f, preset = VideoPreset.SMALL, hud = true)
    private val replay = PlayReplay({ rig.requests }, { options }, { playing }, notices::add)

    @AfterEach
    fun close() = rig.close()

    @Test
    fun Export_TakesTheLastSeconds_AndSaysWhereTheVideoIs_ThenTheGameGoesOn() {
        rig.run(SECOND * 5)
        assertTrue(replay.canExport)
        replay.toggleExport()
        rig.run(2)
        assertTrue(replay.isExporting)
        assertFalse(replay.canExport)
        val clip = requireNotNull(rig.scene.replay) { "not in replay mode" }
        val start = clip.inMark - clip.startTime
        assertEquals(clip.endTime - clip.startTime - 2.0, start, 0.05)
        assertEquals(clip.endTime, clip.outMark, 0.05)
        rig.run(SECOND)

        assertFalse(replay.isExporting)
        val request = rig.passes.requests.single()
        assertEquals(720, request.video.height)
        assertTrue(request.ui)
        val saved = notices.last()
        assertEquals("toast.replay.saved", saved.key)
        assertTrue(saved.args.single().toString().endsWith(rig.videos.single()))
        assertNull(rig.scene.replay)
        val x = rig.walked.translation.x
        rig.run(SECOND)
        assertTrue(rig.walked.translation.x > x)
    }

    @Test
    fun ASecondPress_CancelsTheExport_AndLeavesNoFile() {
        rig.run(SECOND * 3)
        replay.toggleExport()
        rig.run(2)
        replay.toggleExport()
        rig.run(2)
        assertFalse(replay.isExporting)
        assertEquals("toast.replay.cancelled", notices.last().key)
        assertEquals(emptyList(), rig.videos)
        assertTrue(replay.canExport)
    }

    @Test
    fun AFullDisk_IsReportedAsAnError() {
        rig.run(SECOND * 3)
        rig.freeBytes = 0
        replay.toggleExport()
        rig.run(SECOND)
        assertEquals("toast.replay.no_space", notices.last().key)
        assertTrue(notices.last().error)
    }

    private companion object {
        const val SECOND = 60
    }
}
