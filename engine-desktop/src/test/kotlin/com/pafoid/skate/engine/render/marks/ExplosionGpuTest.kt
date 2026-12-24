package com.pafoid.skate.engine.render.marks

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.EngineAction
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.opengl.GL11.glFinish
import java.io.File
import kotlin.math.abs

@GpuTest
class ExplosionGpuTest {
    private val gpu = MarksGpuStage(File("build/gpl131"))

    @Test
    fun ABlast_IsBrightThenSmoky_AndLightsWhatIsAround() {
        assumeTrue(glfwInit(), "no GLFW")
        val moments = listOf("flash" to 1, "fireball" to 8, "smoke" to 45, "gone" to 240)
        val frames = gpu.render(
            listOf(view("bare") { room() }) + moments.map { (name, after) ->
                view(name) {
                    room()
                    explode()
                    repeat(after) { update(FRAME) }
                    val dust = scene().children.any { it.name == "Explosion:dust" }
                    assertTrue(dust || name == "gone", "$name: the ground raises dust")
                }
            },
            vulkan = false,
        )
        gpu.save("gl", frames)
        val bare = frames.getValue("bare")
        val brighter = moments.associate { (name, _) -> name to brightness(frames.getValue(name)) - brightness(bare) }
        println("Mean brightness over the bare room: $brighter")
        assertTrue(brighter.getValue("flash") > 5.0 && brighter.getValue("fireball") > 1.0, "$brighter")
        assertTrue(brighter.getValue("smoke") < 0.0, "the smoke darkens the room: $brighter")
        assertTrue(abs(brighter.getValue("gone")) < 0.1, "nothing is left: $brighter")
    }

    @Test
    fun FirstExplosion_AfterPreparing_CostsLessThanUnprepared() {
        assumeTrue(glfwInit(), "no GLFW")
        val cold = firstExplosion(armed = false)
        val prepared = firstExplosion(armed = true)
        println("First explosion, not prepared: $cold")
        println("First explosion, prepared: $prepared")
        assertTrue(prepared.firstMs < cold.firstMs, "prepared $prepared, cold $cold")
    }

    private data class First(val usualMs: Double, val firstMs: Double, val secondMs: Double)

    private fun firstExplosion(armed: Boolean): First {
        var result: First? = null
        val view = view("first") {
            room(armed)
            val usual = List(120) { frameMs() }.drop(60).sorted()[30]
            explode()
            val first = frameMs()
            repeat(240) { frameMs() }
            explode()
            result = First(usual, first, frameMs())
        }
        gpu.render(listOf(view), vulkan = false)
        return checkNotNull(result)
    }

    private fun Engine.frameMs(): Double {
        val start = System.nanoTime()
        update(FRAME)
        glFinish()
        return (System.nanoTime() - start) / 1e6
    }

    private fun brightness(frame: ByteArray): Double =
        frame.indices.filter { it % 4 != 3 }.sumOf { frame[it].toInt() and 255 } / (frame.size * 0.75)

    private fun view(name: String, setup: Engine.() -> Unit) = MarksGpuStage.View(name, { it !in OVERLAYS }, setup)

    private fun Engine.room(armed: Boolean = true) {
        stage(Vector3f(0f, 2.5f, 12f), Vector3f(0f, 1.5f, 0f))
        box(Vector3f(0f, -0.5f, 0f), Vector3f(40f, 1f, 40f))
        scene().addChild(
            GameObject("ground").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(20f, 0.5f, 20f))),
        )
        box(Vector3f(0f, 2f, -6f), Vector3f(24f, 5f, 0.5f))
        for (x in listOf(-4f, 4f)) box(Vector3f(x, 0.75f, -1f), Vector3f(1.5f))
        if (armed) scene().addChild(GameObject("armed").addComponent(Transform()).addComponent(WeaponHolderComponent()))
        eventSystem.publish(EngineAction.SetRuntimePlaying(true))
        scene().start()
        repeat(2) { update(FRAME) }
    }

    private fun Engine.explode() =
        eventSystem.publish(Exploded(null, null, Vector3f(0f, 0.1f, 0f), Vector3f(UP), "", RADIUS))

    private companion object {
        const val FRAME = 1f / 60f
        const val RADIUS = 5f
    }
}
