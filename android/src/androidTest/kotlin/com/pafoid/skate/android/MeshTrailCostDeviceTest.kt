package com.pafoid.skate.android

import android.opengl.GLES30
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.android.TrailStage.Mode
import com.pafoid.skate.engine.render.terrain.deform.MeshTrailSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeshTrailCostDeviceTest {
    private enum class Round(val off: Mode, val on: Mode, val rides: Boolean = false) {
        TRAILS(Mode.OFF, Mode.MOBILE),
        READS(Mode.MOBILE, Mode.FIVE_READS),
        RIDE(Mode.OFF, Mode.MOBILE, rides = true),
    }

    private val bench = PassCostBench("[trail-cost]", "[trail-shot]", "GeometryPass")
    private val record = bench.record

    @After
    fun tearDown() = bench.close()

    @Test
    fun trailsOnAMesh_costPerFrame_withTheMobileSettingsAgainstNoneAndAgainstFiveReads() {
        bench.requireFreeDevice()
        bench.launchShowcase()
        bench.holdDaylight()
        assertEquals("the mobile tier's window", Mode.MOBILE.texels, record.onFrame { MeshTrailSettings.windowTexels })
        val stage = record.onFrame { TrailStage(it) }
        checkModes(stage)
        record.everyFrame = { stage.frame() }
        val rounds = ROUNDS.mapIndexed { i, round ->
            bench.coolDown()
            val blocks = bench.abRound("round $i $round, off ${round.off}, on ${round.on}") { on ->
                val mode = if (on) round.on else round.off
                if (round.rides) stage.ride(mode) else stage.still(mode)
            }
            if (!round.rides) drawCosts(i, stage)
            blocks
        }
        shots(stage)
        bench.report("${rounds.sumOf { it.validPairs }} valid pairs of ${rounds.sumOf { it.count / 2 }}")
    }

    private fun checkModes(stage: TrailStage) {
        for (mode in Mode.entries) {
            show(stage, mode)
            val shown = record.onFrame { stage.showsTrails }
            assertEquals("$mode draws with the trails program", mode != Mode.OFF, shown)
        }
        val tiles = record.onFrame { stage.tiles }
        assertTrue("the grooves are pressed", tiles > 0)
        bench.report("$tiles tiles of trails")
    }

    private fun drawCosts(round: Int, stage: TrailStage) {
        for (mode in Mode.entries) {
            show(stage, mode)
            bench.reportOneDraw("round $round one geometry pass, $mode") { engine, scene ->
                engine.renderer.renderResources.renderPasses.geometry.execute(scene)
                GLES30.glFlush()
            }
        }
    }

    private fun shots(stage: TrailStage) {
        for (mode in Mode.entries) {
            show(stage, mode)
            bench.shot("$mode")
            bench.shot("$mode-close", closeUp = true)
        }
    }

    private fun show(stage: TrailStage, mode: Mode) {
        record.onFrame { stage.still(mode) }
        record.awaitFrames(PassCostBench.SETTLE_FRAMES)
    }

    private companion object {
        val ROUNDS = listOf(Round.TRAILS, Round.READS, Round.RIDE, Round.RIDE, Round.READS, Round.TRAILS)
    }
}
