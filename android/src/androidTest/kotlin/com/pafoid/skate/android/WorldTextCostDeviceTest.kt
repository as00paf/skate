package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.render.text.WorldTextComponent
import org.joml.Vector3f
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorldTextCostDeviceTest {
    private val bench = PassCostBench("[text-cost]", "[text-shot]", "WorldTextPass")
    private val record = bench.record
    private val labels = GameObject("labels")

    @After
    fun tearDown() = bench.close()

    @Test
    fun thirtyLabelsOfFifteenCharacters_costPerFrame_withTheDeviceStateBesideEachBlock() {
        bench.requireFreeDevice()
        bench.launchShowcase()
        bench.holdDaylight()
        record.onFrame(::addLabels)
        record.awaitFrames(PassCostBench.SETTLE_FRAMES)
        assertEquals("30 labels of one font draw at once", 1, draws())
        val rounds = List(ROUNDS) { round ->
            bench.coolDown()
            val blocks = bench.abRound("round $round") { labels.isVisible = it }
            bench.reportOneDraw("round $round one draw") { engine, scene ->
                engine.renderer.renderResources.renderPasses.worldText.execute(scene)
            }
            blocks
        }
        bench.shot("on")
        record.onFrame { labels.isVisible = false }
        bench.shot("off")
        assertEquals("hidden labels draw nothing", 0, draws())
        bench.report("${rounds.sumOf { it.validPairs }} valid pairs of ${rounds.sumOf { it.count / 2 }}")
    }

    private fun draws(): Int = record.onFrame { it.renderer.renderResources.renderPasses.worldText.draws }

    private fun addLabels(engine: Engine) {
        val scene = checkNotNull(engine.sceneManager.currentScene)
        scene.getAllComponents<WorldTextComponent>().forEach { it.enabled = false }
        val eye = engine.cameraManager.transform.worldMatrix.getTranslation(Vector3f()).add(0f, ABOVE_METRES, 0f)
        engine.cameraManager.transform = Transform(translation = eye).apply {
            worldMatrix.translationRotateScale(translation, orientation, scale)
        }
        labels.addComponent(Transform())
        for (i in 0 until LABELS) {
            val column = i % COLUMNS - (COLUMNS - 1) / 2f
            val row = i / COLUMNS - (LABELS / COLUMNS - 1) / 2f
            val at = Vector3f(eye).add(column * COLUMN_METRES, row * ROW_METRES, -DISTANCE_METRES)
            labels.addChild(
                GameObject("label $i")
                    .addComponent(Transform(translation = at))
                    .addComponent(WorldTextComponent(text = TEXT, size = SIZE_METRES)),
            )
        }
        scene.addChild(labels)
    }

    private companion object {
        const val TEXT = "fifteen letters"
        const val LABELS = 30
        const val COLUMNS = 3
        const val COLUMN_METRES = 6f
        const val ROW_METRES = 0.6f
        const val SIZE_METRES = 0.5f
        const val DISTANCE_METRES = 12f
        const val ABOVE_METRES = 30f
        const val ROUNDS = 4
    }
}
