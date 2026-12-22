package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Quaternionf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FollowTargetHeadingTest {

    private val go = GameObject("Walker").addComponent(Transform())
    private val transform get() = go.requireComponent<Transform>()

    @Test
    fun WithoutABody_TheHeadingComesFromTheOrientation() {
        transform.setOrientation(Quaternionf().rotationY(1f))
        assertEquals(1f, followTarget(go).yaw, 1e-5f)
    }

    @Test
    fun AnOrientationWrittenAfterTheEuler_Wins() {
        transform.rotation.y = 90f
        transform.setOrientation(Quaternionf().rotationY(-2f))
        assertEquals(-2f, followTarget(go).yaw, 1e-5f)
    }

    @Test
    fun AnEulerWrite_IsSeenThroughTheOrientation() {
        transform.rotation.y = 90f
        assertEquals((Math.PI / 2).toFloat(), followTarget(go).yaw, 1e-5f)
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
