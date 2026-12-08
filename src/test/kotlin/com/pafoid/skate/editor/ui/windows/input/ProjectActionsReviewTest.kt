package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionIssue
import com.pafoid.skate.engine.input.ProjectActionProblem
import com.pafoid.skate.engine.input.ProjectActionSet
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties

/** EDT-112's review of the INP-11 Key Bindings UI: skipped entries are listed, and outside edits are re-read. */
class ProjectActionsReviewTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun watch_ReadsTheFileOnFirstLook_AndAgainOnlyWhenItChanges() {
        val file = File(dir, "input.actions.json").apply { writeText("{}") }
        var now = 0L
        var reloads = 0
        val watch = ProjectActionsWatch({ file }, { reloads++ }, { now })

        watch.poll()
        assertEquals(1, reloads, "first look")
        now += ProjectActionsWatch.INTERVAL_MS
        watch.poll()
        assertEquals(1, reloads, "unchanged")

        file.writeText("{\"actions\":[{\"id\":\"jump\"}]}")
        file.setLastModified(file.lastModified() + 5000)
        now += 10
        watch.poll()
        assertEquals(1, reloads, "checked at most once a second")
        now += ProjectActionsWatch.INTERVAL_MS
        watch.poll()
        assertEquals(2, reloads, "changed outside")

        file.delete()
        now += ProjectActionsWatch.INTERVAL_MS
        watch.poll()
        assertEquals(3, reloads, "deleted")
    }

    @Test
    fun watch_AnotherProjectsFile_IsReadAtOnce() {
        val a = File(dir, "a.json").apply { writeText("{}") }
        val b = File(dir, "b.json").apply { writeText("{}") }
        var current: File? = a
        var now = 0L
        var reloads = 0
        val watch = ProjectActionsWatch({ current }, { reloads++ }, { now })
        watch.poll()
        current = null
        now += ProjectActionsWatch.INTERVAL_MS
        watch.poll()
        assertEquals(1, reloads, "no project: nothing to read")
        current = b
        now += ProjectActionsWatch.INTERVAL_MS
        watch.poll()
        assertEquals(2, reloads)
    }

    @Test
    fun anOutsideEdit_ReachesKeyBindings_AfterTheWatchReloads() {
        val path = "Assets/Data/input.actions.json"
        val file = File(dir, path).apply { parentFile.mkdirs(); writeText(ProjectActionSet().toJson()) }
        val input = InputSystem(mockk(relaxed = true), EventSystem(), readText = { File(dir, it).takeIf(File::isFile)?.readText() })
            .also { it.init(Scene("Main")) }
        input.mappings = InputMappings(actionsPath = path)
        var now = 0L
        val watch = ProjectActionsWatch({ file }, { input.reloadProjectActions() }, { now })
        watch.poll()

        file.writeText(ProjectActionSet(actions = listOf(ProjectAction("jump", "Jump"))).toJson())
        file.setLastModified(file.lastModified() + 5000)
        now += ProjectActionsWatch.INTERVAL_MS
        watch.poll()
        assertEquals(listOf("jump"), input.projectActions.current.actions.map { it.id })
        assertTrue(input.actionMap.definition("jump") != null)
    }

    private fun strings(lang: String): Properties = Properties().also { props ->
        for (area in listOf("core", "input")) {
            ProjectActionsReviewTest::class.java.getResourceAsStream("/editor/strings/$area$lang.properties")!!.reader(Charsets.UTF_8).use(props::load)
        }
    }

    @Test
    fun skippedEntries_AreListedWithTheirReason_InEnglishAndFrench() {
        val issues = listOf(
            ProjectActionIssue("Bad Id", ProjectActionProblem.INVALID_ID),
            ProjectActionIssue("jump", ProjectActionProblem.CODE_ID),
            ProjectActionIssue("fire", ProjectActionProblem.DUPLICATE_ID),
            ProjectActionIssue("dash", ProjectActionProblem.UNKNOWN_CONTEXT),
            ProjectActionIssue("Vehicle", ProjectActionProblem.INVALID_ID, isContext = true),
        )
        val en = strings("")
        val lines = ActionBindingsModel.issueLines(issues) { en.getProperty(it) ?: "!!$it" }
        assertEquals(
            listOf(
                "Action 'Bad Id': ${en.getProperty("msg.keybindings.id_invalid")}",
                "Action 'jump': ${en.getProperty("msg.keybindings.id_code")}",
                "Action 'fire': ${en.getProperty("msg.keybindings.id_taken")}",
                "Action 'dash': ${en.getProperty("msg.keybindings.context_unknown")}",
                "Context 'Vehicle': ${en.getProperty("msg.keybindings.id_invalid")}",
            ),
            lines,
        )
        for (lang in listOf("", "_fr")) {
            val props = strings(lang)
            val text = ActionBindingsModel.issueLines(issues) { props.getProperty(it) ?: "!!$it" }
            assertFalse(text.any { "!!" in it }, "$lang: $text")
            for (key in listOf("lbl.keybindings.skipped", "lbl.keybindings.skipped.tooltip")) {
                assertFalse(props.getProperty(key).isNullOrBlank(), "$lang: $key")
            }
        }
    }
}
