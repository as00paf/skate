package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptHierarchy
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Quaternionfc
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Scripts read and write the Transform's quaternion; Euler writes in place keep working. */
class ScriptTransformOrientationTest {

    private fun near(expected: Quaternionfc, actual: Quaternionfc) =
        assertTrue(abs(Quaternionf(expected).dot(Quaternionf(actual))) > 1 - 1e-5f, "expected $expected, was $actual")

    private fun GameObject.requiredTransform(): Transform =
        requireNotNull(getComponent<Transform>()) { "$name has no Transform" }

    private fun yaw(degrees: Float) = Quaternionf().rotationY(Math.toRadians(degrees.toDouble()).toFloat())

    @Test
    fun Orientation_FollowsRotationWrittenInPlace() {
        val t = Transform()
        val st = ScriptEntityImpl(GameObject("e").addComponent(t)).transform

        st.rotation.y += 90f

        near(yaw(90f), st.orientation)
    }

    @Test
    fun SetOrientation_SetsTheTransformAndItsEulerView() {
        val t = Transform()
        val st = ScriptEntityImpl(GameObject("e").addComponent(t)).transform

        st.setOrientation(Quaternionf(yaw(45f)).scale(3f))

        near(yaw(45f), t.orientation)
        assertEquals(45f, st.rotation.y, 1e-3f)
        assertEquals(0f, st.rotation.x, 1e-3f)
    }

    @Test
    fun Orientation_IsACopy_AndBadQuaternionsAreIgnored() {
        val t = Transform()
        val st = ScriptEntityImpl(GameObject("e").addComponent(t)).transform
        st.setOrientation(yaw(30f))

        (st.orientation as Quaternionf).set(yaw(120f))
        st.setOrientation(Quaternionf(0f, 0f, 0f, 0f))
        st.setOrientation(Quaternionf(Float.NaN, 0f, 0f, 1f))

        near(yaw(30f), t.orientation)
    }

    @Test
    fun SetParent_KeepsTheWorldRotationExactly_NearGimbalLock() {
        val scene = Scene()
        val hand = GameObject("Hand").addComponent(Transform().apply { rotation.set(0f, 90f, 0f) })
            .also { scene.addChild(it) }
        val ball = GameObject("Ball").addComponent(Transform().apply { rotation.set(30f, 89.9f, 60f) })
            .also { scene.addChild(it) }
        val before = ScriptHierarchy.world(ball)

        assertTrue(ScriptEntityImpl(ball).setParent(ScriptEntityImpl(hand)))

        val after = ScriptHierarchy.world(ball)
        assertTrue(before.equals(after, 1e-4f), "expected $before, was $after")
        near(
            Quaternionf().setFromUnnormalized(Matrix4f(before)),
            Quaternionf(hand.requiredTransform().orientation).mul(ball.requiredTransform().orientation),
        )
    }

    @Test
    fun LuaScript_ReadsAndSetsOrientation_AndWritesRotationInPlace() {
        val transform = Transform()
        val logs = mutableListOf<String>()
        val errors = mutableListOf<ScriptError>()
        val component = ScriptComponent("turn.lua", mutableMapOf()).also {
            GameObject("hero").apply { addComponent(transform); addComponent(it) }
        }
        var text = """
            function onUpdate(ctx, dt)
              local t = ctx.entity.transform
              t.rotation.y = t.rotation.y + 90
              local q = t.orientation
              ctx.log.info("q " .. math.floor(q.y * 1000 + 0.5) .. " " .. math.floor(q.w * 1000 + 0.5))
              t.orientation = { x = 0, y = 0, z = 0.7071068, w = 0.7071068 }
            end
        """.trimIndent()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            sceneRoot = { Scene() },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { text },
            reloadCheckInterval = 0f,
        )

        runtime.update(listOf(component), 0.5f)

        assertEquals(emptyList(), errors)
        assertTrue(logs.any { it.contains("q 707 707") }, "logs: $logs")
        assertEquals(90f, transform.rotation.z, 1e-3f)
        assertEquals(0f, transform.rotation.y, 1e-3f)

        text = """
            function onUpdate(ctx, dt)
              ctx.entity.transform.setOrientation({ x = 0, y = 0.7071068, z = 0, w = 0.7071068 })
            end
        """.trimIndent()
        runtime.update(listOf(component), 0.5f)

        assertEquals(emptyList(), errors)
        near(yaw(90f), transform.orientation)
    }
}
