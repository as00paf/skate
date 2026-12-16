package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.components.imgui
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DestructionInspectorsNarrowDockTest {
    @TempDir
    lateinit var dir: File

    private val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
    private val scene = Scene("S")
    private lateinit var engine: Engine

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark")

    @BeforeEach
    fun setup() {
        engine = mockk(relaxed = true) {
            every { stringManager } returns strings
            every { sceneManager.currentScene } returns scene
            every { systemManager } returns SystemManager()
        }
    }

    private fun overflow(width: Float, body: () -> Unit): Float {
        var scroll = 0f
        repeat(3) {
            ImGuiTestHarness.windowFrame("Inspector", 20f, 20f, width = width, height = 950f) {
                body()
                scroll = ImGui.getScrollMaxX()
            }
        }
        return scroll
    }

    @Test
    fun DestructibleInspector_FitsANarrowDock_InEveryState() {
        val prop = DestructibleComponent(fracture = "Assets/Models/a_long_folder_name/fence_with_a_long_name.skfracture")
        GameObject("Fence").apply { addComponent(prop); scene.addChild(this) }
        val states = listOf<Pair<String, () -> Unit>>(
            "missing asset" to { prop.mode = DestructionMode.SHATTER; scene.isRunning = false },
            "runtime" to { prop.fracture = "" },
            "not shatter" to { prop.mode = DestructionMode.SWAP },
            "play mode, no destruction system" to { prop.mode = DestructionMode.SHATTER; scene.isRunning = true },
        )
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            for ((name, apply) in states) {
                apply()
                assertEquals(0f, overflow(260f) { prop.imgui(engine) }, "$locale, $name: nothing past the right edge")
            }
            prop.fracture = "Assets/Models/a_long_folder_name/fence_with_a_long_name.skfracture"
        }
    }

    @Test
    fun FractureFileInspector_FitsANarrowDock_ValidUnreadableAndChangedOnDisk() {
        val hull = listOf(-0.1f, 0.1f).flatMap { x -> listOf(-0.1f, 0.1f).flatMap { y -> listOf(-0.1f, 0.1f).map { z -> Vector3f(x, y, z) } } }
        val data = FractureData(
            model = "Assets/Models/a_long_folder_name/fence_with_a_long_name.glb",
            pieces = (0 until 5).map { FracturePiece("fence_plank_with_a_long_part_name_$it", it, hull, Vector3f(), 0.008f, anchored = it == 0) },
        )
        val good = File(dir, "fence.skfracture").apply { writeText(FractureFormat.encode(data)) }
        val bad = File(dir, "bad.skfracture").apply { writeText("{ \"version\": 99, \"pieces\": \"a value no reader of this version understands at all\" }") }
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            val inspector = FractureFileInspector(strings)
            assertEquals(0f, overflow(260f) { inspector.render(good) }, "$locale, valid")
            assertEquals(0f, overflow(260f) { inspector.render(bad) }, "$locale, unreadable")

            inspector.refresh(good)
            inspector.draft.setPersistent(1, true)
            good.setLastModified(good.lastModified() + 5_000)
            assertEquals(true, inspector.changedOnDisk(good))
            assertEquals(0f, overflow(260f) { inspector.render(good) }, "$locale, changed on disk")
        }
    }
}
