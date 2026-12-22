package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ParticleBurstPoolTest {
    private val scene = Scene().also { it.start() }
    private val pool = ParticleBurstPool("Puff", maxLive = 2)

    private fun startOne(suffix: String = "x", at: Vector3f = Vector3f()): ParticleBurstPool.Burst {
        val b = pool.acquire().orFail()
        b.emitter.lifetimeMax = 1f
        pool.start(scene, b, suffix, at)
        b.emitter.play() // playing: not finished until it stops
        return b
    }

    @Test
    fun Start_AddsARuntimeOnlyNamedBurstAtThePoint() {
        assertTrue(pool.update(scene, 0f))
        val b = startOne("wood", Vector3f(1f, 2f, 3f))

        assertSame(b.go, scene.children.single())
        assertEquals("Puff:wood", b.go.name)
        assertTrue(b.go.isRuntimeOnly, "never saved")
        val t = b.go.requireComponent<Transform>()
        assertEquals(Vector3f(1f, 2f, 3f), t.translation)
        val world = t.worldMatrix.getTranslation(Vector3f())
        assertEquals(Vector3f(1f, 2f, 3f), world, "placed before the transforms update")
        assertEquals(1, pool.liveCount)
    }

    @Test
    fun AtTheCap_AcquireReturnsNull_AndReleaseReturnsAnUnstartedBurstToThePool() {
        pool.update(scene, 0f)
        startOne(); startOne()
        assertTrue(pool.isFull)
        assertNull(pool.acquire())

        pool.dropAll()
        val held = pool.acquire()
        val unused = pool.acquire().orFail()
        assertNotNull(held)
        pool.release(unused)
        assertEquals(0, pool.liveCount)
        assertEquals(1, pool.pooledCount, "one still held by the caller, one released")
        assertSame(unused, pool.acquire(), "the released object is reused")
    }

    @Test
    fun ABurstOutlivingItsLongestParticle_IsRecycled_AndItsObjectReused() {
        pool.update(scene, 0f)
        val b = startOne()

        pool.update(scene, 1f) // lifetimeMax, within the grace
        assertEquals(1, pool.liveCount)
        pool.update(scene, ParticleBurstPool.GRACE + 0.01f)
        assertEquals(0, pool.liveCount)
        assertTrue(scene.children.isEmpty(), "out of the scene")
        assertEquals(1, pool.pooledCount)

        assertSame(b, pool.acquire())
    }

    @Test
    fun ABurstWhoseParticlesAllDied_IsRecycledOnceOlderThanTheMinimumAge() {
        pool.update(scene, 0f)
        val b = pool.acquire().orFail()
        pool.start(scene, b, "x", Vector3f()) // never played: finished, no particle

        pool.update(scene, ParticleBurstPool.MIN_AGE / 2)
        assertEquals(1, pool.liveCount, "kept until its first step has emitted")
        pool.update(scene, ParticleBurstPool.MIN_AGE)
        assertEquals(0, pool.liveCount)
    }

    @Test
    fun ABurstSomethingElseRemoved_IsRecycledOnTheNextUpdate() {
        pool.update(scene, 0f)
        val b = startOne()
        scene.removeChild(b.go)

        pool.update(scene, 0f)
        assertEquals(0, pool.liveCount)
        assertEquals(1, pool.pooledCount)
    }

    @Test
    fun StoppedOrAnotherScene_DropsEveryLiveBurst() {
        pool.update(scene, 0f)
        startOne()
        val other = Scene().also { it.start() }
        assertTrue(pool.update(other, 0f))
        assertEquals(0, pool.liveCount, "the scene changed")
        assertTrue(scene.children.isEmpty())

        val b = pool.acquire().orFail()
        pool.start(other, b, "x", Vector3f())
        other.isRunning = false
        assertFalse(pool.update(other, 0f), "not running: start nothing")
        assertEquals(0, pool.liveCount)
        assertTrue(other.children.isEmpty())
    }

    @Test
    fun Destroy_DropsTheLiveBursts_AndForgetsThePooledOnes() {
        pool.update(scene, 0f)
        startOne()
        pool.destroy()
        assertEquals(0, pool.liveCount)
        assertEquals(0, pool.pooledCount)
        assertTrue(scene.children.isEmpty())
    }
}
