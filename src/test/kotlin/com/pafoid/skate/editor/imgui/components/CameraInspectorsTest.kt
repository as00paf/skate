package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.ui.windows.scene.AddableComponents
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraCycleComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.CameraFocusTarget
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Properties

/** GPL-33 / GPL-41: every camera component is addable and edited without raw text. */
class CameraInspectorsTest {

    private val cameraClasses = listOf(
        CameraComponent::class, CameraCycleComponent::class, CameraFocusComponent::class,
        FollowCameraComponent::class, FirstPersonCameraComponent::class, FreeFlyCameraComponent::class,
    )

    private fun strings(file: String) = Properties().apply {
        java.io.File("src/main/resources/editor/strings/$file").reader(Charsets.UTF_8).use { load(it) }
    }

    @Test
    fun `every camera component is in Add Component with a translated name`() {
        val offered = AddableComponents.all().map { it.type }
        val en = strings("components.properties")
        val fr = strings("components_fr.properties")
        cameraClasses.forEach { type ->
            assertTrue(type in offered, "${type.simpleName} is addable")
            val key = "component.${type.java.simpleName}"
            assertTrue(en.containsKey(key) && fr.containsKey(key), "$key in EN and FR")
        }
    }

    @Test
    fun `the new component types round trip through ComponentType`() {
        listOf(ComponentType.CAMERA_FOCUS, ComponentType.FREE_FLY_CAMERA).forEach { type ->
            val component = type.instantiate()!!
            assertEquals(type, component.type)
            val go = GameObject("Cam").addComponent(component)
            assertSame(component, go.getComponent(type))
        }
    }

    @Test
    fun `camera tuning fields declare their ranges`() {
        fun range(type: Class<*>, field: String) = FieldRange.of(type.getDeclaredField(field))
        assertEquals(0.0, range(FreeFlyCameraComponent::class.java, "speed").min)
        assertEquals(1.0, range(FreeFlyCameraComponent::class.java, "fastMultiplier").min)
        assertEquals(0.0, range(FreeFlyCameraComponent::class.java, "lookSensitivity").min)
        assertEquals(0.0, range(CameraFocusComponent::class.java, "sharpness").min)
        assertEquals(0f, range(CameraFocusComponent::class.java, "sharpness").clamp(-3f))
    }

    @Test
    fun `camera focus and cycle use dedicated inspectors, free fly the generic one`() {
        assertFalse(usesReflectedInspector(CameraFocusComponent::class.java))
        assertFalse(usesReflectedInspector(CameraCycleComponent::class.java))
        assertTrue(usesReflectedInspector(FreeFlyCameraComponent::class.java))
        assertTrue(CameraFocusComponent::class.java in InspectorEditTracker.STRUCTURED, "viewpoint edits are undoable")
    }

    // --- CameraFocusEdits -------------------------------------------------------------------------------------------

    private fun pose(x: Float, yaw: Float) = Transform().apply { translation.set(x, 2f, 3f); rotation.set(10f, yaw, 0f) }

    @Test
    fun `add captures the camera pose with the first free name`() {
        val focus = CameraFocusComponent()
        val first = CameraFocusEdits.addFromPose(focus, pose(1f, 45f))
        assertEquals("View 1", first.name)
        assertEquals(Vector3f(1f, 2f, 3f), first.position)
        assertEquals(Vector3f(10f, 45f, 0f), first.rotation)

        focus.targets += CameraFocusTarget("View 3")
        assertEquals("View 4", CameraFocusEdits.addFromPose(focus, null).name, "skips taken names")
        assertEquals(Vector3f(), focus.targets.last().position, "no transform leaves the origin")
    }

    @Test
    fun `set from camera, move and remove edit the list in place`() {
        val focus = CameraFocusComponent(mutableListOf(CameraFocusTarget("A"), CameraFocusTarget("B"), CameraFocusTarget("C")))
        CameraFocusEdits.setFromPose(focus.targets[1], pose(5f, 90f))
        assertEquals(Vector3f(5f, 2f, 3f), focus.targets[1].position)

        CameraFocusEdits.move(focus, 0, 2)
        assertEquals(listOf("B", "C", "A"), focus.targets.map { it.name })
        CameraFocusEdits.move(focus, 0, -1)
        CameraFocusEdits.move(focus, 2, 3)
        assertEquals(listOf("B", "C", "A"), focus.targets.map { it.name }, "out of range moves are ignored")

        CameraFocusEdits.remove(focus, 1)
        CameraFocusEdits.remove(focus, 7)
        assertEquals(listOf("B", "A"), focus.targets.map { it.name })
    }

    @Test
    fun `button and camera pickers list matching objects at any depth`() {
        val scene = Scene("S")
        val canvas = GameObject("Canvas")
        canvas.addChild(GameObject("Top View").addComponent(UIButtonComponent()))
        canvas.addChild(GameObject("Label"))
        scene.addChild(canvas)
        val rig = GameObject("Rig").addComponent(Transform())
        rig.addChild(GameObject("Close Cam").addComponent(Transform()).addComponent(CameraComponent()))
        scene.addChild(GameObject("Main Cam").addComponent(Transform()).addComponent(CameraComponent()))
        scene.addChild(rig)

        assertEquals(listOf("Top View"), CameraFocusEdits.buttonNames(scene))
        assertEquals(listOf("Main Cam", "Close Cam"), CameraCycleNames.cameras(scene))
    }

    // --- CameraCycleNames -------------------------------------------------------------------------------------------

    @Test
    fun `the cycle list reads and writes the saved comma text`() {
        assertEquals(listOf("Main Camera", "Board Cam"), CameraCycleNames.split(" Main Camera ,Board Cam,, "))
        assertEquals("Main Camera, Board Cam", CameraCycleNames.join(listOf("Main Camera", " ", "Board Cam ")))
        assertEquals("", CameraCycleNames.join(emptyList()))
        val cycle = CameraCycleComponent(cameraNames = "A, B")
        assertEquals(cycle.cameraNames, CameraCycleNames.join(CameraCycleNames.split(cycle.cameraNames)))
    }
}
