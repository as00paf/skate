package com.pafoid.skate.engine.render.terrain

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.rhi.opengl.GlShader
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness
import com.pafoid.skate.engine.render.rhi.vulkan.FrameDiff
import com.pafoid.skate.engine.render.rhi.vulkan.ParityView
import com.pafoid.skate.engine.render.rhi.vulkan.find
import com.pafoid.skate.engine.render.rhi.vulkan.focus
import com.pafoid.skate.game.samples.FeatureShowcase
import com.pafoid.skate.testing.GpuTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.opengl.GL20.GL_VALIDATE_STATUS
import org.lwjgl.opengl.GL20.glGetProgramInfoLog
import org.lwjgl.opengl.GL20.glGetProgrami
import org.lwjgl.opengl.GL20.glValidateProgram
import java.io.File

/**
 * REN-55 on OpenGL: the fresh Feature Showcase's Terrain area. The terrain colour program validates with the state the
 * frame left (uMacro and uSplat0 shared unit 0: "Samplers of different types point to the same texture unit", and
 * strict drivers then dropped every chunk draw while the shadow still drew), and the mound changes the image. Writes
 * `build/ren55/showcase-{gl,vulkan,diff}.png` ("gl" with the terrain disabled, "vulkan" with it).
 */
@GpuTest
class ShowcaseTerrainGpuTest {
    private var validation = -1
    private var validationLog = ""

    private fun Engine.showTerrain(enabled: Boolean) {
        val terrain = find(FeatureShowcase.TERRAIN).getComponent<TerrainComponent>()!!
        terrain.enabled = enabled
        focus(FeatureShowcase.focusTarget(FeatureShowcase.AREAS.first { it.key == "terrain" }))
        // Build the chunks and let the streamed uploads settle
        repeat(30) { update(1f / 60f); renderer.render(sceneManager.currentScene!!) }
        if (!enabled) return
        // A fresh showcase keeps the code's values (the 1.4 m / 8.6 m in the report were inspector edits)
        assertEquals(0.5f, terrain.sampleSpacing)
        assertEquals(FeatureShowcase.TERRAIN_HEIGHT, terrain.heightScaleMetres)
        val program = (assetsManager.getShader(EngineDefaults.Shaders.TERRAIN).rhi as GlShader).program
        glValidateProgram(program)
        validation = glGetProgrami(program, GL_VALIDATE_STATUS)
        validationLog = glGetProgramInfoLog(program)
    }

    @Test
    fun ShowcaseTerrain_ProgramValidates_AndTheMoundDraws() {
        assumeTrue(glfwInit(), "no GLFW")
        val all = { _: String -> true }
        val without = listOf(ParityView("showcase", BackendParityHarness.SHOWCASE, all) { it.showTerrain(false) })
        val with = listOf(ParityView("showcase", BackendParityHarness.SHOWCASE, all) { it.showTerrain(true) })
        val harness = BackendParityHarness(File("build/ren55"))
        val a = harness.renderAll({ OpenGlDevice.create() }, gl = true, without)
        val b = harness.renderAll({ OpenGlDevice.create() }, gl = true, with)
        harness.compare("REN-55 showcase terrain off (gl) vs on (vulkan)", without, a, b) { FrameDiff.Tolerance(255.0, 255, 0.0) }
        assertEquals(1, validation, "terrain program validation: $validationLog")
        val d = FrameDiff(a.getValue("showcase"), b.getValue("showcase"))
        println("REN-55 showcase terrain: ${d.summary()}")
        assertTrue(d.perPixel.count { it > 6 } > d.perPixel.size / 50, "the mound covers a visible part of the frame")
    }
}
