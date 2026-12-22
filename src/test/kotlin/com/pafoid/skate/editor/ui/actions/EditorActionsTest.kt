package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.menus.HamburgerMenuModel
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ui.UiKind
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

class EditorActionsTest {
    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun strings(suffix: String): Properties = Properties().apply {
        File("src/main/resources/editor/strings").listFiles().orEmpty()
            .filter { it.extension == "properties" && it.nameWithoutExtension.endsWith("_fr") == (suffix == "_fr") }
            .forEach { f -> f.bufferedReader(Charsets.UTF_8).use { load(it) } }
    }

    @Test
    fun IdsAreUnique() {
        val ids = EditorActions.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "duplicates: ${ids.groupBy { it }.filter { it.value.size > 1 }.keys}")
    }

    @Test
    fun EveryLabelAndDescription_IsTranslated() {
        listOf("", "_fr").forEach { lang ->
            val table = strings(lang)
            val keys = EditorActions.all.flatMap { listOfNotNull(it.labelKey, it.descriptionKey) }.toSet()
            val missing = keys.filter { table.getProperty(it).isNullOrBlank() }
            assertTrue(missing.isEmpty(), "missing in '$lang': $missing")
        }
    }

    @Test
    fun EachShortcut_RunsOneAction() {
        val owners = EditorActions.withShortcuts
            .flatMap { a -> a.shortcuts.map { it to a.id } }
            .groupBy({ it.first }, { it.second })
        val shared = owners.filterValues { it.size > 1 }
        assertTrue(shared.isEmpty(), "shortcuts on several actions: $shared")
    }

    @Test
    fun CreateActions_NameRegisteredOperations() {
        val creates = EditorActions.all
            .filter { it.id.startsWith("create.") || it.id == EditorActions.CREATE_EMPTY_CHILD }
        assertTrue(creates.size > 10)
        creates.forEach { action ->
            val op = EditorActions.operationOf(action.id)
            assertNotNull(op, "${action.id} names no operation")
            assertNotNull(EditorOperations.find(requireNotNull(op)), "${action.id} runs unknown operation $op")
        }
        assertEquals("entity.create", EditorActions.operationOf(EditorActions.CREATE_EMPTY))
        assertEquals("component.add", EditorActions.operationOf(EditorActions.CREATE_CAMERA))
        UiKind.entries.forEach { assertNotNull(EditorActions.find("${EditorActions.GROUP_UI}.${it.name.lowercase()}")) }
        assertTrue(EditorActions.group(EditorActions.GROUP_PREFAB).isNotEmpty())
        assertEquals(null, EditorActions.operationOf("view.fullscreen"), "a view action runs no operation")
    }

    @Test
    fun WindowActions_CallTheWindowManager() {
        val windows = RecordingWindows.install()
        fun named(name: String) = ActionContext(args = buildJsonObject { put("name", name) })
        EditorActions.run(EditorActions.WINDOW_SHOW, named("window.console"))
        EditorActions.run(EditorActions.WINDOW_HIDE, named("window.shell"))
        EditorActions.run("view.reset_layout")
        EditorActions.run("editor.search")
        assertEquals(listOf("window.console", ViewActions.SEARCH_WINDOW), windows.shown)
        assertEquals(listOf("window.shell"), windows.hidden)
        assertEquals(listOf("resetLayout"), windows.calls)
        assertThrows(ActionFailure::class.java) { EditorActions.run(EditorActions.WINDOW_SHOW) }
    }

    @Test
    fun ViewportActions_CallTheViewport() {
        val calls = mutableListOf<String>()
        EditorViews.viewport = object : ViewportControls {
            override val camera = null
            override fun focusSelected() { calls += "focus" }
            override fun frameAll() { calls += "frameAll" }
            override fun resetCamera() { calls += "reset" }
            override fun toggleGizmo(gizmoId: Int) { calls += "gizmo:$gizmoId" }
            override fun screenshot() { calls += "shot" }
        }
        EditorActions.run("viewport.frame_all", ActionContext(MenuTarget(Scene("Main"))))
        EditorActions.run("viewport.reset_camera")
        EditorActions.run(EditorActions.GIZMO, ActionContext(args = buildJsonObject { put("tool", "rotate") }))
        EditorActions.run("viewport.screenshot")
        assertEquals(listOf("frameAll", "reset", "gizmo:${GizmoTool.ROTATION_GIZMO}", "shot"), calls)
        assertThrows(ActionFailure::class.java) {
            EditorActions.run(EditorActions.GIZMO, ActionContext(args = buildJsonObject { put("tool", "nope") }))
        }
    }

    @Test
    fun PlayActions_RequestPlay_AndStopNeedsARunningGame() {
        val requests = mutableListOf<PlayRequest>()
        var mode = PlayMode.EDIT
        EditorViews.play = object : PlayControls {
            override val mode get() = mode
            override val canReset = false
            override fun request(request: PlayRequest) { requests += request }
        }
        assertFalse(EditorActions.get("play.stop").enabled(ActionContext()))
        assertFalse(EditorActions.runIfEnabled("play.stop"))
        mode = PlayMode.PLAYING
        EditorActions.run("play.stop")
        EditorActions.run("play.pause")
        assertEquals(listOf(PlayRequest.Stop, PlayRequest.Pause), requests)
    }

    @Test
    fun VcsFetch_CallsTheVcsWindow_OnlyWhenARemoteIsThere() {
        var fetched = 0
        var available = false
        EditorViews.vcs = object : VcsControls {
            override val available get() = available
            override fun fetch() { fetched++ }
        }
        val fetch = EditorActions.get(EditorActions.VCS_FETCH)
        assertTrue(fetch.searchable, "Fetch is in the search palette")
        assertFalse(EditorActions.runIfEnabled(EditorActions.VCS_FETCH))
        assertThrows(ActionFailure::class.java) { EditorActions.run(EditorActions.VCS_FETCH) }
        available = true
        EditorActions.run(EditorActions.VCS_FETCH)
        assertEquals(1, fetched)
    }

    @Test
    fun DebugToggles_AddNoUndoEntry() {
        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val undo = UndoRedoManager(events, logger)
        val animation = AnimationSystem()
        val systems = SystemManager().apply { addSystem(animation) }
        val engine = mockk<Engine>(relaxed = true) {
            every { eventSystem } returns events
            every { this@mockk.logger } returns logger
            every { systemManager } returns systems
            every { sceneManager } returns mockk<SceneManager>(relaxed = true)
        }
        EditorViews.engine = engine
        EditorViews.session = EditorSession(engine, mockk(relaxed = true), undo)
        logger.logEditor("hello")
        assertTrue(logger.logs.isNotEmpty())

        EditorActions.run("console.clear")
        EditorActions.run("debug.ik")
        EditorActions.run("debug.physics")

        assertTrue(logger.logs.isEmpty(), "the console is cleared")
        assertTrue(animation.drawIkDebug, "IK debug drawing is on")
        assertEquals(0, undo.getUndoCount(), "no Undo entry")
        EditorActions.run("debug.ik")
        assertFalse(animation.drawIkDebug)
        assertEquals(0, undo.getUndoCount())
    }

    @Test
    fun MenuItems_NameKnownActions_AndShowTheirShortcut() {
        val menus = listOf(
            HamburgerMenuModel.FILE, HamburgerMenuModel.EDIT, HamburgerMenuModel.VIEW, HamburgerMenuModel.PLAY,
            HamburgerMenuModel.SETTINGS, HamburgerMenuModel.TOOLS, HamburgerMenuModel.HELP,
        )
        val items = menus.flatMap { it.items }.filter { it.action != null }
        assertTrue(items.isNotEmpty())
        items.forEach { item ->
            val action = EditorActions.find(requireNotNull(item.action))
            assertNotNull(action, "${item.id} names unknown action ${item.action}")
            if (item.shortcut == null) assertEquals(requireNotNull(action).shortcut, item.keys, item.id)
        }
        val undo = HamburgerMenuModel.EDIT.items.first { it.action == "edit.undo" }
        assertEquals(EditorActions.get("edit.undo").shortcut, undo.keys)
        assertNotNull(undo.keys)
    }

    @Test
    fun SearchPalette_ListsOnlyDescribedActions() {
        val palette = EditorActions.searchable
        assertTrue(palette.all { it.descriptionKey != null })
        assertTrue(palette.any { it.id == "create.3d.cube" })
        assertFalse(palette.any { it.id == "create.3d.sphere" }, "one palette entry for the primitives")
    }
}
