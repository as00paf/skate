package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class WorldTextViewTest {
    private val font = testFont()
    private val eye = Vector3f(0f, 0f, 0f)
    private val view = WorldTextView()
    private val camera = CameraComponent().apply {
        viewportHeight = 1000
        projection.setPerspective(Math.toRadians(90.0).toFloat(), 1f, 0.1f, 5000f)
        view.setLookAt(0f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
    }

    private fun label(name: String, x: Float, z: Float, size: Float = 1f, text: String = "ab") =
        WorldTextLabel(GameObject(name), font, WorldTextLayout.layout(font, text, 0.5f, 0.5f))
            .apply { place(Matrix4f().translation(x, 0f, z), WorldTextFacing.TRANSFORM, size) }

    private fun select(vararg labels: WorldTextLabel) = view.select(labels.toList(), camera, eye)

    private fun names() = List(view.size) { view[it].label.entity.name }

    @Test
    fun Select_OrdersFarToNear_AndKeepsTheSceneOrderAtOneDistance() {
        select(label("near", 0f, -2f), label("left", -3f, -4f), label("right", 3f, -4f), label("far", 0f, -9f))
        assertEquals(listOf("far", "left", "right", "near"), names())
        assertEquals(8, view.glyphCount)
    }

    @Test
    fun Select_DropsTextOutsideTheFrustum_ButKeepsOneThatReachesIn() {
        select(label("behind", 0f, 5f), label("beside", 9f, -5f), label("edge", 5.5f, -5f))
        assertEquals(listOf("edge"), names())
    }

    @Test
    fun Select_FadesTextBetweenEightAndFourPixels_ThenDropsIt() {
        select(label("readable", 0f, -62f), label("fading", 0f, -500f / 6f), label("gone", 0f, -126f))
        assertEquals(listOf("fading", "readable"), names())
        assertEquals(0.5f, view[0].fade, 1e-3f)
        assertEquals(1f, view[1].fade)
    }

    @Test
    fun Select_OrthographicCamera_FadesByTheSizeAlone() {
        camera.projection.setOrtho(-50f, 50f, -50f, 50f, 0.1f, 5000f)
        select(label("far", 0f, -4000f), label("small", 0f, -10f, size = 0.6f), label("tiny", 0f, -5f, size = 0.3f))
        assertEquals(listOf("far", "small"), names())
        assertEquals(1f, view[0].fade)
        assertEquals(0.5f, view[1].fade, 1e-3f)
    }

    @Test
    fun Select_TurnsCameraFacingText_AndAppliesTheFilter() {
        val turned = label("turned", 3f, -4f)
            .apply { place(Matrix4f().translation(3f, 0f, -4f), WorldTextFacing.CAMERA, 1f) }
        view.select(listOf(turned, label("other", 0f, -4f)), camera, eye) { it === turned }
        assertSame(turned, view[0].label)
        val normal = view[0].model.transformDirection(Vector3f(0f, 0f, 1f))
        assertEquals(1f, normal.dot(Vector3f(-0.6f, 0f, 0.8f)), 1e-4f)
        assertEquals(1, view.size)
    }

    @Test
    fun Select_ReplacesThePreviousTexts() {
        select(label("a", 0f, -2f), label("b", 0f, -3f))
        select(label("c", 0f, -2f, text = "a"))
        assertEquals(listOf("c"), names())
        assertEquals(1, view.glyphCount)
    }
}
