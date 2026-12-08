package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.environment.OceanMask
import com.pafoid.skate.engine.environment.WaterSample
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.events.WaterExited
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-16: PhysicsSystem floats scene bodies in scene water and publishes water events while the scene runs. */
class PhysicsSystemWaterTest {

    @Test
    fun runningScene_FloatsACrateInAPool_AndPublishesWaterEntered() {
        NativeLibraryLoader().loadNativeLibrary()
        val events = EventSystem()
        val entered = mutableListOf<WaterEntered>()
        events.subscribe<WaterEntered> { entered += it }
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), events)
        val manager = SystemManager().apply { addSystem(physics); start() }

        val pool = GameObject("Pool").apply {
            addComponent(Transform(Vector3f(0f, 1f, 0f)).also { it.worldMatrix.translation(0f, 1f, 0f) })
            addComponent(WaterComponent(sizeX = 6f, sizeZ = 6f, depth = 3f, waves = mutableListOf()))
        }
        val crate = GameObject("Crate").apply {
            addComponent(Transform(Vector3f(0f, 2f, 0f)))
            addComponent(RigidBody3D(400f))
            addComponent(BoxCollider3D(Vector3f(0.5f)))
        }
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            addChild(pool)
            addChild(crate)
        }
        manager.loadScene(scene)
        scene.isRunning = true

        repeat(600) { manager.update(1f / 60f) }

        val y = crate.getComponent<RigidBody3D>()!!.getWorldPosition().y
        // 400 kg/m³: 40 % under, centre 0.1 m above the surface at y = 1
        assertEquals(1.1f, y, 0.06f)
        assertEquals(listOf(WaterEntered(pool, crate)), entered)
        val sample = WaterSample()
        assertTrue(physics.waterQueries.sample(0f, 0f, 0f, sample))
        assertEquals(1f, sample.surfaceY, 1e-5f)
    }
    /**
     * PHY-58: a crate floats on the ocean; one over land (the mask's east side) and one inside the rectangle of a
     * bounded water that cuts the ocean (a raised tank, its floor above the sea) fall; entering and leaving publish water events.
     */
    @Test
    fun runningScene_FloatsACrateOnTheOcean_NotOnLandNorInACutOut_AndPublishesWaterEvents() {
        NativeLibraryLoader().loadNativeLibrary()
        val events = EventSystem()
        val entered = mutableListOf<WaterEntered>()
        val exited = mutableListOf<WaterExited>()
        events.subscribe<WaterEntered> { entered += it }
        events.subscribe<WaterExited> { exited += it }
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true), events)
        val manager = SystemManager().apply { addSystem(physics); start() }

        val oceanComponent = OceanComponent(seaLevel = 0f, waves = mutableListOf())
        // Sea west of x = 4 (10 m deep), land east of it
        oceanComponent.runtime.useMask(OceanMask.build(-40f, -40f, 8f, 11, 0f) { i, _ -> if (i >= 6) 5f else -10f })
        val ocean = GameObject("Ocean").apply { addComponent(oceanComponent) }
        val pool = GameObject("Pool").apply {
            addComponent(Transform(Vector3f(-24f, 30f, 24f)).also { it.worldMatrix.translation(-24f, 30f, 24f) })
            addComponent(WaterComponent(sizeX = 6f, sizeZ = 6f, depth = 1f, waves = mutableListOf(), cutsOcean = true))
        }
        fun crate(name: String, x: Float, z: Float) = GameObject(name).apply {
            addComponent(Transform(Vector3f(x, 1f, z)))
            addComponent(RigidBody3D(400f))
            addComponent(BoxCollider3D(Vector3f(0.5f)))
        }
        val atSea = crate("AtSea", -24f, 0f)
        val onLand = crate("OnLand", 24f, 0f)
        val inCut = crate("InCut", -24f, 24f)
        val scene = Scene().apply {
            addComponent(ScenePhysicsComponent())
            listOf(ocean, pool, atSea, onLand, inCut).forEach(::addChild)
        }
        manager.loadScene(scene)
        scene.isRunning = true

        repeat(600) { manager.update(1f / 60f) }

        fun y(go: GameObject) = go.getComponent<RigidBody3D>()!!.getWorldPosition().y
        // 400 kg/m³ in 1025 kg/m³ sea: 39 % under, centre 0.11 m above the surface at y = 0
        assertEquals(0.11f, y(atSea), 0.06f)
        assertTrue(y(onLand) < -20f, "no sea on land: ${y(onLand)}")
        assertTrue(y(inCut) < -20f, "no sea in the cut-out: ${y(inCut)}")
        assertEquals(listOf(WaterEntered(ocean, atSea)), entered)
        assertTrue(exited.isEmpty())

        oceanComponent.enabled = false
        manager.update(1f / 60f)
        assertEquals(listOf(WaterExited(ocean, atSea)), exited)
    }
}
