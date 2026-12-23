package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneChecks
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SceneCheckSystemTest {
    private val warnings = mutableListOf<String>()
    private val scene = Scene("Island")
    private val manager = SystemManager().apply { addSystem(SceneCheckSystem { warnings += it }) }

    private fun sea(name: String, parent: GameObject = scene) = GameObject(name).also { go ->
        go.addComponent(OceanComponent())
        parent.addChild(go)
    }

    private fun frame() = manager.update(1f / 60f)

    @Test
    fun ComponentRegistry_OceanIsAddable_InstantiatesMapsBackAndRoundTrips() {
        assertTrue(ComponentRegistry.entry(OceanComponent::class)?.addable == true)
        val ocean = requireNotNull(ComponentRegistry.entry(OceanComponent::class)?.create?.invoke())
        assertTrue(ocean is OceanComponent)
        assertTrue(ComponentRegistry.isRegistered(OceanComponent::class))

        val go = GameObject("Sea").addComponent(ocean)
        assertSame(ocean, go.components.single { it is OceanComponent })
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
        sea("Off").requireComponent<OceanComponent>().enabled = false
        assertNull(SceneChecks.secondOcean(scene), "a disabled ocean is never used, so it is no conflict")

        sea("Sea")
        val warning = SceneChecks.secondOcean(scene).orFail()
        assertTrue("on 'Lagoon'" in warning && "on 'Sea'" in warning.substringAfter("Remove"), warning)
    }
}
