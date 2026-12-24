package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ShadowMap
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.ShadowCasterSource
import com.pafoid.skate.engine.render.renderer.ShadowRenderer
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.LocalShadowVolume
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Two lamps 5 m up, 20 m apart, each lighting a 3 m circle of the floor; the camera stands nearer to the west one. */
class ShadowPassLampCullingTest {
    private val device = FakeRhiDevice()
    private val transforms = TransformSystem()
    private val scene = Scene()
    private val shader = mockk<Shader>(relaxed = true)
    private val renderer = ShadowRenderer(shader)
    private val underWest = box(-10f)
    private val alsoUnderWest = box(-11f)
    private val underEast = box(10f)
    private val between = box(0f)

    @BeforeEach
    fun setUp() {
        RhiContext.device = device
    }

    @AfterEach
    fun tearDown() {
        RhiContext.device = null
    }

    private fun box(x: Float): Transform {
        val corners = floatArrayOf(-0.5f, 0f, -0.5f, 0.5f, 0f, -0.5f, 0f, 1f, 0.5f)
        val input = VAOLoader { device }.loadToVAO(
            positions = corners, textureCoords = FloatArray(6), normals = FloatArray(9), indices = intArrayOf(0, 1, 2),
        ).input
        val part = MeshPart(
            vertexCount = 3, vertices = corners, indices = intArrayOf(0, 1, 2), material = Material(), input = input,
        )
        val transform = Transform(Vector3f(x, 0f, 0f))
        scene.addChild(
            GameObject("Box").addComponent(transform).addComponent(RenderComponent(`3dModel`(mesh = listOf(part)))),
        )
        return transform
    }

    private fun lamp(x: Float) {
        val beam = SpotLightComponent(direction = Vector3f(0f, -1f, 0f), cutOff = 20f, outerCutOff = 30f)
        scene.addChild(GameObject("Lamp").addComponent(Transform(Vector3f(x, 5f, 0f))).addComponent(beam))
    }

    private fun pass(): ShadowPass {
        lamp(-10f)
        lamp(10f)
        updateTransforms()
        every { shader.bindUniformBlock(any(), any()) } returns true
        val cameras = CameraManager(EventSystem()).apply { init(scene); update(0f) }
        cameras.transform.translation.set(-10f, 2f, 0f)
        transforms.updateTransform(cameras.transform)
        return ShadowPass(
            renderer, ShadowMap(), ShadowMap(), cameras, ShadowFrame(), quality = { ShadowQualityLevel.LOW },
        )
    }

    private fun updateTransforms() {
        for (go in scene.children) go.getComponent<Transform>()?.let(transforms::updateTransform)
    }

    private fun ShadowPass.redrawnAfter(change: () -> Unit): Int {
        change()
        updateTransforms()
        execute(scene)
        return layersRendered
    }

    private fun ShadowPass.castersPerLamp(): List<Int> = localCasters.take(2)

    @Test
    fun EachLamp_DrawsOnlyTheCastersInItsCone() {
        val pass = pass()
        assertEquals(2, pass.redrawnAfter { })
        assertEquals(listOf(2, 1), pass.castersPerLamp())
    }

    @Test
    fun AMovedCaster_RedrawsOnlyTheLampsWhoseConeItIsIn() {
        val pass = pass()
        pass.redrawnAfter { }
        assertEquals(0, pass.redrawnAfter { }, "nothing moved")
        assertEquals(0, pass.redrawnAfter { between.translation.x += 1f }, "in range of both, in no cone")
        assertEquals(1, pass.redrawnAfter { underEast.translation.x += 0.5f })
        assertEquals(1, pass.redrawnAfter { underWest.translation.z += 0.5f })
        assertEquals(listOf(2, 1), pass.castersPerLamp())
    }

    @Test
    fun ACasterThatLeavesACone_RedrawsTheLampItLeftAndTheOneItEnters() {
        val pass = pass()
        pass.redrawnAfter { }
        assertEquals(1, pass.redrawnAfter { alsoUnderWest.translation.x = 0f })
        assertEquals(listOf(1, 1), pass.castersPerLamp())
        assertEquals(1, pass.redrawnAfter { alsoUnderWest.translation.x = 10f })
        assertEquals(listOf(1, 2), pass.castersPerLamp())
    }

    @Test
    fun SwayingPlants_RedrawOnlyTheLampsTheyReach() {
        val plants = Plants(Vector3f(10f, 0f, 0f))
        renderer.sources += plants
        val pass = pass()
        pass.redrawnAfter { }
        assertEquals(1, plants.draws)
        assertEquals(1, pass.redrawnAfter { plants.time++ })
        assertEquals(2, plants.draws)
    }

    private class Plants(private val at: Vector3f) : ShadowCasterSource {
        var time = 0
        var draws = 0

        override fun collect(root: GameObject) = Unit
        override fun signature(seed: Long): Long = ShadowSignature.mix(seed, time)
        override fun reaches(volume: LocalShadowVolume): Boolean = volume.intersects(at, 1f)
        override fun draw(lightMatrix: Matrix4f) {
            draws++
        }
    }
}
