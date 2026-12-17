package com.pafoid.skate.engine.utils

import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WorldAxesTest {

    @Test
    fun WorldAxes_AreUnitBasisVectorsWithYUp() {
        assertEquals(Vector3f(1f, 0f, 0f), Vector3f(UNIT_X))
        assertEquals(Vector3f(0f, 1f, 0f), Vector3f(WORLD_UP))
        assertEquals(Vector3f(0f, 0f, 1f), Vector3f(UNIT_Z))
    }

    @Test
    fun WorldAxes_SurviveJomlCallsThatTakeThemAsSource() {
        val m = Matrix4f().rotateX(1f).rotateZ(0.5f)
        m.transformDirection(WORLD_UP, Vector3f())
        m.rotate(0.3f, WORLD_UP)
        Vector3f(2f, 0f, 0f).cross(WORLD_UP)
        assertEquals(Vector3f(0f, 1f, 0f), Vector3f(WORLD_UP))
    }
}
