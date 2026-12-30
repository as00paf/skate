package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/** Bullet logs a warning when a body that already left the space is removed again. */
class BulletBodyRemovalTest {
    private val warnings = ArrayList<String>()
    private val bulletLogger = Logger.getLogger("com.jme3.bullet")
    private val recorder = object : Handler() {
        override fun publish(record: LogRecord) {
            if (record.level.intValue() < Level.WARNING.intValue()) return
            warnings += "${record.message} ${record.parameters?.toList()}"
        }

        override fun flush() = Unit
        override fun close() = Unit
    }
    private lateinit var world: IPhysics3D

    @BeforeEach
    fun setUp() {
        world = PhysicsBackends.create(PhysicsBackend.BULLET)
        bulletLogger.addHandler(recorder)
    }

    @AfterEach
    fun tearDown() {
        bulletLogger.removeHandler(recorder)
        world.destroy()
    }

    private fun box() = GameObject("Box").apply {
        addComponent(Transform(Vector3f(0f, 5f, 0f)))
        addComponent(RigidBody3D(1f))
        addComponent(BoxCollider3D(Vector3f(0.5f)))
    }

    private fun hitsBox() = world.raycastClosest(Vector3f(0f, 10f, 0f), Vector3f(0f, 0f, 0f)) != null

    @Test
    fun removingAnObject_removesItsBodyOnce() {
        val go = box()
        world.add(go)

        world.remove(go)

        assertNull(go.requireComponent<RigidBody3D>().rawBody)
        assertEquals(false, hitsBox(), "the body left the world")
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun rebuildingABodyForANewMass_removesTheOldBodyOnce() {
        val go = box()
        world.add(go)
        go.requireComponent<RigidBody3D>().mass = 3f

        world.add(go)

        assertEquals(true, hitsBox(), "the rebuilt body is in the world")
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun removingABodyByItsHandleAndThenItsObject_isQuiet() {
        val go = box()
        world.add(go)
        world.removeRigidBody(go.requireComponent<RigidBody3D>().rawBody.orFail())

        world.remove(go)

        assertEquals(emptyList<String>(), warnings)
    }
}
