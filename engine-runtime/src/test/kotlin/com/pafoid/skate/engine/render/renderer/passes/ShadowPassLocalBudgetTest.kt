package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.render.ShadowMap
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.ShadowRenderer
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.ShadowBudget
import com.pafoid.skate.engine.render.shadow.ShadowFrame
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * A point light's six faces under a per-frame budget for layers whose casters moved but whose light did not. The caster
 * surrounds the light.
 */
class ShadowPassLocalBudgetTest {
    private val device = FakeRhiDevice()
    private val loader = VAOLoader { device }
    private val transforms = TransformSystem()
    private val scene = Scene()
    private val lightTransform = Transform(Vector3f(0f, 3f, 0f))
    private val casterTransform = Transform(Vector3f(-0.4f, 2.6f, -0.5f))
    private var budget = 2
    private val localMap = ShadowMap()

    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() {
        RhiContext.device = null
        ShadowSettings.budget = ShadowBudget.UNLIMITED
    }

    private fun pass(): ShadowPass {
        val uploaded = loader.loadToVAO(positions = FloatArray(9) { it * 0.1f }, textureCoords = FloatArray(6), normals = FloatArray(9), indices = intArrayOf(0, 1, 2))
        val part = MeshPart(vertexCount = 3, vertices = FloatArray(9) { it * 0.1f }, indices = intArrayOf(0, 1, 2), material = Material(), input = uploaded.input, name = "box")
        scene.addChild(GameObject("Lamp").addComponent(lightTransform).addComponent(PointLightComponent()))
        scene.addChild(GameObject("Box").addComponent(casterTransform).addComponent(RenderComponent(`3dModel`(mesh = listOf(part)))))
        updateTransforms()
        val shader = mockk<Shader>(relaxed = true)
        every { shader.bindUniformBlock(any(), any()) } returns true
        val cameras = CameraManager(EventSystem()).apply { init(scene); update(0f) }
        return ShadowPass(
            ShadowRenderer(shader), ShadowMap(), localMap, cameras, ShadowFrame(),
            quality = { ShadowQualityLevel.LOW }, localUpdatesPerFrame = { budget },
        )
    }

    private fun updateTransforms() {
        for (go in scene.children) transforms.updateTransform(go.requireComponent<Transform>())
    }

    private fun ShadowPass.frame(): Triple<Int, Int, Int> {
        execute(scene)
        return Triple(layersRendered, layersDeferred, layersSkipped)
    }

    private fun moveCaster() {
        casterTransform.translation.x += 0.1f
        updateTransforms()
    }

    @Test
    fun movedCasters_redrawUpToTheBudgetEachFrame_andEveryFaceGetsItsTurn() {
        val pass = pass()
        assertEquals(Triple(6, 0, 0), pass.frame(), "a new light draws every face")
        moveCaster()
        assertEquals(Triple(2, 4, 0), pass.frame())
        assertEquals(Triple(2, 2, 2), pass.frame(), "the faces already redrawn are current")
        assertEquals(Triple(2, 0, 4), pass.frame())
        assertEquals(Triple(0, 0, 6), pass.frame(), "all six caught up")
    }

    @Test
    fun aMovedLight_redrawsEveryFace_whateverTheBudget() {
        val pass = pass()
        pass.frame()
        lightTransform.translation.y += 0.5f
        updateTransforms()
        assertEquals(Triple(6, 0, 0), pass.frame())
    }

    @Test
    fun theDefaultUnlimitedBudget_redrawsEveryOutOfDateFace() {
        budget = Int.MAX_VALUE
        val pass = pass()
        pass.frame()
        moveCaster()
        assertEquals(Triple(6, 0, 0), pass.frame())
    }

    @Test
    fun theShadowBudget_capsTheLocalMap_andNoLocalLayersMeansNoLocalShadows() {
        ShadowSettings.budget = ShadowBudget(maxLocalResolution = 256)
        val pass = pass()
        assertEquals(Triple(6, 0, 0), pass.frame())
        assertEquals(256, localMap.resolution, "LOW's 512 is capped")

        ShadowSettings.budget = ShadowBudget(maxLocalLayers = 0)
        assertEquals(Triple(0, 0, 0), pass.frame(), "no layer to draw a point light into")
        assertEquals(0, pass.frame.localSlots.size)
    }
}
