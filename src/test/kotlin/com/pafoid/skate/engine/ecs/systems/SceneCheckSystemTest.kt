package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneChecks
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ECS-45: the Ocean is in the component registry, and a second enabled Ocean in a scene is warned about once. */
class SceneCheckSystemTest {
    private val warnings = mutableListOf<String>()
    private val scene = Scene("Island")
    private val manager = SystemManager().apply { addSystem(SceneCheckSystem { warnings += it }) }

    /** An object with an Ocean added through the registry, as Add Component does. */
    private fun sea(name: String, parent: GameObject = scene) = GameObject(name).also { go ->
        go.addComponent(ComponentType.OCEAN.instantiate()!!)
        parent.addChild(go)
    }

    private fun frame() = manager.update(1f / 60f)

    @Test
    fun ComponentRegistry_OceanIsAddable_InstantiatesMapsBackAndRoundTrips() {
        assertTrue(ComponentType.OCEAN.addable)
        val ocean = ComponentType.OCEAN.instantiate()
        assertTrue(ocean is OceanComponent)
        assertEquals(ComponentType.OCEAN, ocean!!.type)

        val go = GameObject("Sea").addComponent(ocean)
        assertSame(ocean, go.getComponent(ComponentType.OCEAN))
        val serializer = Serializer()
        assertEquals(ocean, serializer.decode<Component>(serializer.encode<Component>(ocean)))
    }

    @Test
    fun ASecondOcean_IsWarnedOnce_NamingTheOneInUse() {
        manager.loadScene(scene)
        sea("Sea")
        frame()
        assertTrue(warnings.isEmpty(), "one ocean is fine: $warnings")

        val group = GameObject("Props").also { scene.addChild(it) }
        sea("Sea 2", parent = group)
        frame()
        assertEquals(1, warnings.size)
        assertTrue("2 Oceans" in warnings.single() && "on 'Sea'" in warnings.single() && "'Sea 2'" in warnings.single(), warnings.single())

        scene.addChild(GameObject("Rock")) // another structural change: the same warning is not repeated
        frame()
        frame()
        assertEquals(1, warnings.size)
    }

    @Test
    fun FixingTheSecondOcean_ClearsIt_AndAddingOneAgainWarnsAgain() {
        manager.loadScene(scene)
        sea("Sea")
        val extra = sea("Sea 2")
        frame()
        assertEquals(1, warnings.size, "a scene loaded with two oceans is warned about")

        scene.removeChild(extra)
        frame()
        sea("Sea 3")
        frame()
        assertEquals(2, warnings.size)
        assertTrue("'Sea 3'" in warnings.last(), warnings.last())
    }

    @Test
    fun DisabledOceans_AreNoConflict_AndTheFirstIsInHierarchyOrder() {
        val island = GameObject("Island group").also { scene.addChild(it) }
        sea("Lagoon", parent = island)
        sea("Off").getComponent<OceanComponent>()!!.enabled = false
        assertNull(SceneChecks.secondOcean(scene), "a disabled ocean is never used, so it is no conflict")

        sea("Sea")
        val warning = SceneChecks.secondOcean(scene)!!
        assertTrue("on 'Lagoon'" in warning && "on 'Sea'" in warning.substringAfter("Remove"), warning)
    }
}
