package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager

/**
 * A scene wired like the Engine wires physics: [PhysicsSystem] (fixed steps) plus [PhysicsFrameSystem] (per frame,
 * which moves edit-mode bodies after transform edits). Tests that move bodies by editing transforms go through
 * [frame] instead of calling [PhysicsSystem.onFrame] themselves, so they also prove the frame system is what syncs.
 * The scene starts in edit mode; [play] starts it. [close] destroys the world.
 */
class EditModePhysicsHarness(
    vararg objects: GameObject,
    backend: PhysicsBackend = PhysicsBackend.BULLET,
    /** Systems added before the physics pair, e.g. a TransformSystem or a system under test that reads bodies. */
    extraSystems: List<System> = emptyList(),
) : AutoCloseable {
    val world: IPhysics3D = PhysicsBackends.create(backend)

    /** What the physics system reported, oldest first. */
    val reports = ArrayList<String>()
    val physics = PhysicsSystem(null, null, world, reports::add)
    val scene = Scene().apply {
        addComponent(ScenePhysicsComponent())
        objects.forEach { addChild(it) }
    }
    val manager = SystemManager().apply {
        extraSystems.forEach { addSystem(it) }
        addSystem(physics)
        addSystem(PhysicsFrameSystem(physics))
        loadScene(scene)
        start()
    }

    /** One editor frame: no fixed step runs while [dt] stays below the fixed time step. */
    fun frame(dt: Float = 0f) = manager.update(dt)

    /** Adds [go] in edit mode, as the editor does: the system's body cache is invalidated and a frame runs. */
    fun add(go: GameObject) {
        scene.addChild(go)
        physics.invalidateCache()
        frame()
    }

    fun remove(go: GameObject) {
        scene.removeChild(go)
        physics.invalidateCache()
        frame()
    }

    /** Presses Play; [frames] frames of [dt] then run. */
    fun play(frames: Int = 0, dt: Float = 1f / 60f) {
        scene.start()
        repeat(frames) { frame(dt) }
    }

    /** Stop: edit mode again, with the scene loaded anew. */
    fun stopAndReload() {
        stop()
        manager.loadScene(scene)
    }

    /** Back to edit mode, as Stop does before the scene is reloaded. */
    fun stop() {
        scene.isRunning = false
    }

    override fun close() = world.destroy()
}
