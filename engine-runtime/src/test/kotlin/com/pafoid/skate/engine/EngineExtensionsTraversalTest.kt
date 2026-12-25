package com.pafoid.skate.engine

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.post.PostProcessComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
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
        listOf(Transform(), first, second).forEach { g.attachComponent(it) }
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

    @Test
    fun addComponent_ofAValueTypedAsComponent_replacesOnlyItsOwnType() {
        val transform = Transform()
        val g = GameObject("g").addComponent(transform).addComponent(PointLightComponent())
        val light: Component = PointLightComponent()
        g.addComponent(light)
        assertEquals(listOf(transform, light), g.components)

        val environment = EnvironmentComponent()
        val look: SceneComponent = PostProcessComponent()
        val scene = Scene("s").apply { addComponent(environment) }
        scene.addComponent(look)
        assertTrue(scene.components.containsAll(listOf(environment, look)))
    }
}
