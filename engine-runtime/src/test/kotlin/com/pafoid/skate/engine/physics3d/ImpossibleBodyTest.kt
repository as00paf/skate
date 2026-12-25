package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.CustomCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.lang.reflect.Modifier

class ImpossibleBodyTest {
    private val start = Vector3f(5f, 3f, 0f)

    private fun solid(name: String, collider: Component, at: Vector3f, layer: Int = 1) = GameObject(name)
        .addComponent(Transform(Vector3f(at)))
        .addComponent(RigidBody3D().apply { collisionLayer = layer })
        .also { go -> addAny(go, collider) }

    private fun addAny(go: GameObject, component: Component) {
        when (component) {
            is BoxCollider3D -> go.addComponent(component)
            is CapsuleCollider3D -> go.addComponent(component)
            is CylinderCollider3D -> go.addComponent(component)
            is CustomCollider3D -> go.addComponent(component)
            else -> error("no case for $component")
        }
    }

    private fun impossible(): Map<GameObject, String> = mapOf(
        solid("Bad", BoxCollider3D(margin = 0f), start) to "Box Collider > Margin is 0.0",
        solid("Bad", CylinderCollider3D(margin = 0f), start) to "Cylinder Collider > Margin is 0.0",
        solid("Bad", BoxCollider3D(Vector3f(-1f, 1f, 1f)), start) to "Box Collider > Half Extents is (-1.0, 1.0, 1.0)",
        solid("Bad", BoxCollider3D(), start, layer = 0) to "Rigid Body > Collision Layer has no layer",
        solid("Bad", BoxCollider3D(), start, layer = 3) to "Rigid Body > Collision Layer has 2 layers",
        character(0) to "Character Body > Collision Layer has no layer",
        character(3) to "Character Body > Collision Layer has 2 layers",
    )

    private fun character(layer: Int) = GameObject("Bad")
        .addComponent(Transform(Vector3f(start)))
        .addComponent(CharacterBody3D(collisionLayer = layer))

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun ImpossibleBody_CostsOnlyItsObjectThePhysics_AndIsNamedAtLoadPlayAndStop(backend: PhysicsBackend) {
        for ((bad, field) in impossible()) {
            val good = solid("Good", BoxCollider3D(), Vector3f(0f, 10f, 0f))
            val room = GameObject("Room").addComponent(Transform()).apply { addChild(bad) }
            EditModePhysicsHarness(room, good, backend = backend).use { h ->
                fun named(moment: String) {
                    assertEquals(1, h.reports.size, "$field $moment: ${h.reports}")
                    assertTrue(h.reports.single().let { "'Room/Bad'" in it && field in it }, h.reports.single())
                    h.reports.clear()
                }
                h.frame()
                named("at load")

                h.play(10)
                named("in Play")
                assertTrue(good.requireComponent<Transform>().translation.y < 10f, "$field: the other object falls")
                assertEquals(start, bad.requireComponent<Transform>().translation, field)

                h.stopAndReload()
                named("at Stop")
                assertEquals(1, h.physics.worldBodyCount, field)
            }
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun ImpossibleBody_ValueBrokenWhileEditing_IsNamedAtPlay_AndTheRepairedObjectGetsItsBody(backend: PhysicsBackend) {
        val box = solid("Bad", BoxCollider3D(), start)
        EditModePhysicsHarness(box, backend = backend).use { h ->
            h.frame()
            assertNotNull(box.requireComponent<RigidBody3D>().rawBody)
            box.requireComponent<BoxCollider3D>().margin = 0f

            h.play(5)
            assertEquals(1, h.reports.size, h.reports.toString())
            assertNull(box.requireComponent<RigidBody3D>().rawBody)
            assertEquals(start, box.requireComponent<Transform>().translation)

            h.stopAndReload()
            box.requireComponent<BoxCollider3D>().margin = 0.04f
            h.frame()
            assertNotNull(box.requireComponent<RigidBody3D>().rawBody)
        }
    }

    @Test
    fun ImpossibleBody_ColliderOnlyTheBackendRefuses_IsNamedOnce_AndBuiltOnceRepaired() {
        val line = List(5) { Vector3f(it.toFloat(), 0f, 0f) }
        val hull = CustomCollider3D(line.map { Vector3f(it) })
        val bad = solid("Bad", hull, start)
        EditModePhysicsHarness(bad, backend = PhysicsBackend.JOLT).use { h ->
            repeat(3) { h.frame() }
            assertEquals(1, h.reports.size, h.reports.toString())
            assertTrue("'Bad'" in h.reports.single(), h.reports.single())

            hull.hullPoints.forEachIndexed { i, p -> p.set(CustomCollider3D().hullPoints[i]) }
            h.frame()
            assertNotNull(bad.requireComponent<RigidBody3D>().rawBody)
        }
    }

    private val extremes = listOf(-1f, 0f, 1e30f, Float.NaN, Float.POSITIVE_INFINITY)

    /** Every number of the physics components of [make]'s object, one at a time, at each extreme. */
    private fun forEachExtreme(make: () -> GameObject, test: (GameObject, String) -> Unit) {
        make().components.forEachIndexed { index, component ->
            for (field in component.javaClass.declaredFields) {
                if (Modifier.isStatic(field.modifiers) || Modifier.isTransient(field.modifiers)) continue
                field.isAccessible = true
                for (value in extremes) {
                    val go = make()
                    val target = go.components[index]
                    when (field.type) {
                        Float::class.java -> field.set(target, value)
                        Int::class.java -> field.set(target, value.toInt())
                        Vector3f::class.java -> (field.get(target) as Vector3f?)?.x = value
                        else -> continue
                    }
                    test(go, "${component.javaClass.simpleName}.${field.name} = $value")
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class)
    fun ImpossibleBody_NoExtremeValueStopsLoadPlayOrStop(backend: PhysicsBackend) {
        val objects = listOf(
            { solid("Bad", BoxCollider3D(), start) },
            { solid("Bad", CapsuleCollider3D(), start) },
            { solid("Bad", CylinderCollider3D(), start) },
            { character(1) },
        )
        for (make in objects) forEachExtreme(make) { go, case ->
            runCatching {
                EditModePhysicsHarness(go, backend = backend).use { h ->
                    h.frame()
                    h.play(3)
                    h.stopAndReload()
                }
            }.onFailure { if (it is Exception) throw AssertionError("$backend, $case", it) }
        }
    }
}
