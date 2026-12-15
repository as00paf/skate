package com.pafoid.skate.engine

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** The allocation-light traversal keeps its order and results. */
class EngineExtensionsTraversalTest {

    private fun go(name: String, vararg children: GameObject) = GameObject(name).also { p -> children.forEach { p.addChild(it) } }

    @Test
    fun getAllChildren_isDepthFirst_eachBeforeItsChildren() {
        val root = go("root", go("a", go("a1", go("a1x")), go("a2")), go("b"), go("c", go("c1")))
        assertEquals(listOf("a", "a1", "a1x", "a2", "b", "c", "c1"), root.getAllChildren().map { it.name })
        assertEquals(emptyList<GameObject>(), go("leaf").getAllChildren())
    }

    @Test
    fun getComponent_returnsTheFirstOfItsType_orNull() {
        val g = GameObject("g")
        assertNull(g.getComponent<Transform>())
        val first = PointLightComponent(intensity = 1f)
        val second = PointLightComponent(intensity = 2f)
        // addComponent replaces one of the same type; the list itself may hold two
        g.components += listOf(Transform(), first, second)
        assertSame(first, g.getComponent<PointLightComponent>())
    }

    @Test
    fun getAllComponents_followsTheChildrenOrder_andSkipsTheRoot() {
        val lights = List(3) { PointLightComponent(intensity = it.toFloat()) }
        val a = go("a").apply { addComponent(lights[0]) }
        val a1 = go("a1").apply { addComponent(lights[1]) }
        a.addChild(a1)
        val b = go("b").apply { addComponent(Transform()); addComponent(lights[2]) }
        val root = go("root", a, b).apply { addComponent(PointLightComponent()) }
        val found = root.getAllComponents<PointLightComponent>()
        assertEquals(3, found.size)
        lights.forEachIndexed { i, l -> assertSame(l, found[i]) }
    }
}
