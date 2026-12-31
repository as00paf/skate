package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShadowCostDeviceTest {
    private enum class View { SCENE, FLOOR }

    private val bench = PassCostBench("[shadow-cost]", "[shadow-shot]", "ShadowPass")
    private val record = bench.record
    private val depth = ShadowDepthSwitch()
    private val stage = GameObject("floor stage")
    private var sceneCamera: Transform? = null
    private var floorCamera: Transform? = null

    @After
    fun tearDown() = bench.close()

    @Test
    fun shadowDepthPerPixel_againstPerVertex_costPerFrame_withTheDeviceStateBesideEachBlock() {
        bench.requireFreeDevice()
        bench.launchShowcase()
        record.onFrame(::addStage)
        record.awaitFrames(PassCostBench.SETTLE_FRAMES)
        look(View.FLOOR)
        record.awaitFrames(PassCostBench.SETTLE_FRAMES)
        record.onFrame { depth.findPrograms() }
        bench.report("programs: ${depth.names}")
        look(View.SCENE)
        record.awaitFrames(PassCostBench.SETTLE_FRAMES)
        reportNaturalRedraws()
        bench.holdDaylight()
        record.everyFrame = depth::forceRedraw
        val rounds = ROUNDS.mapIndexed { i, view ->
            bench.coolDown()
            look(view)
            val blocks = bench.abRound("round $i $view per pixel") { depth.perPixel(it) }
            for (perPixel in listOf(false, true)) {
                record.onFrame { depth.perPixel(perPixel) }
                bench.reportOneDraw("round $i $view one draw, ${name(perPixel)}") { engine, scene ->
                    depth.forceRedraw(engine)
                    depth.shadowPass(engine).execute(scene)
                }
            }
            blocks
        }
        shots()
        bench.report("${rounds.sumOf { it.validPairs }} valid pairs of ${rounds.sumOf { it.count / 2 }}")
    }

    private fun reportNaturalRedraws() {
        val layers = List(REDRAW_FRAMES) { record.onFrame { depth.shadowPass(it).layersRendered } }
        bench.report("the scene itself redraws its cascade in ${layers.count { it > 0 }} of $REDRAW_FRAMES frames")
    }

    private fun shots() {
        for (view in View.entries) {
            look(view)
            for (perPixel in listOf(false, true)) {
                record.onFrame { depth.perPixel(perPixel) }
                bench.shot("$view-${name(perPixel).replace(' ', '-')}")
            }
        }
    }

    private fun look(view: View) = record.onFrame {
        stage.isVisible = view == View.FLOOR
        it.cameraManager.transform = checkNotNull(if (view == View.FLOOR) floorCamera else sceneCamera)
    }

    private fun addStage(engine: Engine) {
        val scene = engine.cameraManager.transform.also { sceneCamera = it }
        val floor = scene.worldMatrix.getTranslation(Vector3f()).add(0f, FLOOR_ABOVE_SCENE, 0f)
        floorCamera = Transform(translation = Vector3f(floor).add(0f, EYE_HEIGHT, 0f)).apply {
            setEulerDegrees(LOOK_DOWN, 0f, 0f)
            worldMatrix.translationRotateScale(translation, orientation, scale)
        }
        stage.addComponent(Transform())
        box(engine, Vector3f(floor).add(FLOOR_OFF_CENTRE, -0.5f, 0f), Vector3f(FLOOR_SIZE, 1f, FLOOR_SIZE))
        box(engine, Vector3f(floor).add(0f, 1f, -BOX_AHEAD), Vector3f(1f, 2f, 1f))
        stage.isVisible = false
        checkNotNull(engine.sceneManager.currentScene).addChild(stage)
    }

    private fun box(engine: Engine, at: Vector3f, size: Vector3f) {
        val material = Material(baseColor = Vector4f(0.5f, 0.5f, 0.5f, 1f), roughnessFactor = 0.9f)
        stage.addChild(
            GameObject("box")
                .addComponent(Transform(translation = at, scale = size.div(CUBE_SIZE)))
                .addComponent(RenderComponent(engine.assetsManager.loadModel(EngineDefaults.Models.CUBE), material)),
        )
    }

    private companion object {
        val ROUNDS = listOf(View.SCENE, View.FLOOR, View.FLOOR, View.SCENE)
        const val REDRAW_FRAMES = 60
        const val FLOOR_ABOVE_SCENE = 80f
        const val EYE_HEIGHT = 6f
        const val LOOK_DOWN = 30f
        const val FLOOR_SIZE = 4000f
        const val FLOOR_OFF_CENTRE = 900f
        const val BOX_AHEAD = 10f
        const val CUBE_SIZE = 2f

        fun name(perPixel: Boolean) = if (perPixel) "per pixel" else "per vertex"
    }
}
