package com.pafoid.skate.engine.gameplay.trails

import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import kotlin.math.abs

/** GPL-50 (REN-44 §11 task 6): the trail stamp writers, pure. */
class TrailWritersTest {

    private val dt = 1f / 60f
    /** Flat ground at y = 0 everywhere x < [edge] (a terrain), nothing beyond. */
    private var edge = Float.MAX_VALUE
    private val ground = TrailGround { x, y, _, reach -> x < edge && y >= 0f && y - reach <= 0f }
    private val stamps = ArrayList<TrailStampRequest>()
    private val sink = TrailStampSink { ax, az, bx, bz, radius, strength, kind -> stamps += TrailStampRequest(ax, az, bx, bz, 0f, radius, strength, kind); true }

    private fun board() = TrailWriterComponent(wheels = true, wheelHalfTrack = 0.08f, wheelHalfBase = 0.23f, wheelHeight = -0.05f)

    /** A board 5 cm above the ground (its wheels touching), at [z] along +Z. */
    private fun boardAt(z: Float, y: Float = 0.05f) = Matrix4f().translation(0f, y, z)

    // --- Wheels ---------------------------------------------------------------------------------------------------------

    @Test
    fun `a rolling board queues one continuous line per wheel, each fixed step`() {
        val c = board()
        TrailWriters.wheels(c, boardAt(0f), ground)
        assertTrue(c.pending.isEmpty(), "the first touch only starts the lines")
        repeat(10) { i ->
            TrailWriters.wheels(c, boardAt((i + 1) * 0.1f), ground)
            assertEquals(4, c.pending.size, "four wheels, one stamp each this step")
            assertEquals(4, TrailWriters.flush(c, ground, sink))
            assertTrue(c.pending.isEmpty(), "flushed at the step")
        }
        assertEquals(40, stamps.size)
        assertTrue(stamps.all { it.kind == TrailStampKind.WHEEL && it.radius == c.wheelRadius && it.strength == c.wheelStrength })
        stamps.chunked(4).zipWithNext().forEach { (a, b) ->
            a.zip(b).forEach { (s, t) -> assertEquals(s.bz, t.az, 1e-5f, "each step starts where the last ended") }
        }
        val xs = stamps.map { it.ax }.toSet()
        assertEquals(setOf(-0.08f, 0.08f), xs, "two lines across, at the wheel track")
        val first = stamps.take(4).map { it.az }.toSet()
        assertEquals(setOf(0.23f, -0.23f), first, "front and back wheels")
    }

    @Test
    fun `wheels off the ground end their lines, upside down leaves nothing`() {
        val c = board()
        TrailWriters.wheels(c, boardAt(0f), ground)
        TrailWriters.wheels(c, boardAt(0.1f, y = 1f), ground) // in the air
        assertTrue(c.pending.isEmpty())
        assertTrue(c.lastWheels.all { it == null })
        TrailWriters.wheels(c, boardAt(2f), ground)
        assertTrue(c.pending.isEmpty(), "landing starts new lines, none across the jump")
        TrailWriters.wheels(c, boardAt(2.1f), ground)
        assertTrue(c.pending.all { abs(it.az - it.bz) < 0.11f })

        c.pending.clear()
        val flipped = Matrix4f().translation(0f, 0.05f, 3f).rotateZ(Math.PI.toFloat())
        TrailWriters.wheels(c, flipped, ground)
        TrailWriters.wheels(c, Matrix4f(flipped).setTranslation(0f, 0.05f, 3.1f), ground)
        assertTrue(c.pending.isEmpty(), "a board on its deck draws no wheel lines")
    }

    @Test
    fun `one axle and no track give single lines`() {
        val c = TrailWriterComponent(wheels = true, wheelHalfTrack = 0f, wheelHalfBase = 0f)
        assertEquals(1, c.wheelPoints().size)
        assertEquals(2, TrailWriterComponent(wheelHalfTrack = 0.5f, wheelHalfBase = 0f).wheelPoints().size)
    }

    // --- Feet -----------------------------------------------------------------------------------------------------------

    /** Walks along +Z at [speed] for [seconds] from z = 0, grounded per [grounded]. */
    private fun walk(c: TrailWriterComponent, speed: Float, seconds: Float, start: Float = 0f, grounded: (Float) -> Boolean = { true }): Float {
        var t = start
        val feet = Vector3f()
        repeat((seconds / dt).toInt()) {
            t += dt
            feet.z += speed * dt
            TrailWriters.stride(c, feet, Vector3f(0f, 0f, 1f), grounded(feet.z), dt, t)
        }
        return t
    }

    @Test
    fun `walking without footstep markers plants alternating feet every stride`() {
        val c = TrailWriterComponent(feet = true)
        walk(c, speed = 1.4f, seconds = 5f)
        val prints = c.pending.toList()
        assertTrue(prints.size in 9..10, "one print per ${c.strideLength} m over 7 m: ${prints.size}")
        assertTrue(prints.all { it.kind == TrailStampKind.FOOT && it.radius == c.footRadius })
        prints.forEachIndexed { i, p ->
            val x = (p.ax + p.bx) / 2f
            assertEquals(if (i % 2 == 0) c.footSpacing else -c.footSpacing, x, 1e-4f, "left (+X facing +Z) then right")
            assertEquals(c.footLength - 2f * c.footRadius, p.bz - p.az, 1e-4f, "heel to toe along the walk")
        }
        prints.zipWithNext().forEach { (a, b) -> assertEquals(c.strideLength, b.az - a.az, 0.03f) }
    }

    @Test
    fun `no prints standing still, too slow, or in the air`() {
        val c = TrailWriterComponent(feet = true)
        walk(c, speed = 0f, seconds = 3f)
        walk(c, speed = c.minFootSpeed * 0.5f, seconds = 3f)
        walk(c, speed = 3f, seconds = 1f) { false }
        assertTrue(c.pending.isEmpty())
    }

    @Test
    fun `footstep markers plant the named foot and pause the automatic prints`() {
        val c = TrailWriterComponent(feet = true)
        TrailWriters.footstep(c, "footstep_r", Vector3f(), Vector3f(0f, 0f, 1f), now = 0f)
        assertEquals(-c.footSpacing, (c.pending[0].ax + c.pending[0].bx) / 2f, 1e-4f, "right foot: -X facing +Z")
        assertTrue(c.nextLeft)
        walk(c, speed = 1.4f, seconds = c.markerTimeout * 0.9f)
        assertEquals(1, c.pending.size, "markers are arriving: no automatic prints")
        walk(c, speed = 1.4f, seconds = 3f, start = c.markerTimeout)
        assertTrue(c.pending.size > 1, "once they stop, the strides plant again")

        assertEquals(true, TrailWriters.sideOf("footstep_l"))
        assertEquals(true, TrailWriters.sideOf("FootstepLeft"))
        assertEquals(false, TrailWriters.sideOf("footstep.right"))
        assertEquals(false, TrailWriters.sideOf("footstep_R"))
        assertNull(TrailWriters.sideOf("footstep"))
    }

    // --- Bodies ---------------------------------------------------------------------------------------------------------

    @Test
    fun `a bail queues a body crater along the fall, deeper when faster`() {
        val c = TrailWriterComponent()
        TrailWriters.crater(c, Vector3f(1f, 0f, 2f), Vector3f(1f, -3f, 0f), speed = 12f)
        val hard = c.pending.single()
        assertEquals(TrailStampKind.BODY, hard.kind)
        assertEquals(1f, hard.ax); assertEquals(2f, hard.az)
        assertEquals(1f + c.bodyLength - 2f * c.bodyRadius, hard.bx, 1e-4f, "along the fall's heading (+X)")
        assertEquals(2f, hard.bz, 1e-4f)
        assertEquals(c.bodyStrength, hard.strength)
        TrailWriters.crater(c, Vector3f(), Vector3f(0f, 0f, 1f), speed = c.bodyFullSpeed / 2f)
        assertEquals(c.bodyStrength / 2f, c.pending[1].strength, 1e-5f)
        TrailWriters.crater(c, Vector3f(), Vector3f(0f, 0f, 1f), speed = 0f)
        assertEquals(c.bodyStrength * TrailWriters.MIN_CRATER_SHARE, c.pending[2].strength, 1e-5f, "still a dent standing still")
    }

    // --- Flush ----------------------------------------------------------------------------------------------------------

    @Test
    fun `stamps land only where the ground is under them`() {
        val c = TrailWriterComponent(feet = true)
        edge = 5f
        TrailWriters.plant(c, Vector3f(0f, 0f, 0f), Vector3f(0f, 0f, 1f), left = true)
        TrailWriters.plant(c, Vector3f(8f, 0f, 0f), Vector3f(0f, 0f, 1f), left = true) // past the terrain
        TrailWriters.plant(c, Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f), left = true) // on a box 1 m up
        assertEquals(1, TrailWriters.flush(c, ground, sink))
        assertEquals(1, stamps.size)
        assertTrue(c.pending.isEmpty(), "the rest is dropped, not kept for later")
    }

    @Test
    fun `reset forgets the lines, the strides and the queue`() {
        val c = board().apply { feet = true }
        TrailWriters.wheels(c, boardAt(0f), ground)
        TrailWriters.wheels(c, boardAt(0.1f), ground)
        c.reset()
        assertTrue(c.pending.isEmpty())
        assertTrue(c.lastWheels.isEmpty())
        assertNull(c.lastFeet)
        assertFalse(c.lastMarkerTime.isFinite())
    }

    @Test
    fun `the component is in Add Component, with EN and FR labels and tooltips for every setting`() {
        assertTrue(ComponentType.TRAIL_WRITER.instantiate() is TrailWriterComponent)
        assertEquals(ComponentType.TRAIL_WRITER, TrailWriterComponent().type)
        fun table(name: String) = Properties().also { p -> File("src/main/resources/editor/strings/$name").reader(Charsets.UTF_8).use(p::load) }
        val en = table("ecs.properties").apply { putAll(table("components.properties")) }
        val fr = table("ecs_fr.properties").apply { putAll(table("components_fr.properties")) }
        val fields = TrailWriterComponent::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && !java.lang.reflect.Modifier.isTransient(it.modifiers) }
            .map { it.name }
            .filter { it !in setOf("pending", "lastWheels", "lastFeet", "strideTravel", "nextLeft", "lastMarkerTime") }
        val keys = fields.map { "component.TrailWriterComponent.$it" }
        val all = listOf("component.TrailWriterComponent") + keys + keys.map { "$it.tooltip" }
        assertEquals(emptyList<String>(), all.filterNot { en.containsKey(it) })
        assertEquals(emptyList<String>(), all.filterNot { fr.containsKey(it) })
    }
}
