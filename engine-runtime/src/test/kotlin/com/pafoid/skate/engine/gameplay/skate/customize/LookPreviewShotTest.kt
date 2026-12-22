package com.pafoid.skate.engine.gameplay.skate.customize

import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LookPreviewShotTest {
    private val feet = Vector3f(4f, 1f, -2f)
    private val tuning = LookPreviewTuning(angle = 20f)

    private fun screenX(shot: LookPreviewShot, point: Vector3f): Float {
        val forward = Vector3f(shot.lookAt).sub(shot.eye).normalize()
        val right = Vector3f(forward).cross(Vector3f(0f, 1f, 0f)).normalize()
        return Vector3f(point).sub(shot.eye).dot(right)
    }

    @Test
    fun theCamera_StandsInFrontOfTheSkater() {
        val shot = LookPreviewShot.of(tuning, feet, 0f, 16f / 9f)
        assertTrue(shot.eye.z > feet.z + 2.5f, "eye at ${shot.eye}")
    }

    @Test
    fun theSkaterAndTheBoard_AreRightOfTheMenu_WithTheBoardOutside() {
        val shot = LookPreviewShot.of(tuning, feet, 1f, 16f / 9f)
        val skater = screenX(shot, feet)
        assertTrue(skater > 0f)
        assertEquals(tuning.boardGap, screenX(shot, shot.board) - skater, 1e-3f)
    }

    @Test
    fun theBoard_StandsNoseUp_WithItsUndersideTowardTheCamera() {
        val shot = LookPreviewShot.of(tuning, feet, 0.7f, 16f / 9f)
        val nose = shot.boardRotation.transform(Vector3f(0f, 0f, 1f))
        val underside = shot.boardRotation.transform(Vector3f(0f, -1f, 0f))
        assertEquals(1f, nose.y, 1e-4f)
        assertTrue(underside.dot(Vector3f(shot.eye).sub(shot.board).normalize()) > 0.8f)
    }

    @Test
    fun aBlockedSide_IsFilmedFromTheOther() {
        val wallAtLeft = { _: Vector3f, eye: Vector3f -> if (eye.x > feet.x) 0.4f else 1f }
        val shot = LookPreviewShot.of(tuning.copy(screenShift = 0f, boardGap = 0f), feet, 0f, 16f / 9f, wallAtLeft)
        assertTrue(shot.eye.x < feet.x)
    }

    @Test
    fun wallsAllAround_BringTheCameraCloser() {
        val free = LookPreviewShot.of(tuning, feet, 0f, 16f / 9f)
        val boxedIn = LookPreviewShot.of(tuning, feet, 0f, 16f / 9f) { _, _ -> 0.5f }
        val chest = Vector3f(feet).add(0f, tuning.aimHeight, 0f)
        assertEquals(free.eye.distance(chest) / 2f, boxedIn.eye.distance(chest), 1e-3f)
    }
}
