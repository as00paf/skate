package com.pafoid.skate.engine.environment

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class OceanSceneLookupTest {
    private val lookup = OceanSceneLookup()

    private fun ocean(name: String) = GameObject(name).apply { addComponent(OceanComponent(waves = mutableListOf())) }

    private fun terrain(name: String, size: Float?) = GameObject(name).apply {
        addComponent(Transform())
        val terrain = TerrainComponent(sizeMetres = size ?: 64f, sampleSpacing = 4f, chunkQuads = 16)
        if (size != null) build(terrain)
        addComponent(terrain)
    }

    /** Small and coarse: sizes are whole 64 m chunks. */
    private fun build(t: TerrainComponent) = t.runtime.ensureBuilt(t.key(1L), parallel = false)

    private fun scene(vararg children: GameObject) = GameObject("Root").apply { children.forEach { addChild(it) } }

    @Test
    fun repeatedCalls_WalkTheTreeOnce_AndMatchTheWalks() {
        val sea = ocean("Sea")
        val big = terrain("Big", 128f)
        val root = scene(GameObject("Group").apply { addChild(terrain("Small", 64f)); addChild(big) }, sea)

        repeat(100) {
            assertSame(sea.getComponent<OceanComponent>(), lookup.ocean(root))
            assertSame(big, lookup.terrain(root))
        }
        assertEquals(1, lookup.walks, "no walk per call while the structure is unchanged")
        assertSame(OceanRuntime.find(root), lookup.ocean(root))
        assertSame(OceanRuntime.findTerrain(root), lookup.terrain(root))
    }

    @Test
    fun removalAndAdd_ReResolve() {
        val first = ocean("First")
        val island = terrain("Island", 64f)
        val root = scene(first, island)
        assertSame(first.getComponent<OceanComponent>(), lookup.ocean(root))
        assertSame(island, lookup.terrain(root))

        root.removeChild(first)
        root.removeChild(island)
        assertNull(lookup.ocean(root), "a removed ocean is gone")
        assertNull(lookup.terrain(root), "a removed terrain is gone")

        val second = ocean("Second")
        val shore = terrain("Shore", 64f)
        root.addChild(second)
        root.addChild(shore)
        assertSame(second.getComponent<OceanComponent>(), lookup.ocean(root), "an added ocean is found")
        assertSame(shore, lookup.terrain(root), "an added terrain is found")

        assertEquals(3, lookup.walks, "one walk per structure change")

        second.addComponent(Transform()) // a component added is a structure change too
        lookup.ocean(root)
        assertEquals(4, lookup.walks)
    }

    @Test
    fun enabledFlagsAndLateBuilds_ApplyWithoutAStructureChange() {
        val first = ocean("First")
        val second = ocean("Second")
        val unbuilt = terrain("Late", null)
        val root = scene(first, second, terrain("Built", 64f), unbuilt)
        lookup.ocean(root)

        first.requireComponent<OceanComponent>().enabled = false
        assertSame(second.getComponent<OceanComponent>(), lookup.ocean(root), "the next enabled one")

        unbuilt.requireComponent<TerrainComponent>().apply { sizeMetres = 256f }.let(::build)
        assertSame(unbuilt, lookup.terrain(root), "a terrain built after the walk counts at its new size")
        unbuilt.requireComponent<TerrainComponent>().enabled = false
        assertSame(root.children[2], lookup.terrain(root), "a disabled terrain does not")
        assertEquals(1, lookup.walks)
    }

    @Test
    fun anotherRoot_WalksAgain() {
        val a = ocean("A")
        val b = ocean("B")
        val rootA = scene(a)
        val rootB = scene(b)
        assertSame(a.getComponent<OceanComponent>(), lookup.ocean(rootA))
        assertSame(b.getComponent<OceanComponent>(), lookup.ocean(rootB))
        assertEquals(2, lookup.walks)
    }
}
