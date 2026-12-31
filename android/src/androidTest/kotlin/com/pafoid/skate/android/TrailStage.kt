package com.pafoid.skate.android

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.trails.TrailStampSink
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.render.terrain.deform.DeformationField
import com.pafoid.skate.engine.render.terrain.deform.MeshTrailSettings
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.engine.ui.UICanvasComponent
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.sin

class TrailStage(private val engine: Engine) {
    enum class Mode(val texels: Int) {
        OFF(MOBILE_TEXELS),
        MOBILE(MOBILE_TEXELS),
        FIVE_READS(DeformationField.DEFAULT_SIZE),
    }

    private val scene = checkNotNull(engine.sceneManager.currentScene)
    private val origin = engine.cameraManager.transform.worldMatrix.getTranslation(Vector3f()).add(0f, ABOVE_SCENE, 0f)
    private val place = Transform(
        translation = Vector3f(origin).add(0f, -THICKNESS / 2f, -RUN_METRES / 2f),
        scale = Vector3f(WIDTH, THICKNESS, RUN_METRES + 2f * MARGIN).div(CUBE_SIZE),
    )
    private val mesh = RenderComponent(
        engine.assetsManager.loadModel(EngineDefaults.Models.CUBE),
        Material(baseColor = Vector4f(0.9f, 0.92f, 0.95f, 1f), roughnessFactor = 0.8f, surface = SurfaceTypes.SNOW.id),
    )
    private val slab = GameObject("snow run").addComponent(place).addComponent(mesh)
    private var riding = false
    private var travelled = 0f
    private var lastNs = 0L

    val tiles: Int get() = scene.meshTrails.store.tileCount

    val showsTrails: Boolean
        get() = checkNotNull(engine.renderer.renderResources.renderPasses.sceneFrame.meshTrails)
            .programFor(slab, mesh, place.worldMatrix) != null

    init {
        scene.getAllComponents<RenderComponent>().forEach { it.receiveTrails = false }
        scene.getAllComponents<UICanvasComponent>().forEach { it.visible = false }
        scene.children.forEach { it.isVisible = false }
        scene.addChild(slab)
        still(Mode.MOBILE)
    }

    fun still(mode: Mode) {
        riding = false
        travelled = 0f
        show(mode)
        press(-BEHIND, AHEAD)
        look()
    }

    fun ride(mode: Mode) {
        show(mode)
        scene.meshTrails.store.clear()
        travelled = 0f
        lastNs = System.nanoTime()
        riding = true
    }

    fun frame() {
        if (!riding) return
        val now = System.nanoTime()
        val seconds = ((now - lastNs) / NS_PER_SECOND).coerceAtMost(LONGEST_FRAME)
        lastNs = now
        val from = travelled
        travelled = (travelled + SPEED * seconds).coerceAtMost(RUN_METRES)
        if (mesh.receiveTrails) press(from + RIDERS_AHEAD, travelled + RIDERS_AHEAD)
        look()
    }

    private fun show(mode: Mode) {
        mesh.receiveTrails = mode != Mode.OFF
        MeshTrailSettings.windowTexels = mode.texels
    }

    private fun press(from: Float, to: Float) {
        val sink = checkNotNull(scene.meshTrails.sinkOn(SurfaceTypes.SNOW))
        var at = from
        while (at < to) {
            val next = minOf(at + LONGEST_STAMP, to)
            for (rider in 0 until RIDERS) for (side in SIDES) stamp(sink, rider, side, at, next)
            at = next
        }
    }

    private fun stamp(sink: TrailStampSink, rider: Int, side: Float, from: Float, to: Float) {
        val a = trackX(rider, from) + side
        val b = trackX(rider, to) + side
        sink.stamp(a, origin.z - from, b, origin.z - to, RUNNER_RADIUS, RUNNER_STRENGTH, TrailStampKind.WHEEL)
    }

    private fun trackX(rider: Int, along: Float) =
        origin.x + (rider - (RIDERS - 1) / 2f) * RIDER_SPACING + sin(along * SWAY_PER_METRE + rider)

    private fun look() {
        val eye = Vector3f(origin).add(0f, EYE_HEIGHT, -travelled)
        engine.cameraManager.transform = Transform(translation = eye).apply {
            setEulerDegrees(LOOK_DOWN, 0f, 0f)
            worldMatrix.translationRotateScale(translation, orientation, scale)
        }
    }

    private companion object {
        const val MOBILE_TEXELS = 1024
        const val ABOVE_SCENE = 80f
        const val EYE_HEIGHT = 5f
        const val LOOK_DOWN = 60f
        const val WIDTH = 80f
        const val THICKNESS = 1f
        const val RUN_METRES = 300f
        const val MARGIN = 40f
        const val CUBE_SIZE = 2f
        const val RIDERS = 6
        const val RIDER_SPACING = 2.4f
        const val RIDERS_AHEAD = 8f
        const val SWAY_PER_METRE = 0.2f
        const val SPEED = 25f
        const val LONGEST_FRAME = 0.1f
        const val LONGEST_STAMP = 0.5f
        const val RUNNER_RADIUS = 0.13f
        const val RUNNER_STRENGTH = 0.5f
        const val AHEAD = 20f
        const val BEHIND = 6f
        const val NS_PER_SECOND = 1e9f
        val SIDES = floatArrayOf(-0.5f, 0.5f)
    }
}
