package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RagdollSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.find
import com.pafoid.skate.engine.render.rhi.vulkan.look
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.stb.STBImageWrite.stbi_write_png
import java.io.File
import java.nio.ByteBuffer

/**
 * PHY-43 visual check: the Feature Showcase's `[Physics] Ragdoll` (the real james.glb rig) after 3.5 s of Play, rendered
 * with OpenGL to `build/phy43/showcase-ragdoll-gl.png`. The ragdoll must lie as one body, skin unstretched. GPU-only.
 */
class RagdollShowcaseScreenshotGpuTest {

    @Test
    @GpuTest
    fun Showcase_Ragdoll_AfterPlay_LiesInOnePiece() {
        assumeTrue(glfwInit(), "no GLFW")
        var state: RagdollState? = null
        var spread = Float.NaN
        val view = ParityView("showcase-ragdoll", BackendParityHarness.SHOWCASE, { it != "DebugPass" }) { engine ->
            val scene = checkNotNull(engine.sceneManager.currentScene)
            val systems = engine.systemManager
            val transforms = checkNotNull(systems.getSystem<TransformSystem>())
            val animation = checkNotNull(systems.getSystem<AnimationSystem>())
            val physics = checkNotNull(systems.getSystem<PhysicsSystem>())
            val ragdolls = checkNotNull(systems.getSystem<RagdollSystem>())
            // Play for 3.5 s with only the systems the ragdoll needs; it stays "running" for the rendered frames
            scene.isRunning = true
            repeat(210) {
                transforms.update(1f / 60f)
                animation.update(1f / 60f)
                physics.fixedUpdate(1f / 60f)
                ragdolls.update(1f / 60f)
            }
            val ragdoll = engine.find(FeatureShowcase.RAGDOLL).getComponent<RagdollComponent>()!!
            state = ragdoll.state
            val hips = ragdoll.boneBodies.values.first().getLocation(Vector3f())
            spread = ragdoll.boneBodies.values.maxOf { it.getLocation(Vector3f()).distance(hips) }
            engine.look(Vector3f(hips).add(1.8f, 1.6f, 2.4f), hips)
        }
        val out = File("build/phy43")
        val frames = BackendParityHarness(out).renderAll({ OpenGlDevice.create() }, gl = true, listOf(view))
        writePng(File(out, "showcase-ragdoll-gl.png"), frames.getValue(view.name))

        assertEquals(RagdollState.RAGDOLL, state)
        assertTrue(spread < 2f, "ragdoll bodies spread over $spread m")
    }

    /** RGBA8 in GL row order (bottom first) to a PNG, top row first. */
    private fun writePng(file: File, rgba: ByteArray, width: Int = 1280, height: Int = 720) {
        val flipped = ByteBuffer.allocateDirect(rgba.size)
        for (row in 0 until height) flipped.put((height - 1 - row) * width * 4, rgba, row * width * 4, width * 4)
        stbi_write_png(file.absolutePath, width, height, 4, flipped, width * 4)
    }
}
