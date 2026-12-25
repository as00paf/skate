package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.ShaderLoader
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.config.FogMode
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.marks.HEIGHT
import com.pafoid.skate.engine.render.marks.MarksGpuStage
import com.pafoid.skate.engine.render.marks.WIDTH
import com.pafoid.skate.engine.render.marks.scene
import com.pafoid.skate.engine.render.marks.stage
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.terrain.SurfaceDebugView
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import java.nio.ByteBuffer

@GpuTest
class ShaderReloadGpuTest {
    private val gpu = MarksGpuStage(File("build/ren155"))
    private val shared = Material(baseColor = Vector4f(0.9f, 0.6f, 0.2f, 1f), roughnessFactor = 0.8f)
    private var shown: GameObject? = null

    @AfterEach
    fun restore() {
        RhiContext.device = null
        SurfaceDebugView.enabled = false
    }

    private fun run(body: Engine.() -> Unit) {
        assumeTrue(glfwInit(), "no GLFW")
        val view = MarksGpuStage.View("run", { it == "GeometryPass" }) {
            stage(Vector3f(2f, 2f, 2f), Vector3f())
            body()
        }
        gpu.render(listOf(view), vulkan = false)
    }

    private fun Engine.sceneWith(model: String): ByteArray {
        shown?.let { scene().removeChild(it) }
        shown = GameObject(model).addComponent(Transform())
            .addComponent(RenderComponent(assetsManager.loadModel(model), shared)).also { scene().addChild(it) }
        repeat(3) { update(0f) }
        val pixels = ByteBuffer.allocateDirect(WIDTH * HEIGHT * 4)
        val area = IntRect(0, 0, WIDTH, HEIGHT)
        RhiContext.require().readPixels(renderer.frameBuffer.target, 0, area, PixelFormat.RGBA8, pixels)
        return bytes(pixels)
    }

    private fun Engine.thumbnail(model: String): ByteArray =
        bytes(renderer.renderResources.renderers.thumbnail.renderPixels(assetsManager.loadModel(model)))

    private fun bytes(pixels: ByteBuffer) = ByteArray(pixels.capacity()).also { pixels.get(it) }

    private fun Engine.reloadDefaultShader() =
        assetsManager.getShader(Assets.Shaders.SHADER_3D_DEFAULT)
            .replaceWith(ShaderLoader().loadShader(Assets.Shaders.SHADER_3D_DEFAULT))

    private fun Engine.changeLightFogAndExposure() {
        val sun = checkNotNull(SceneSun.of(scene()))
        sun.direction.set(0.9f, -0.2f, 0.1f)
        sun.color.set(1f, 0.1f, 0.1f)
        sun.intensity = 6f
        checkNotNull(scene().getComponent<EnvironmentComponent>()).apply {
            renderFog = true
            fogMode = FogMode.EXP
            fogDensity = 0.3f
            fogColor.set(0.1f, 0.2f, 1f)
        }
        val bright = PostProcessProfile(sceneExposure = 4f)
        scene().addComponent(PostProcessComponent(setOf(PostProcessParam.SCENE_EXPOSURE), bright))
        val lamp = PointLightComponent(Vector3f(0.1f, 1f, 0.1f), 5f)
        scene().addChild(GameObject("Lamp").addComponent(Transform(Vector3f(1f, 1f, 1f))).addComponent(lamp))
    }

    @Test
    fun SceneObject_SharingTheLastMaterial_KeepsItsColour_AfterAShaderReload() = run {
        val expected = sceneWith(BENCH)
        val bank = sceneWith(BANK)
        assertTrue(FrameDiff(expected, bank).max > VISIBLE, "the bank and the bench look alike")
        reloadDefaultShader()
        val reloaded = sceneWith(BENCH)
        gpu.save("scene", mapOf("before" to expected, "reloaded" to reloaded))
        assertSamePicture(expected, reloaded)
    }

    @Test
    fun Thumbnail_SharingTheLastMaterial_KeepsItsColour_AfterAShaderReload() = run {
        val expected = thumbnail(BENCH)
        val bank = thumbnail(BANK)
        assertTrue(FrameDiff(expected, bank).max > VISIBLE, "the bank and the bench look alike")
        reloadDefaultShader()
        assertSamePicture(expected, thumbnail(BENCH))
    }

    @Test
    fun Thumbnail_IgnoresTheLightFogAndExposure_OfTheSceneDrawnBefore() = run {
        val scene = sceneWith(BENCH)
        val expected = thumbnail(BENCH)
        changeLightFogAndExposure()
        val otherScene = sceneWith(BENCH)
        assertTrue(FrameDiff(scene, otherScene).max > VISIBLE, "the second scene looks like the first")
        assertSamePicture(expected, thumbnail(BENCH))
    }

    @Test
    fun Thumbnail_IsNotTinted_WhileTheSurfaceViewIsOn_AndTheSceneStillIs() = run {
        val expected = thumbnail(BENCH)
        SurfaceDebugView.enabled = true
        val tinted = sceneWith(BENCH)
        assertSamePicture(expected, thumbnail(BENCH))
        assertSamePicture(tinted, sceneWith(BENCH))
        SurfaceDebugView.enabled = false
        assertTrue(FrameDiff(tinted, sceneWith(BENCH)).max > VISIBLE, "the view does not tint the scene")
    }

    private fun assertSamePicture(expected: ByteArray, actual: ByteArray) {
        val diff = FrameDiff(expected, actual)
        assertTrue(diff.meets(FrameDiff.Tolerance(maxMean = 0.01, channel = 1, minShareWithin = 1.0)), diff.summary())
    }

    private companion object {
        const val VISIBLE = 60
        const val BANK = "engine:Models/bank.obj"
        const val BENCH = EngineDefaults.Models.BENCH
    }
}
