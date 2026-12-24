package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.FollowCameraRig
import com.pafoid.skate.engine.gameplay.camera.FollowTarget
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Modifier
import java.util.Properties

class FollowCameraInspectorTest {

    private val requested = mutableSetOf<String>()
    private val strings = keyStrings(requested)
    private val scene = Scene("S")
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns EventSystem()
        every { sceneManager.currentScene } returns scene
    }

    @AfterEach
    fun cleanup() {
        MImGui.strings = null
    }

    private val savedFields: List<String> = FollowCameraComponent::class.java.declaredFields
        .filter { !Modifier.isStatic(it.modifiers) && !Modifier.isTransient(it.modifiers) && it.name != "state" }
        .map { it.name }

    @Test
    fun `every setting is in exactly one section`() {
        val drawn = FollowCameraSections.fields
        assertEquals(drawn.toSet().size, drawn.size, "a field in two sections is drawn twice")
        assertEquals(savedFields.toSet(), drawn.toSet())
        val sections = listOf("follow", "orbit", "springArm", "lowCeilings", "speed", "shake", "water")
        assertEquals(sections, FollowCameraSections.ALL.map { it.key })
    }

    @Test
    fun `a switched-off option greys out its settings`() {
        val cam = FollowCameraComponent()
        assertTrue(FollowCameraSections.enabled(cam, "probeRadius"))
        cam.collision = false
        listOf("probeRadius", "minDistance", "returnSharpness").forEach { assertFalse(FollowCameraSections.enabled(cam, it), it) }
        assertTrue(FollowCameraSections.enabled(cam, "collision"), "the switch itself stays editable")
        cam.autoAlign = false
        assertFalse(FollowCameraSections.enabled(cam, "autoAlignDelay"))
        cam.usePlayerPresets = false
        assertFalse(FollowCameraSections.enabled(cam, "presetSharpness"))
        assertTrue(FollowCameraSections.enabled(cam, "shakeDecay"))
    }

    @Test
    fun `test shake kicks the camera by an impact's trauma, only in Play`() {
        val cam = FollowCameraComponent(impactShake = 0.4f)
        FollowCameraSections.testShake(cam)
        assertEquals(0.4f, cam.state.trauma, 1e-6f)
        FollowCameraSections.testShake(cam)
        FollowCameraSections.testShake(cam)
        assertEquals(1f, cam.state.trauma, "trauma tops out at 1")
        assertFalse(FollowCameraSections.canTestShake(playing = false))
        assertTrue(FollowCameraSections.canTestShake(playing = true))
    }

    @Test
    fun `inverted pitch limits do not crash the camera`() {
        val cam = FollowCameraComponent(minPitch = 30f, maxPitch = 10f, pitch = 50f, autoAlign = true)
        assertEquals(30f, cam.clampPitch(50f))
        assertEquals(30f, cam.clampPitch(-5f))
        val out = Transform()
        repeat(3) { FollowCameraRig.update(cam, FollowTarget(Vector3f(), 0f, 2f, Vector2f(0f, 1f), null), 1f / 60f, null, out) }
        assertEquals(30f, cam.state.pitch, 1e-4f)
    }

    @Test
    fun `settings have ranges, the spot camera names its camera object`() {
        fun range(type: Class<*>, field: String) = FieldRange.of(type.getDeclaredField(field))
        val follow = FollowCameraComponent::class.java
        assertEquals(0f, range(follow, "probeRadius").clamp(-1f))
        assertEquals(1f, range(follow, "impactShake").clamp(3f))
        assertEquals(89f, range(follow, "maxPitch").clamp(120f))
        val unranged = savedFields.filter { follow.getDeclaredField(it).type == Float::class.java && !follow.getDeclaredField(it).isAnnotationPresent(Range::class.java) }
        assertEquals(listOf("pivotHeight"), unranged, "only the pivot height may be negative")

        val spot = SpotCameraTuning::class.java
        assertTrue(spot.getDeclaredField("cameraName").isAnnotationPresent(GameObjectRef::class.java))
        assertEquals(0f, range(spot, "minDistance").clamp(-2f))
        assertEquals(0f, range(spot, "followSharpness").clamp(-2f))
    }

    @Test
    fun `section, button and readout labels exist in English and French`() {
        fun table(name: String) = Properties().also { p -> File("src/main/resources/editor/strings/$name").reader(Charsets.UTF_8).use(p::load) }
        val en = table("components.properties")
        val fr = table("components_fr.properties")
        val keys = FollowCameraSections.ALL.map { "component.FollowCameraComponent.section.${it.key}" } +
            listOf("testShake", "trauma").map { "component.FollowCameraComponent.$it" }
        val all = keys.flatMap { listOf(it, "$it.tooltip") } + "component.FollowCameraComponent.testShake.button"
        assertEquals(emptyList<String>(), all.filterNot { en.containsKey(it) })
        assertEquals(emptyList<String>(), all.filterNot { fr.containsKey(it) })
    }

    @Test
    fun `the inspector draws every section and setting without ImGui errors`() {
        val cam = FollowCameraComponent(collision = false)
        scene.isRunning = true
        val asserts = mutableListOf<String>()
        MImGui.strings = strings
        ImGuiTestHarness.use(1200f, 1600f, themes = false, theme = "dark", asserts = asserts) {
            repeat(2) {
                ImGuiTestHarness.windowFrame("Inspector##follow") {
                    cam.imgui(engine)
                }
            }
        }
        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        val expected = FollowCameraSections.ALL.map { "component.FollowCameraComponent.section.${it.key}" } +
            savedFields.map { "component.FollowCameraComponent.$it" } +
            listOf("component.FollowCameraComponent.testShake", "component.FollowCameraComponent.trauma")
        assertEquals(emptyList<String>(), expected.filterNot { it in requested }, "not drawn")
    }
}
