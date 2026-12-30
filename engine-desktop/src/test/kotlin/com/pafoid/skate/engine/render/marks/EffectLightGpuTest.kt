package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.systems.DestructionDustSystem
import com.pafoid.skate.engine.ecs.systems.SwimSystem
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File
import kotlin.math.abs

@GpuTest
class EffectLightGpuTest {
    private val gpu = MarksGpuStage(File("build/ren160"))

    @Test
    fun EngineEffects_AtMidnight_DarkenUnlessTheyGlow() {
        assumeTrue(glfwInit(), "no GLFW")
        val views = listOf("noon" to 12f, "midnight" to 0f).flatMap { (name, hour) ->
            listOf(view("$name-bare") { wall(hour) }, view(name) { wall(hour); raise() })
        }
        val frames = gpu.render(views, vulkan = false)
        gpu.save("gl", frames)
        val (noon, midnight) = listOf("noon", "midnight").map { hour ->
            EFFECTS.associateWith { brightness(frames.getValue("$hour-bare"), frames.getValue(hour), it) }
        }
        println("Engine effects at noon: $noon, at midnight: $midnight")
        for (effect in listOf(DUST, SPLASH)) {
            assertTrue(midnight.getValue(effect) < noon.getValue(effect) / 2, "$effect: $midnight, at noon $noon")
        }
        assertTrue(midnight.getValue(SPARKS) > 150, "sparks glow at night: $midnight")
    }

    /** Mean of the brightest tenth of the pixels the effect changed. */
    private fun brightness(bare: ByteArray, frame: ByteArray, effect: String): Double {
        val (cx, cy) = gpu.points.getValue(effect)
        val changed = ArrayList<Int>()
        for (y in cy - REACH..cy + REACH) for (x in cx - REACH..cx + REACH) {
            if ((0..2).any { abs(frame.channel(x, y, it) - bare.channel(x, y, it)) > 4 }) {
                changed += (0..2).maxOf { frame.channel(x, y, it) }
            }
        }
        assertTrue(changed.size > 50, "$effect: only ${changed.size} pixels changed")
        return changed.sortedDescending().take(changed.size / 10 + 1).average()
    }

    private fun view(name: String, setup: Engine.() -> Unit) = MarksGpuStage.View(name, { it !in OVERLAYS }, setup)

    private fun Engine.wall(hour: Float) {
        stage(Vector3f(0f, 1.5f, 6f), Vector3f(0f, 1.5f, 0f))
        scene().addComponent(DayNightCycleComponent(timeOfDay = hour))
        box(Vector3f(0f, -0.5f, 0f), Vector3f(20f, 1f, 20f))
        box(Vector3f(0f, 2f, -2f), Vector3f(20f, 6f, 0.5f))
        eventSystem.publish(EngineAction.SetRuntimePlaying(true))
        scene().start()
        update(FRAME)
        for (effect in EFFECTS) gpu.point(this, effect, at(effect))
    }

    private fun Engine.raise() {
        val dust = checkNotNull(systemManager.getSystem<DestructionDustSystem>()) { "no dust system" }
        for (effect in EFFECTS) dust.burst(at(effect), effect)
        repeat(8) { update(FRAME) }
    }

    private fun at(effect: String) = Vector3f((EFFECTS.indexOf(effect) - 1) * 2.5f, 1.5f, 0f)

    private companion object {
        const val FRAME = 1f / 60f

        /** Pixels. */
        const val REACH = 120
        const val DUST = "stone"
        const val SPARKS = "metal"
        val SPLASH = SwimSystem.splashPreset()
        val EFFECTS = listOf(DUST, SPARKS, SPLASH)
    }
}
