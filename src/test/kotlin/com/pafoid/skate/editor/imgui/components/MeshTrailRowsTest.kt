package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.shader.ShaderFeature
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.terrain.surface.TrailStampKind
import com.pafoid.skate.testing.orFail
import imgui.ImGui
import io.mockk.every
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class MeshTrailRowsTest {
    private val snow = Material(surface = "snow")
    private val render = RenderComponent(material = snow)
    private var frame = 0
    private lateinit var rig: FieldRig

    @BeforeEach
    fun setup() {
        UiProbe.active = true
        rig = FieldRig(render) { engine ->
            (render as Component).imgui(engine)
            InspectorDrafts.endFrame(frame++, ImGui.isAnyItemActive())
            UiProbe.endFrame()
        }
    }

    @AfterEach
    fun teardown() {
        rig.close()
        UiProbe.active = false
    }

    private fun shown(key: String) = UiProbe.lastFrame.lastOrNull { it.node.matches(key) }

    private fun click(key: String) {
        val item = shown(key).orFail()
        rig.clickAt(item.centerX, item.centerY)
        rig.frames(2)
    }

    private fun reasonShown() = REASONS.filter { shown("$NONE.$it") != null }

    private fun press() {
        val sink = rig.scene.meshTrails.sinkOn(SurfaceTypes.SNOW).orFail()
        assertTrue(sink.stamp(1f, 2f, 3f, 2f, 0.1f, 1f, TrailStampKind.WHEEL))
        rig.frames()
    }

    @Test
    fun ReceiveTrails_TickedAndUndone_ShowsAndHidesTheTrailRows() {
        assertEquals(null, shown(CLEAR))
        click("Receive Trails")
        assertTrue(render.receiveTrails)
        assertTrue(shown("Show Trails") != null && shown(CLEAR) != null)

        val undo = EditorViews.session.orFail()
        assertTrue(undo.undo())
        rig.frames()
        assertFalse(render.receiveTrails)
        assertEquals(null, shown(CLEAR))
        assertTrue(undo.redo())
        assertTrue(render.receiveTrails)
    }

    @Test
    fun ReceiveTrails_WithoutColliderOrBody_SaysSo_InBothLanguages() {
        render.receiveTrails = true
        snow.surface = "ice"
        rig.frames()
        assertEquals(listOf("collider"), reasonShown())
        assertTrue("need a collider" in shown("$NONE.collider").orFail().node.text.orEmpty())
        rig.engine.stringManager.setLocale("fr")
        rig.frames()
        assertTrue("demandent un collisionneur" in shown("$NONE.collider").orFail().node.text.orEmpty())

        val mesh = render.gameObject.orFail()
        mesh.addComponent(BoxCollider3D())
        rig.frames()
        assertEquals(listOf("collider"), reasonShown(), "a collider without a rigid body is not in the physics")
        mesh.addComponent(RigidBody3D(bodyType = BodyType.Static))
        snow.surface = "snow"
        rig.frames()
        assertEquals(emptyList<String>(), reasonShown())
    }

    @Test
    fun ReceiveTrails_WithoutEffect_SaysTheFirstReason() {
        val body = RigidBody3D(bodyType = BodyType.Static)
        render.gameObject.orFail().addComponent(BoxCollider3D()).addComponent(body)
        render.receiveTrails = true
        rig.frames()
        assertEquals(emptyList<String>(), reasonShown())

        val assets = rig.engine.assetsManager
        snow.shader = "Assets/Shaders/plain.glsl"
        every { assets.materialShaderVariant("Assets/Shaders/plain.glsl", ShaderFeature.TRAILS) } returns null
        rig.frames()
        assertEquals(listOf("shader"), reasonShown())
        every { assets.materialShader("Assets/Shaders/plain.glsl") } returns null
        rig.frames()
        assertEquals(emptyList<String>(), reasonShown(), "a broken shader draws as the default one, with trails")

        snow.alphaMode = AlphaMode.BLEND
        rig.frames()
        assertEquals(listOf("seeThrough"), reasonShown())

        body.bodyType = BodyType.Kinematic
        rig.frames()
        assertEquals(listOf("moves"), reasonShown())

        snow.surface = "ice"
        rig.frames()
        assertEquals(listOf("surface"), reasonShown())
    }

    @Test
    fun ClearTrails_IsOneUndoStep_AndOffWithoutTrails() {
        render.receiveTrails = true
        rig.frames()
        val session = EditorViews.session.orFail()
        click(CLEAR)
        assertFalse(session.undo(), "nothing to clear: nothing to undo")

        press()
        val store = rig.scene.meshTrails.store
        val depth = store.depthAt(2f, 2f)
        assertTrue(depth > 0f)
        assertEquals("Trails: 1 tiles (0.0 MB)", shown("component.RenderComponent.trails.count").orFail().node.text)

        click(CLEAR)
        assertEquals(0, store.tileCount)
        assertTrue(session.undo())
        assertEquals(depth, store.depthAt(2f, 2f))
    }

    private companion object {
        const val NONE = "component.RenderComponent.trails.none"
        const val CLEAR = "component.RenderComponent.clearTrails"
        val REASONS = listOf("collider", "surface", "moves", "seeThrough", "shader")
    }
}
