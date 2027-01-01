package com.pafoid.skate.engine.render.renderer.passes

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RenderTargetDesc
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParticlePassTest {
    private val device = FakeRhiDevice()
    private val cameras = mockk<CameraManager>(relaxed = true) {
        every { camera } returns CameraComponent()
        every { transform } returns Transform()
    }
    private val shader = mockk<Shader>(relaxed = true)
    private val scene = Scene()

    private val litShader = mockk<Shader>(relaxed = true)
    private var litAsked = 0
    private val frame = mockk<SceneFrame>(relaxed = true) { every { began } returns true }

    private fun pass(useFbo: Boolean = true) = ParticlePass(
        shader = shader, useFbo = useFbo, sceneFrame = frame, litShader = { litShader.also { litAsked++ } },
        cameraManager = cameras, device = { device },
        frameBuffer = mockk(relaxed = true) { every { sceneTarget } returns device.Target(RenderTargetDesc(8, 8)) },
    ) { null }

    private fun emitter(softness: Float, lit: Boolean = false) {
        val emitter = ParticleEmitter(burstCount = 3, softness = softness, seed = 1, lit = lit)
        scene.addChild(GameObject("Smoke").addComponent(Transform()).addComponent(emitter))
        emitter.play()
        ParticleSimulator.step(emitter, emitter.runtime, 0.1f, Matrix4f())
        assertTrue(emitter.runtime.pool.count > 0)
    }

    private fun steps() = device.events.map { it.substringBefore(' ') }.filter { it in setOf("blit", "begin", "draw") }

    private fun assertDepthRead(read: Boolean) =
        assertEquals(!read, "texture 1 null" in device.events, device.events.toString())

    @Test
    fun Execute_SoftEmitter_CopiesTheDepthOnceBeforeItsPass() {
        emitter(softness = 0.4f)
        emitter(softness = 0f)
        pass().execute(scene)
        assertEquals(listOf("blit", "begin", "draw", "draw"), steps())
        assertTrue(device.events.single { it.startsWith("blit") }.endsWith("DEPTH"))
        assertDepthRead(true)
        verify(exactly = 1) { shader.uploadFloat(SOFTNESS, 0.4f) }
        verify(exactly = 1) { shader.uploadFloat(SOFTNESS, 0f) }
    }

    @Test
    fun Execute_OnlyHardEmitters_CopyNothing() {
        emitter(softness = 0f)
        pass().execute(scene)
        assertEquals(listOf("begin", "draw"), steps())
        assertDepthRead(false)
    }

    @Test
    fun Execute_LitEmitterBetweenUnlitOnes_AloneTakesTheFramesLight() {
        emitter(softness = 0f)
        emitter(softness = 0f, lit = true)
        emitter(softness = 0f)
        pass().execute(scene)
        assertEquals(listOf("begin", "draw", "draw", "draw"), steps())
        verifyOrder {
            shader.start()
            shader.stop()
            litShader.start()
            frame.prepare(litShader)
            frame.selectObjectLights(litShader, any<Vector3f>(), any<Float>())
            litShader.stop()
            shader.start()
            shader.stop()
        }
        verify(exactly = 0) { frame.prepare(shader) }
    }

    @Test
    fun Execute_OncePlayStarts_AsksForTheLitProgramBeforeAnyParticles() {
        val pass = pass()
        pass.execute(scene)
        assertEquals(0, litAsked)
        scene.isRunning = true
        repeat(3) { pass.execute(scene) }
        assertEquals(1, litAsked)
    }

    @Test
    fun Execute_IntoTheBackBuffer_DrawsWithoutFading() {
        emitter(softness = 0.4f)
        pass(useFbo = false).execute(scene)
        assertEquals(listOf("begin", "draw"), steps())
        assertDepthRead(false)
        verify(exactly = 1) { shader.uploadFloat(SOFTNESS, 0f) }
    }
}
