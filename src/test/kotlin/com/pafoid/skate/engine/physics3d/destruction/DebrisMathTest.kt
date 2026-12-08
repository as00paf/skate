package com.pafoid.skate.engine.physics3d.destruction

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** PHY-29c: piece velocity, mass and eviction order of shattered props. */
class DebrisMathTest {

    private fun assertVector(expected: Vector3f, actual: Vector3f) {
        assertEquals(expected.x, actual.x, 1e-5f, "x of $actual")
        assertEquals(expected.y, actual.y, 1e-5f, "y of $actual")
        assertEquals(expected.z, actual.z, 1e-5f, "z of $actual")
    }

    @Test
    fun PieceVelocity_PropMotionPlusSpinPlusPushAwayFromThePoint() {
        // Spinning about +Y at 2 rad/s, a piece 1 m along +X moves at 2 m/s along −Z; pushed 3 m/s away from the point
        val v = DebrisMath.pieceVelocity(
            linear = Vector3f(1f, 0f, 0f),
            angular = Vector3f(0f, 2f, 0f),
            propCenter = Vector3f(5f, 0f, 0f),
            center = Vector3f(6f, 0f, 0f),
            point = Vector3f(6f, -2f, 0f),
            breakImpulse = 3f,
        )

        assertVector(Vector3f(1f, 3f, -2f), v)
    }

    @Test
    fun PieceVelocity_PieceAtThePoint_IsPushedUp_AndNoImpulseAddsNothing() {
        val at = Vector3f(1f, 1f, 1f)

        assertVector(Vector3f(0f, 2f, 0f), DebrisMath.pieceVelocity(Vector3f(), Vector3f(), at, at, at, 2f))
        assertVector(Vector3f(), DebrisMath.pieceVelocity(Vector3f(), Vector3f(), at, Vector3f(3f, 0f, 0f), at, 0f))
    }

    @Test
    fun PieceMass_VolumeShare_OrDensityWithoutPropMass_NeverBelowTheMinimum() {
        val big = FracturePiece("a", 0, emptyList(), Vector3f(), volume = 0.75f)
        val small = FracturePiece("b", 1, emptyList(), Vector3f(), volume = 0.25f)
        val tiny = FracturePiece("c", 2, emptyList(), Vector3f(), volume = 1e-6f)
        val fracture = FractureData(pieces = listOf(big, small, tiny))

        assertEquals(30f, DebrisMath.pieceMass(fracture, big, 40f, Vector3f(1f)), 0.01f)
        // A static prop has no mass: 0.25 m³ scaled ×8 at 500 kg/m³
        assertEquals(1000f, DebrisMath.pieceMass(fracture, small, 0f, Vector3f(2f)), 0.01f)
        assertEquals(DEBRIS_MIN_PIECE_MASS, DebrisMath.pieceMass(fracture, tiny, 40f, Vector3f(1f)))
    }

    @Test
    fun EvictionOrder_SettledOldestFirst_ThenMovingSmallestFirst() {
        val frozen = booleanArrayOf(false, true, false, true, false)
        val order = longArrayOf(0, 3, 1, 2, 4)
        val volume = floatArrayOf(0.5f, 0.1f, 0.2f, 0.9f, 0.2f)

        val eviction = DebrisMath.evictionOrder(5, { frozen[it] }, { order[it] }, { volume[it] })

        // Frozen 3 (spawned 2nd) and 1 (4th); then moving by volume, the 0.2 tie broken by spawn order
        assertEquals(listOf(3, 1, 2, 4, 0), eviction)
    }
}
