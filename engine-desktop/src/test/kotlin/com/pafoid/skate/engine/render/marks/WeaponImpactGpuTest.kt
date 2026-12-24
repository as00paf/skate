package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.opengl.GL11.glFinish
import java.io.File
import kotlin.math.abs

@GpuTest
class WeaponImpactGpuTest {
    private val gpu = MarksGpuStage(File("build/gpl128"))

    @Test
    fun Impacts_EachSurface_HasItsHoleAndParticles() {
        assumeTrue(glfwInit(), "no GLFW")
        val frames = gpu.render(
            listOf(
                view("bare") { panels() },
                view("burst") { panels(); shoot(); repeat(5) { update(FRAME) } },
                view("holes") { panels(); shoot(); repeat(120) { update(FRAME) } },
            ),
            vulkan = false,
        )
        gpu.save("gl", frames)
        val bare = frames.getValue("bare")
        for (surface in SURFACES) {
            val flying = changed(bare, frames.getValue("burst"), surface)
            val left = changed(bare, frames.getValue("holes"), surface)
            println("Impacts on $surface: $flying pixels while the particles fly, $left after")
            assertTrue(left > 50, "$surface: no hole, $left pixels")
            assertTrue(flying > left + 50, "$surface: no particles, $flying pixels with them, $left without")
        }
    }

    @Test
    fun FirstShot_AfterPreparing_LoadsNothing() {
        assumeTrue(glfwInit(), "no GLFW")
        val cold = firstShot(armed = false)
        val prepared = firstShot(armed = true)
        println("First shot, holes not prepared: $cold")
        println("First shot, holes prepared: $prepared")
        assertEquals(false, cold.loaded, "without a weapon in the scene nothing is loaded")
        assertTrue(prepared.loaded, "the hole texture is there before the first shot")
        assertTrue(prepared.shotMs < cold.shotMs, "prepared $prepared, cold $cold")
    }

    private data class FirstShot(val loaded: Boolean, val usualMs: Double, val shotMs: Double, val secondMs: Double)

    private fun firstShot(armed: Boolean): FirstShot {
        var result: FirstShot? = null
        val shot = view("shot") {
            panels(armed)
            val usual = List(120) { frameMs() }.drop(60).sorted()[30]
            val loaded = assetsManager.hasTexture(Assets.Classpath.BULLET_HOLES)
            shoot()
            val first = frameMs()
            repeat(120) { frameMs() }
            shoot()
            result = FirstShot(loaded, usual, first, frameMs())
        }
        gpu.render(listOf(shot), vulkan = false)
        return checkNotNull(result)
    }

    private fun Engine.frameMs(): Double {
        val start = System.nanoTime()
        update(FRAME)
        glFinish()
        return (System.nanoTime() - start) / 1e6
    }

    private fun view(name: String, setup: Engine.() -> Unit) = MarksGpuStage.View(name, { it !in OVERLAYS }, setup)

    private fun Engine.panels(armed: Boolean = true) {
        stage(Vector3f(0f, 1.4f, 2.4f), Vector3f(0f, 1.2f, 0f))
        box(Vector3f(0f, -0.5f, 0f), Vector3f(20f, 1f, 20f))
        for ((i, path) in TEXTURES.withIndex()) {
            val material = Material(
                baseColorTexture = assetsManager.getTexture(path), roughnessFactor = 0.9f, surface = SURFACES[i],
            )
            box(Vector3f(i - 1f, 1.2f, -0.5f), Vector3f(0.95f, 2.4f, 1f), material)
        }
        if (armed) scene().addChild(GameObject("armed").addComponent(Transform()).addComponent(WeaponHolderComponent()))
        eventSystem.publish(EngineAction.SetRuntimePlaying(true))
        scene().start()
        update(FRAME)
        for (surface in SURFACES) gpu.point(this, surface, center(surface))
    }

    private fun center(surface: String) = Vector3f(SURFACES.indexOf(surface) - 1f, 1.25f, 0f)

    private fun Engine.shoot() {
        for (surface in SURFACES) {
            val wall = scene().children.last {
                it.name == "box" && it.requireComponent<Transform>().translation.x == center(surface).x
            }
            for (offset in listOf(-0.15f, 0f, 0.15f)) {
                val point = center(surface).add(offset, offset, 0f)
                eventSystem.publish(WeaponImpact(null, "pistol", wall, point, Vector3f(0f, 0f, 1f), surface))
            }
        }
    }

    private fun changed(before: ByteArray, after: ByteArray, surface: String): Int {
        val (cx, cy) = gpu.points.getValue(surface)
        return (cy - REACH..cy + REACH).sumOf { y ->
            (cx - REACH..cx + REACH).count { x ->
                (0..2).any { abs(before.channel(x, y, it) - after.channel(x, y, it)) > 12 }
            }
        }
    }

    private companion object {
        const val FRAME = 1f / 60f

        /** Pixels. */
        const val REACH = 110
        val SURFACES = listOf("wood", "metal", "concrete")
        val TEXTURES = listOf(
            EngineDefaults.Textures.WOOD_TAN, EngineDefaults.Textures.METAL, EngineDefaults.Textures.CONCRETE_SIMPLE,
        )
    }
}
