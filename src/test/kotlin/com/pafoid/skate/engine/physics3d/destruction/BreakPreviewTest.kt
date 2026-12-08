package com.pafoid.skate.engine.physics3d.destruction

import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** PHY-29f: the editor's "Break now" preview moves pieces ballistically and leaves anchored ones. */
class BreakPreviewTest {
    private fun cube(center: Vector3f) =
        listOf(-0.1f, 0.1f).flatMap { x -> listOf(-0.1f, 0.1f).flatMap { y -> listOf(-0.1f, 0.1f).map { z -> Vector3f(center).add(x, y, z) } } }

    private val data = FractureData(
        pieces = listOf(
            FracturePiece("left", 0, cube(Vector3f(-1f, 0f, 0f)), Vector3f(-1f, 0f, 0f), volume = 1f),
            FracturePiece("right", 1, cube(Vector3f(1f, 0f, 0f)), Vector3f(1f, 0f, 0f), volume = 1f),
            FracturePiece("base", 2, cube(Vector3f(0f, -1f, 0f)), Vector3f(0f, -1f, 0f), volume = 2f, anchored = true),
        ),
    )

    private val preview = BreakPreview(data, Vector3f(10f, 0f, 0f), Quaternionf(), Vector3f(1f), breakImpulse = 2f, gravity = Vector3f(0f, -10f, 0f))

    @Test
    fun Point_IsTheVolumeWeightedCentreInTheWorld() {
        // (−1·1 + 1·1 + 0·2)/4 = 0 along X, (0 + 0 − 2)/4 = −0.5 along Y, moved by the prop's position
        assertEquals(10f, preview.point.x, 1e-5f)
        assertEquals(-0.5f, preview.point.y, 1e-5f)
    }

    @Test
    fun Pieces_FlyAwayFromThePointUnderGravity_AnchoredOnesStay() {
        val t = 0.5f
        val right = preview.center(1, t)
        // Away from (10, −0.5): direction (1, 0.5)/|…| at 2 m/s, then ½·g·t² = −1.25 m
        val dir = Vector3f(1f, 0.5f, 0f).normalize()
        assertEquals(11f + dir.x * 2f * t, right.x, 1e-5f)
        assertEquals(dir.y * 2f * t - 1.25f, right.y, 1e-5f)
        assertEquals(Vector3f(10f, -1f, 0f), preview.center(2, t))
        assertEquals(Vector3f(9f, 0f, 0f), preview.center(0, 0f))
    }

    @Test
    fun Segments_AreEachPieceWireframeMoved() {
        val lines = mutableListOf<Triple<Vector3f, Vector3f, Int>>()

        preview.forEachSegment(0.25f) { a, b, piece -> lines += Triple(Vector3f(a), Vector3f(b), piece) }

        assertEquals(36, lines.size, "12 edges per cube")
        val offset = preview.displacement(0, 0.25f)
        lines.filter { it.third == 0 }.forEach { (a, b) ->
            assertEquals(0.2f, a.distance(b), 1e-5f)
            assertEquals(9f + offset.x, (a.x + b.x) / 2f, 0.11f)
        }
    }

    @Test
    fun LoopTime_StartsOverEveryDuration() {
        assertEquals(0f, BreakPreview.loopTime(0f))
        assertEquals(0.5f, BreakPreview.loopTime(0.5f), 1e-6f)
        assertEquals(0.25f, BreakPreview.loopTime(BreakPreview.DURATION + 0.25f), 1e-5f)
    }

    @Test
    fun Persistent_IsSavedAndOldFilesReadWithoutIt() {
        val stored = FractureData(pieces = listOf(FracturePiece("door", 0, cube(Vector3f()), Vector3f(), 1f, persistent = true)))

        assertEquals(stored, FractureFormat.decode(FractureFormat.encode(stored)))
        val old = FractureFormat.encode(stored).replace(Regex(""","?\s*"persistent":\s*true"""), "")
        assertEquals(false, FractureFormat.decode(old).pieces.single().persistent)
    }
}
