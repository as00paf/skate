package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.clouds.CloudTier
import org.joml.Vector3f
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudCostDeviceTest {
    private enum class View(val pitch: Float?) { SCENE(null), HORIZON(0f), SKY(SKY_PITCH) }

    private val bench = PassCostBench("[cloud-cost]", "[cloud-shot]", "CloudCompositePass")
    private val record = bench.record
    private val clouds = CloudLayerComponent(quality = CloudQuality.FLAT, castShadows = false)
    private var sceneCamera: Transform? = null

    @After
    fun tearDown() = bench.close()

    @Test
    fun flatClouds_costPerFrame_withTheDeviceStateBesideEachBlock() {
        bench.requireFreeDevice()
        launch()
        val totals = View.entries.associateWith { ArrayList<AbBlocks>() }
        ROUNDS.forEachIndexed { i, view ->
            bench.coolDown()
            look(view)
            totals.getValue(view) += bench.abRound("round $i $view") { clouds.enabled = it }
            drawCost(i, view)
        }
        shots()
        totals.forEach { (view, rounds) ->
            bench.report("$view: ${rounds.sumOf { it.validPairs }} valid pairs of ${rounds.sumOf { it.count / 2 }}")
        }
    }

    private fun launch() {
        bench.launchShowcase()
        bench.holdDaylight()
        record.onFrame { engine ->
            checkNotNull(engine.sceneManager.currentScene).addComponent(clouds)
            sceneCamera = engine.cameraManager.transform
        }
        record.await("the cloud textures") { record.onFrame { it.renderer.renderResources.renderPasses.clouds.drew } }
        val tier = record.onFrame { it.renderer.renderResources.renderPasses.clouds.tier }
        assertEquals(CloudTier.FLAT, tier)
        Thread.sleep(FADE_MS)
    }

    private fun look(view: View) = record.onFrame { engine ->
        val scene = checkNotNull(sceneCamera)
        engine.cameraManager.transform = view.pitch?.let { pitch ->
            Transform(translation = scene.worldMatrix.getTranslation(Vector3f())).apply {
                setEulerDegrees(pitch, 0f, 0f)
                worldMatrix.translationRotateScale(translation, orientation, scale)
            }
        } ?: scene
    }

    private fun drawCost(round: Int, view: View) {
        for (coverage in listOf(clouds.coverage, 1f)) {
            val before = clouds.coverage
            record.onFrame { clouds.coverage = coverage }
            bench.reportOneDraw("round $round $view one draw, coverage $coverage") { engine, scene ->
                val pass = engine.renderer.renderResources.renderPasses.clouds
                pass.execute(scene)
                assertTrue("the pass draws", pass.drew)
            }
            record.onFrame { clouds.coverage = before }
        }
    }

    private fun shots() {
        for (view in View.entries) {
            look(view)
            for (on in listOf(true, false)) {
                record.onFrame { clouds.enabled = on }
                bench.shot("$view-${if (on) "on" else "off"}")
            }
        }
    }

    private companion object {
        val ROUNDS = listOf(View.SCENE, View.HORIZON, View.SKY, View.SKY, View.HORIZON, View.SCENE)
        const val FADE_MS = 1_500L
        const val SKY_PITCH = -40f
    }
}
