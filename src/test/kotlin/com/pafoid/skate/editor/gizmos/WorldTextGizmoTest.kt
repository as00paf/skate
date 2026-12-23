package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.renderer.passes.SelectionOutline
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import com.pafoid.skate.engine.render.text.WorldTextLabel
import com.pafoid.skate.engine.render.text.WorldTextList
import com.pafoid.skate.engine.render.text.WorldTextSystem
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.SdfGlyph
import com.pafoid.skate.engine.render.ui.UiFonts
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class WorldTextGizmoTest {
    private val font = SdfFontData(
        width = 100, height = 50, distances = ByteArray(5000),
        glyphs = mapOf('b'.code to SdfGlyph(20, 0, 24, 24, 20f)),
        lineHeight = 20f, ascent = 16f, spread = 2,
    )
    private val strings = StringManager(mockk<LoggerService>(relaxed = true))
    private val list = WorldTextList()
    private val scene = Scene("S")
    private val fonts = UiFonts({ font }, { error("no GL") }, {})
    private val system = WorldTextSystem({ list }, strings, fonts).also { it.init(scene) }
    private val transforms = TransformSystem()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val gizmo = WorldTextGizmo(debug) { list.labels }
    private val eye = Vector3f(0f, 0f, 20f)

    private fun sign(text: WorldTextComponent, transform: Transform = Transform()): GameObject {
        val go = GameObject("sign").addComponent(transform).addComponent(text)
        scene.addChild(go)
        transforms.updateTransform(transform)
        system.render(1f)
        return go
    }

    private fun labelOf(go: GameObject): WorldTextLabel = requireNotNull(WorldTextBounds.labelOf(go))

    private fun assertNear(expected: Vector3f, actual: Vector3f) =
        assertTrue(expected.distance(actual) < 1e-3f, "expected $expected, was $actual")

    @Test
    fun SelectionRectangle_OutlinesTheWholeBlock() {
        val go = sign(WorldTextComponent(text = "bb\nb", size = 2f), Transform(Vector3f(5f, 0f, 0f)))
        val corners = WorldTextBounds.corners(labelOf(go), eye)
        assertNear(Vector3f(3f, -2f, 0f), corners[0])
        assertNear(Vector3f(7f, 2f, 0f), corners[2])

        scene.selectedGameObject = go
        gizmo.draw(scene, eye)
        verify(exactly = 4) { debug.addLine3D(any(), any(), SelectionOutline.color, any()) }
    }

    @Test
    fun SelectionRectangle_IsNotDrawnForUnselectedOrHiddenText() {
        val go = sign(WorldTextComponent(text = "b"))
        gizmo.draw(scene, eye)
        scene.selectedGameObject = go
        go.isVisible = false
        system.render(1f)
        gizmo.draw(scene, eye)
        verify(exactly = 0) { debug.addLine3D(any(), any(), any(), any()) }
    }

    @Test
    fun SelectionRectangle_TurnsWithCameraFacingText() {
        val go = sign(WorldTextComponent(text = "bb", size = 1f, facing = WorldTextFacing.CAMERA))
        val corners = WorldTextBounds.corners(labelOf(go), Vector3f(20f, 0f, 0f))
        corners.forEach { assertEquals(0f, it.x, 1e-3f) }
        assertEquals(1f, corners[0].z, 1e-3f)
    }

    @Test
    fun FrameBounds_EncloseTheText_AndTheTurnOfACameraFacingOne() {
        val left = WorldTextBounds.sphere(labelOf(sign(WorldTextComponent(text = "bb", size = 1f, alignX = 0f))))
        assertNear(Vector3f(1f, 0f, 0f), left.center)
        assertEquals(sqrt(1.25f), left.radius, 1e-3f)

        val turning = WorldTextComponent(text = "bb", size = 1f, alignX = 0f, facing = WorldTextFacing.CAMERA)
        val turned = WorldTextBounds.sphere(labelOf(sign(turning)))
        assertNear(Vector3f(), turned.center)
        assertEquals(sqrt(4.25f), turned.radius, 1e-3f)
    }

    @Test
    fun SceneBounds_IncludeVisibleTextOnly() {
        val go = sign(WorldTextComponent(text = "bb", size = 1f), Transform(Vector3f(0f, 30f, 0f)))
        val bounds = requireNotNull(ViewportFraming.sceneBounds(scene, transforms::updateTransform))
        assertNear(Vector3f(0f, 30f, 0f), bounds.center)

        go.isVisible = false
        assertNull(ViewportFraming.sceneBounds(scene, transforms::updateTransform))
    }

    @Test
    fun LabelOf_IgnoresTextThatDrawsNothing() {
        val text = WorldTextComponent(text = "b")
        val go = sign(text)
        assertNotNull(WorldTextBounds.labelOf(go))
        text.enabled = false
        assertNull(WorldTextBounds.labelOf(go))
        text.enabled = true
        text.text = ""
        system.render(1f)
        assertNull(WorldTextBounds.labelOf(go))
        assertNull(WorldTextBounds.labelOf(GameObject("plain")))
    }

    @Test
    fun ReadingDirection_FacesTheFront_AndLeansOverFloorText() {
        val turned = Transform().apply { setEulerDegrees(0f, 180f, 0f) }
        val back = sign(WorldTextComponent(text = "b"), turned)
        val behind = requireNotNull(WorldTextBounds.readingDirection(labelOf(back)))
        assertNear(Vector3f(0f, 0f, 1f), behind)

        val floor = sign(WorldTextComponent(text = "b", facing = WorldTextFacing.FLOOR))
        val down = requireNotNull(WorldTextBounds.readingDirection(labelOf(floor)))
        assertTrue(down.y < -0.8f && down.z < -0.3f, "$down")

        val sign = sign(WorldTextComponent(text = "b", facing = WorldTextFacing.CAMERA))
        assertNull(WorldTextBounds.readingDirection(labelOf(sign)))
    }
}
