package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.objects.RenameGameObjectCommand
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.settings.EditorSettings
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.handlers.EditorSceneRig
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.events.SceneAction
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SceneAutosaveTest {
    @TempDir
    lateinit var dir: File

    private var now = 0L
    private var playing = false
    private var interacting = false
    private var settings = EditorSettings(autoSaveEnabled = true, autorSaveIntervalMinutes = 5)
    private val rig = EditorSceneRig { playing }
    private val manager = rig.sceneManager
    private val savedScenes = mutableListOf<String>()
    private val errors = mutableListOf<EditorError>()
    private val folder get() = File(dir, "Scenes")
    private lateinit var projects: ProjectManager
    private lateinit var autosave: SceneAutosave

    @BeforeEach
    fun setUp() {
        folder.mkdirs()
        val strings = StringManager(mockk(relaxed = true)).also { it.loadStrings(EditorResources.path("strings")) }
        every { rig.engine.stringManager } returns strings
        projects = projectIn(dir)
        val project = mockk<Project> { every { getProjectDirectory() } returns dir }
        every { projects.currentProject } returns project
        rig.events.subscribe<SceneAction.Saved> { savedScenes += it.scene.name }
        rig.events.subscribe<EditorError> { errors += it }
        autosave = SceneAutosave(rig.engine, projects, rig.undo, { settings }, { interacting }, { now })
        autosave.start()
        EditorToast.show("")
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun open(name: String, dirty: Boolean = true, file: Boolean = true, folder: File = this.folder): Scene {
        val sceneFile = File(folder, "$name.scene")
        if (file) sceneFile.apply { parentFile.mkdirs() }.writeText("before")
        return Scene(name).also {
            if (file) it.sourceFile = sceneFile
            it.addChild(GameObject("Box"))
            manager.openScenes += it
            manager.activeSceneIndex = 0
            it.isDirty = dirty
        }
    }

    private fun frame(minutes: Int = 0) {
        now += minutes * 60_000L
        repeat(UPDATES) { autosave.update() }
        manager.flushSaves()
    }

    private fun text(name: String) = File(folder, "$name.scene").readText()

    @Test
    fun ADirtyScene_IsSavedOnceTheIntervalHasPassed_ACleanOneIsNot() {
        val dirty = open("Dirty")
        open("Clean", dirty = false)
        frame()
        frame(4)
        assertTrue(savedScenes.isEmpty())
        frame(1)
        assertEquals(listOf("Dirty"), savedScenes)
        assertTrue(text("Dirty").contains("Box"))
        assertEquals("before", text("Clean"))
        assertFalse(dirty.isDirty)
        frame()
        assertEquals("Autosaved: Dirty", EditorToast.current())
        assertFalse(EditorToast.isError)
        frame(60)
        assertEquals(1, savedScenes.size)
    }

    @Test
    fun TheIntervalStartsAtTheFirstUnsavedChange_AlsoAfterASaveByHand() {
        val scene = open("Main", dirty = false)
        frame(20)
        scene.isDirty = true
        frame()
        frame(4)
        manager.saveScene(scene, folder.path)
        frame()
        scene.isDirty = true
        frame()
        frame(4)
        assertEquals(1, savedScenes.size)
        frame(1)
        assertEquals(2, savedScenes.size)
    }

    @Test
    fun Off_SavesNothing_AndASettingChangeAppliesOnTheNextFrame() {
        settings = settings.copy(autoSaveEnabled = false)
        open("Main")
        frame()
        frame(60)
        assertTrue(savedScenes.isEmpty())
        settings = settings.copy(autoSaveEnabled = true, autorSaveIntervalMinutes = 60)
        frame()
        assertEquals(1, savedScenes.size)
    }

    @Test
    fun AShorterInterval_AppliesToAWaitingScene() {
        settings = settings.copy(autorSaveIntervalMinutes = 60)
        open("Main")
        frame()
        frame(2)
        assertTrue(savedScenes.isEmpty())
        settings.autorSaveIntervalMinutes = 1
        frame()
        assertEquals(1, savedScenes.size)
    }

    @Test
    fun Play_IsNeverSaved_AndTheTimeBeforeItCountsAfterStop() {
        val scene = open("Main")
        frame()
        playing = true
        frame(60)
        assertTrue(savedScenes.isEmpty())
        playing = false
        manager.openScenes[0] = Scene(scene.name).also {
            it.sourceFile = scene.sourceFile
            it.isDirty = true
        }
        frame()
        assertEquals(1, savedScenes.size)
    }

    @Test
    fun AnInteraction_DelaysTheSaveUntilItEnds() {
        open("Main")
        frame()
        interacting = true
        frame(10)
        assertTrue(savedScenes.isEmpty())
        interacting = false
        frame()
        assertEquals(1, savedScenes.size)
    }

    @Test
    fun AScene_WithoutAFile_APrefabStage_AndTwoTabsOfOneFile_AreNotSaved() {
        open("New", file = false)
        open("Crate").prefabSource = PrefabSource(File(dir, "Crate.prefab"), "id")
        open("Twin")
        open("Twin")
        frame()
        repeat(3) { frame(10) }
        assertTrue(savedScenes.isEmpty())
        assertFalse(File(folder, "New.scene").exists())
        assertFalse(File(dir, "Crate.prefab").exists())
    }

    @Test
    fun TwoScenesOfOneName_InTwoFolders_AreEachSavedToTheirOwnFile() {
        val extra = File(dir, "Extra")
        open("Race").children[0].name = "InScenes"
        open("Race", folder = extra).children[0].name = "InExtra"
        frame()
        repeat(2) { frame(10) }
        assertTrue("InScenes" in text("Race"))
        assertTrue("InExtra" in File(extra, "Race.scene").readText())
    }

    @Test
    fun SeveralScenes_AreSavedAtMostOnePerFrame_WithOneMessage() {
        open("A")
        open("B")
        frame()
        now += 5 * 60_000L
        repeat(4 * UPDATES) {
            val before = savedScenes.size
            autosave.update()
            manager.flushSaves()
            assertTrue(savedScenes.size <= before + 1)
        }
        assertEquals(listOf("A", "B"), savedScenes)
        assertEquals("Autosaved: A, B", EditorToast.current())
    }

    @Test
    fun ALargeScene_IsReadOverSeveralFrames_AndACommandInBetweenIsInTheFile() {
        val scene = open("Main")
        repeat(20_000) { scene.addChild(GameObject("Part")) }
        frame()
        now += 5 * 60_000L
        repeat(3) { autosave.update() }
        manager.flushSaves()
        assertTrue(savedScenes.isEmpty())
        val box = scene.children[0]
        rig.undo.executeCommand(Change({ box.name = "Renamed" }, { box.name = "Box" }))
        var frames = 0
        while (savedScenes.isEmpty() && frames++ < 100_000) {
            autosave.update()
            if (!scene.isDirty) manager.flushSaves()
        }
        assertTrue(text("Main").contains("Renamed"))
        assertFalse(text("Main").contains("\"Box\""))
    }

    @Test
    fun AFailedWrite_SaysSoWithoutADialog_AndTriesAgainAtTheNextInterval() {
        val tabs = rig.sceneActions(projects).also { it.reportedElsewhere = autosave.isSaving }
        val scene = open("Main")
        val file = File(folder, "Main.scene")
        val blocker = File(folder, "Main.scene.tmp").also { it.mkdirs() }
        frame()
        frame(5)
        frame()
        assertEquals("Autosave failed: Main. Next try in 5 min; see the Console", EditorToast.current())
        assertTrue(EditorToast.isError)
        assertTrue(errors.isEmpty())
        assertTrue(scene.isDirty)
        blocker.delete()
        frame(4)
        assertEquals("before", file.readText())
        frame(1)
        assertTrue(file.readText().contains("Box"))
        tabs.close()
    }

    @Test
    fun UndoRedoAndSelection_AreKept() {
        val scene = open("Main")
        scene.setSelection(listOf(scene.children[0]))
        var value = 0
        repeat(2) { rig.undo.executeCommand(Change({ value++ }, { value-- })) }
        rig.undo.undo()
        frame()
        frame(5)
        assertEquals(1, savedScenes.size)
        assertEquals(1, rig.undo.getUndoCount())
        assertEquals(1, rig.undo.getRedoCount())
        assertEquals(listOf(scene.children[0]), scene.selectedGameObjects.toList())
        rig.undo.redo()
        assertEquals(2, value)
    }

    @Test
    fun AnUndoAfterAnAutosave_MarksTheSceneUnsaved_AndItIsSavedAgain() {
        val scene = open("Main", dirty = false)
        val box = scene.children[0]
        frame()
        rig.undo.executeCommand(RenameGameObjectCommand(box, "Renamed", box.name))
        frame()
        frame(5)
        assertFalse(scene.isDirty)
        rig.undo.undo()
        assertTrue(scene.isDirty)
        rig.undo.redo()
        assertFalse(scene.isDirty)
        rig.undo.undo()
        frame()
        frame(5)
        assertFalse(scene.isDirty)
        assertTrue(text("Main").contains("\"Box\""))
    }

    private class Change(private val apply: () -> Unit, private val revert: () -> Unit) : Command {
        override fun execute() = apply()
        override fun undo() = revert()
        override fun getDisplayName() = "Change"
        override fun getTargetName(): String? = null
    }
}

private const val UPDATES = 5
