package com.pafoid.skate.engine.ecs.replay

import com.pafoid.skate.engine.ecs.GameObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LifecycleTrackTest {

    private val settings =
        ReplaySettings(seconds = 2f, recordRate = 10f, movingEntities = 8, entities = 16, keyframeInterval = 4)

    @Test
    fun LifecycleTrack_EntitySpawnedLaterIsHiddenBeforeItsSpawn() {
        val player = entity("Player")
        val scene = sceneWith(player)
        val buffer = ReplayBuffer(settings)
        buffer.record(scene, 0.0)
        buffer.record(scene, 0.1)
        val debris = entity("Debris", 2f)
        scene.addChild(debris)
        buffer.record(scene, 0.2)

        val playback = ReplayPlayback(buffer)
        playback.enter(scene)
        playback.seek(0.05)
        playback.apply(scene)
        assertFalse(debris.isVisible, "not spawned yet at 0.05 s")
        assertTrue(player.isVisible)
        playback.seek(0.2)
        playback.apply(scene)
        assertTrue(debris.isVisible)

        playback.seek(0.0)
        playback.apply(scene)
        playback.exit(scene)
        assertTrue(debris.isVisible, "leaving replay restores live visibility")
    }

    @Test
    fun LifecycleTrack_DestroyedEntityGetsAStandInThatFollowsItsTransformsAndLeavesOnExit() {
        val projectile = entity("Projectile")
        val scene = sceneWith(entity("Player", 1f), projectile)
        val lifecycle = LifecycleTrack(spawner = { _, _, name -> entity("$name (replay)") })
        val buffer = ReplayBuffer(settings, listOf(lifecycle, TransformTrack(settings)))
        buffer.record(scene, 0.0)
        projectile.transform.translation.x = 4f
        buffer.record(scene, 0.1)
        scene.removeChild(projectile)
        buffer.record(scene, 0.2)

        val playback = ReplayPlayback(buffer)
        playback.enter(scene)
        playback.seek(0.1)
        playback.apply(scene)
        val standIn = scene.children.single { it.name == "Projectile (replay)" }
        assertTrue(standIn.isRuntimeOnly)
        assertTrue(standIn.isVisible)
        assertEquals(4f, standIn.transform.translation.x)

        playback.seek(0.2)
        playback.apply(scene)
        assertFalse(standIn.isVisible, "destroyed at 0.2 s")

        playback.exit(scene)
        assertNull(scene.children.firstOrNull { it.name == "Projectile (replay)" })
        assertEquals(projectile, buffer.entities.objectAt(buffer.entities.find(projectile.guid)))
    }

    @Test
    fun LifecycleTrack_WithoutSpawnerCountsMissingEntities() {
        val gone = entity("Gone")
        val scene = sceneWith(gone)
        val lifecycle = LifecycleTrack()
        val buffer = ReplayBuffer(settings, listOf(lifecycle))
        buffer.record(scene, 0.0)
        scene.removeChild(gone)
        buffer.record(scene, 0.1)

        val playback = ReplayPlayback(buffer)
        playback.enter(scene)
        playback.seek(0.0)
        playback.apply(scene)

        assertEquals(1, lifecycle.missingEntities)
        assertTrue(lifecycle.isAliveAt(0, 0))
        assertFalse(lifecycle.isAliveAt(0, 1))
        playback.exit(scene)
    }

    @Test
    fun LifecycleTrack_DeadObjectsCountAsDestroyed() {
        val crate: GameObject = entity("Crate")
        val scene = sceneWith(crate)
        val lifecycle = LifecycleTrack()
        val buffer = ReplayBuffer(settings, listOf(lifecycle))
        buffer.record(scene, 0.0)
        crate.isDead = true
        buffer.record(scene, 0.1)

        assertTrue(lifecycle.isAliveAt(0, 0))
        assertFalse(lifecycle.isAliveAt(0, 1))
    }
}
