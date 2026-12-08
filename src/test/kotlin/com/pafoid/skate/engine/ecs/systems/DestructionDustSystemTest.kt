package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.particles.DustPresets
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-73 (PHY-29 §8): a break raises a dust burst of the prop's surface at the break point. */
class DestructionDustSystemTest {
    private val events = EventSystem()
    private val scene = Scene()
    private val destruction = DestructionSystem(events, { null }, {})
    private val dust = DestructionDustSystem(events, maxLive = 3)
    private val particles = ParticleSystem()
    private val transforms = TransformSystem()
    private val dt = 1f / 60f
    private val wall = GameObject("Wall").also { scene.addChild(it) }

    init {
        for (s in listOf(destruction, dust, particles, transforms)) s.init(scene)
        scene.start()
    }

    private fun frame() { dust.update(dt); transforms.update(dt); particles.update(dt) }

    private fun bursts() = scene.children.filter { it.name.startsWith("Dust:") }

    @Test
    fun ACrateBreaking_RaisesWoodDustAtTheBreakPoint_ThenItIsRecycled() {
        val crate = GameObject("Crate").addComponent(Transform(Vector3f(1f, 2f, 3f)))
            .addComponent(DestructibleComponent(mode = DestructionMode.REMOVE).apply { surface = "wood" })
        scene.addChild(crate)
        val fractured = ArrayList<Fractured>()
        events.subscribe<Fractured> { fractured += it }

        events.publish(Collision(crate, wall, Vector3f(1f, 2.4f, 3f), Vector3f(0f, 1f, 0f), 100_000f))
        destruction.fixedUpdate(dt)
        assertEquals("wood", fractured.single().surface, "the crate broke")
        frame()

        val burst = bursts().single()
        assertEquals("Dust:wood", burst.name)
        assertTrue(burst.isRuntimeOnly, "never saved, not in the hierarchy")
        assertTrue(burst !in scene.persistentChildren)
        val emitter = burst.getComponent<ParticleEmitter>()!!
        assertEquals(DustPresets.WOOD.startColor, emitter.startColor)
        assertTrue(emitter.runtime.pool.count > 0, "particles flying")
        val at = burst.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        assertTrue(at.distance(1f, 2.4f, 3f) < 1e-5f, "at the break point: $at")

        // Done when every particle has died: back to the pool, out of the scene
        repeat((DustPresets.WOOD.lifetimeMax / dt).toInt() + 40) { frame() }
        assertEquals(0, bursts().size)
        assertEquals(0, dust.liveCount)

        // The next break reuses the pooled object
        dust.burst(Vector3f(), "glass")
        frame()
        assertSame(burst, bursts().single())
        assertEquals("Dust:glass", burst.name)
    }

    @Test
    fun Surfaces_PickTheirPreset_AndBiggerBreaksRaiseMore() {
        assertSame(DustPresets.STONE, DustPresets.of("concrete"))
        assertSame(DustPresets.GLASS, DustPresets.of("Glass"))
        assertSame(DustPresets.DEFAULT, DustPresets.of("unobtainium"))
        assertEquals(1f, DustPresets.scale(0, 0f))
        assertTrue(DustPresets.scale(12, 0f) > DustPresets.scale(1, 0f))
        assertTrue(DustPresets.scale(48, 1e6f) <= 3f, "capped")
    }

    @Test
    fun ManyBreaksAtOnce_AreCapped_AndLeavingPlayDropsThem() {
        repeat(5) { dust.burst(Vector3f(it.toFloat(), 0f, 0f), "stone", pieces = 8) }
        frame()
        assertEquals(3, dust.liveCount, "an explosion through a row of crates shows the first ones")

        scene.isRunning = false
        frame()
        assertEquals(0, dust.liveCount)
        assertEquals(0, bursts().size)

        dust.burst(Vector3f(), "stone")
        frame()
        assertEquals(0, dust.liveCount, "nothing plays in edit mode")
    }
}
