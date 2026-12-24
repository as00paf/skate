package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.operations.SkillOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.skills.ActiveSkill
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillModifier
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.stats.StatOp
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import imgui.ImGui
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SkillsWindowTest {
    private val asserts = mutableListOf<String>()

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(theme = "dark", asserts = asserts)

    private val dir = createTempDirectory("skate-skills-window").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("Window", dir, settings, prefabs).getOrThrow().projectPath)
    }
    private val logged = mutableListOf<String>()
    private val session by lazy {
        headlessEditorSession(projectFile.parentFile, console = { line, _ -> logged += line })
            .also { it.engine.stringManager.loadStrings(EditorResources.path("strings")) }
    }
    private lateinit var window: SkillsWindow

    private val set = SkillSet(
        listOf(SkillTree("body", "Body"), SkillTree("mind", "Mind")),
        listOf(
            SkillDefinition("quick", "body", "n", "d", maxRank = 3),
            SkillDefinition(
                "dash", "body", "n", "d", column = 1,
                requires = listOf(SkillRequirement("quick", 2)), excludes = listOf("focus"),
                modifiers = listOf(SkillModifier("moveSpeed", StatOp.PERCENT_ADD, 0.1f)),
                active = ActiveSkill(3f, "mana", 20f, 1f, listOf(SkillModifier("moveSpeed", StatOp.MULTIPLY, 2f))),
            ),
            SkillDefinition("focus", "body", "n", "d", column = 2),
        ),
    )

    @BeforeEach
    fun setUp() {
        SkillOps.file(session).delete()
        SkillOps.replace(session, set)
        session.engine.skills.reset()
        logged.clear()
        asserts.clear()
        EditorViews.session = session
        window = SkillsWindow(session.engine) { SkillOps.service(session) }
        UiProbe.active = true
        repeat(3) { frame() }
    }

    @AfterEach
    fun tearDown() {
        UiProbe.active = false
        EditorViews.reset()
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun frame() {
        UiProbe.endFrame()
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(0f, 0f)
            ImGui.setNextWindowSize(1400f, 900f)
            window.imgui()
        }
        UiProbe.endFrame()
    }

    private fun item(key: String) = UiProbe.lastFrame.first { key in it.node.keys }

    private fun press(x: Float, y: Float) {
        ImGui.getIO().addMousePosEvent(x, y)
        frame()
        ImGui.getIO().addMouseButtonEvent(0, true)
        frame()
    }

    private fun release() {
        ImGui.getIO().addMouseButtonEvent(0, false)
        repeat(2) { frame() }
    }

    private fun click(key: String) {
        item(key).let { press(it.centerX, it.centerY) }
        release()
    }

    private fun skill(id: String) = session.engine.skills.set.skills.first { it.id == id }

    @Test
    fun EveryTab_DrawsWithItsStringsAndNoAssertion() {
        click("skill_dash")
        listOf("progress", "tree", "levels", "skill").forEach { click("skill_editor.section.$it") }
        assertEquals("open", item("skill_editor.section.skill").value)
        assertEquals(emptyList<String>(), asserts)
        assertEquals(emptyList<String>(), logged.filter { "Missing string" in it || "does not match" in it })
    }

    @Test
    fun DraggingASkill_MovesIt_InOneUndoStep() {
        val from = item("skill_quick")
        val step = item("skill_dash").minX - from.minX
        press(from.centerX, from.centerY)
        for (part in 1..3) {
            ImGui.getIO().addMousePosEvent(from.centerX + step * part, from.centerY)
            frame()
        }
        release()
        assertEquals(3, skill("quick").column)
        assertTrue(session.undo())
        assertEquals(set, session.engine.skills.set)
    }

    @Test
    fun ProgressButtons_ChangeTheProfile_AndUndo() {
        click("skill_quick")
        click("skill_editor.section.progress")
        click("skill_editor.give_points")
        click("skill_editor.unlock")
        val progress = session.engine.skills.progress()
        assertEquals(1, progress.rank("quick"))
        assertEquals("unlocked", item("skill_quick").value)
        assertTrue(session.undo())
        assertEquals(0, progress.rank("quick"))
        assertEquals(100, progress.points)
    }

    @Test
    fun AddTree_OpensIt_AndAddSkillGoesThere() {
        click("skill_editor.tree.add")
        repeat(2) { frame() }
        assertEquals("open", item("skill_tree_tree_1").value)
        click("skill_editor.skill.add")
        assertEquals("tree_1", skill("skill_1").tree)
    }

    @Test
    fun ABrokenFile_ShowsItsProblemInsteadOfTheTree() {
        SkillOps.file(session).writeText("{")
        repeat(2) { frame() }
        assertTrue(UiProbe.lastFrame.none { "skill_quick" in it.node.keys })
        assertEquals(emptyList<String>(), asserts)
    }
}
