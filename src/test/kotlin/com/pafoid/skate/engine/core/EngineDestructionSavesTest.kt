package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * ECS-42: the engine registers its destruction system as a save participant of every [Engine.gameSaves] it opens, so
 * the pause menu's Save and Load (which use that instance) keep broken props.
 */
class EngineDestructionSavesTest {
    @TempDir
    lateinit var saveDir: File

    private val dt = 1f / 60f

    /** A played scene (same GUIDs every session) with the destruction system as [Engine] wires it. */
    private inner class Session {
        val scene = Scene().apply { guid = "scene-guid" }
        val manager = SystemManager()
        val crate = prop("Crate")
        val barrel = prop("Barrel")
        val destruction: DestructionSystem

        private fun prop(name: String) = GameObject(name).apply {
            guid = "guid-$name"
            addComponent(Transform(Vector3f(0f, 1f, 0f)))
            addComponent(RigidBody3D(0f, BodyType.Static))
            addComponent(BoxCollider3D(Vector3f(0.5f)))
            addComponent(DestructibleComponent(mode = DestructionMode.REMOVE, integrity = 100f))
        }.also { scene.addChild(it) }

        init {
            NativeLibraryLoader().loadNativeLibrary()
            val events = EventSystem()
            val physics = PhysicsSystem(mockk(relaxed = true), events)
            destruction = EngineWiring.destruction(events, physics, { null }, {})
            manager.addSystem(physics)
            manager.addSystem(destruction)
            manager.loadScene(scene)
            manager.start()
            scene.start()
            step(2)
        }

        fun step(n: Int = 1) = repeat(n) { manager.update(dt) }
    }

    @Test
    fun PauseMenuSaveAfterABreak_LoadsWithThePropStillBroken() {
        val first = Session()
        val engine = Engine().apply { addSaveParticipant(first.destruction) }
        engine.openGameSaves("Big Island", saveDir)
        first.destruction.breakNow(first.crate, Vector3f())
        first.destruction.damage(first.barrel, 30f, Vector3f())
        first.step(2)
        engine.pauseActions.save!!(first.scene) // the pause menu's Save

        // The next run: the scene file again, unbroken; the participant is registered before the project opens
        val second = Session()
        val next = Engine().apply { addSaveParticipant(second.destruction) }
        next.openGameSaves("Big Island", saveDir)
        assertTrue(next.pauseActions.load!!(second.scene), "the pause menu's Load finds the save")
        second.step(2)

        assertFalse(second.crate in second.scene.children, "the crate stays broken")
        assertTrue(second.crate.getComponent<DestructibleComponent>()!!.broken)
        assertEquals(70f, second.barrel.getComponent<DestructibleComponent>()!!.integrity, 1e-4f)
    }

    @Test
    fun Participants_FollowTheOpenGameSaves_AndLeaveOnClose() {
        val writes = mutableListOf<String>()
        val participant = object : SaveParticipant {
            override fun write(save: SaveGame) { writes += "write" }
            override fun read(save: SaveGame) {}
        }
        val engine = Engine()
        val marble = engine.openGameSaves("Marble Run", File(saveDir, "marble"))
        engine.addSaveParticipant(participant)
        engine.addSaveParticipant(participant)
        marble.capture(Scene())
        assertEquals(1, writes.size, "registered once with the saves already open")

        val tetris = engine.openGameSaves("Tetris", File(saveDir, "tetris"))
        marble.capture(Scene())
        assertEquals(1, writes.size, "the previous project's saves no longer write it")
        tetris.capture(Scene())
        assertEquals(2, writes.size, "the new project's saves do")

        engine.closeGameSaves()
        tetris.capture(Scene())
        assertEquals(2, writes.size, "closing unregisters it")
    }
}
