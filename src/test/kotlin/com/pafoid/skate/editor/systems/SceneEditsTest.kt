package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeyedSetValueCommand
import com.pafoid.skate.editor.commands.objects.EditMaterialCommand
import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.editor.commands.objects.RenameGameObjectCommand
import com.pafoid.skate.editor.commands.project.OpenSceneCommand
import com.pafoid.skate.editor.commands.project.SaveSceneAsCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.editor.commands.scene.SwitchSceneCommand
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.handlers.EditorSceneRig
import com.pafoid.skate.editor.ui.handlers.projectIn
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.project.Project
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SceneEditsTest {
    @TempDir
    lateinit var dir: File

    private val rig = EditorSceneRig()
    private val manager = rig.sceneManager
    private val undo = rig.undo
    private val edits = checkNotNull(undo.sceneEdits)
    private val posted = ArrayDeque<() -> Unit>()

    init {
        manager.mainThreadPoster = { synchronized(posted) { posted.addLast(it) } }
    }

    @AfterEach
    fun tearDown() = EditorViews.reset()

    private fun open(name: String): Scene = Scene(name).also {
        it.addChild(GameObject("Box"))
        manager.openScenes += it
        manager.activeSceneIndex = 0
    }

    private fun edit(scene: Scene, name: String = "Edited") {
        val box = scene.children.first()
        undo.executeCommand(RenameGameObjectCommand(box, name, box.name))
    }

    private fun startSave(scene: Scene) {
        manager.saveScene(scene, dir.path)
        edits.sync()
    }

    private fun finishSaves() {
        manager.flushSaves()
        while (true) (synchronized(posted) { posted.removeFirstOrNull() } ?: return)()
    }

    private fun save(scene: Scene) {
        startSave(scene)
        finishSaves()
    }

    @Test
    fun UndoAndRedo_PastTheSavedPoint_MarkTheScene_AndBackAtItClearTheMark() {
        val scene = open("Main")
        edit(scene, "A")
        edit(scene, "B")
        assertTrue(scene.isDirty)
        save(scene)
        assertFalse(scene.isDirty)
        undo.undo()
        assertTrue(scene.isDirty)
        undo.undo()
        assertTrue(scene.isDirty)
        undo.redo()
        assertTrue(scene.isDirty)
        undo.redo()
        assertFalse(scene.isDirty)
        edit(scene, "C")
        assertTrue(scene.isDirty)
        undo.undo()
        assertFalse(scene.isDirty)
    }

    @Test
    fun UndoSaveRedo_BringsTheEditBack_Unsaved() {
        val scene = open("Main").also { it.sourceFile = File(dir, "Main.scene") }
        val projects = projectIn(dir)
        every { projects.currentProject } returns mockk<Project> { every { getProjectDirectory() } returns dir }
        edit(scene, "A")
        edit(scene, "B")
        undo.undo()
        undo.executeCommand(SaveSceneCommand(scene, projects, manager))
        finishSaves()
        assertFalse(scene.isDirty)

        undo.redo()
        assertEquals("B", scene.children.first().name)
        assertTrue(scene.isDirty)
    }

    @Test
    fun UndoToTheOpenedState_ClearsTheMark() {
        val scene = open("Main")
        edit(scene)
        undo.undo()
        assertFalse(scene.isDirty)
    }

    @Test
    fun EachSceneAndPrefabTab_HasItsOwnSavedPoint() {
        val main = open("Main")
        val other = open("Other")
        val prefab = open("Crate").also { it.prefabSource = PrefabSource(File(dir, "Crate.prefab"), "crate") }
        edit(main)
        edit(prefab)
        edit(other)
        save(main)
        assertEquals(listOf(false, true, true), listOf(main, other, prefab).map { it.isDirty })
        undo.undo()
        assertEquals(listOf(false, false, true), listOf(main, other, prefab).map { it.isDirty })
        undo.undo()
        assertEquals(listOf(false, false, false), listOf(main, other, prefab).map { it.isDirty })
        undo.undo()
        assertEquals(listOf(true, false, false), listOf(main, other, prefab).map { it.isDirty })
    }

    @Test
    fun ANewEditAfterAnUndo_LosesTheSavedPointForGood() {
        val scene = open("Main")
        edit(scene, "A")
        edit(scene, "B")
        save(scene)
        undo.undo()
        edit(scene, "C")
        assertTrue(scene.isDirty)
        undo.undo()
        assertTrue(scene.isDirty)
        undo.undo()
        assertTrue(scene.isDirty)
    }

    @Test
    fun StepsDroppedAtTheLimit_DoNotMoveTheSavedPoint() {
        val savedAtOpen = open("Open")
        val savedAfterOne = open("One")
        edit(savedAtOpen)
        edit(savedAfterOne)
        save(savedAfterOne)
        repeat(50) { edit(savedAtOpen, "Open $it") }
        repeat(50) { edit(savedAfterOne, "One $it") }
        while (undo.undo()) Unit
        assertTrue(savedAtOpen.isDirty)
        assertFalse(savedAfterOne.isDirty)
    }

    @Test
    fun ClearingTheHistory_KeepsTheMark() {
        val saved = open("Saved")
        val changed = open("Changed")
        edit(saved)
        edit(changed)
        save(saved)
        undo.clear()
        assertFalse(saved.isDirty)
        assertTrue(changed.isDirty)
        edit(saved)
        undo.undo()
        assertFalse(saved.isDirty)
    }

    @Test
    fun ASaveThatEndsAfterANewerEdit_SavedOnlyWhatItRead() {
        val scene = open("Main")
        edit(scene, "A")
        startSave(scene)
        edit(scene, "B")
        finishSaves()
        assertTrue(scene.isDirty)
        undo.undo()
        assertFalse(scene.isDirty)
        assertTrue(File(dir, "Main.scene").readText().contains("\"A\""))
    }

    @Test
    fun AFailedSave_GoesBackToTheFormerSavedPoint() {
        val scene = open("Main")
        edit(scene, "A")
        save(scene)
        edit(scene, "B")
        val blocker = File(dir, "Main.scene.tmp").also { it.mkdirs() }
        startSave(scene)
        assertFalse(scene.isDirty)
        finishSaves()
        assertTrue(scene.isDirty)
        undo.undo()
        assertFalse(scene.isDirty)
        undo.redo()
        assertTrue(scene.isDirty)
        blocker.delete()
        save(scene)
        assertFalse(scene.isDirty)
    }

    @Test
    fun AChangeOutsideTheHistory_StaysUnsavedWhateverIsUndone() {
        val scene = open("Main")
        edit(scene)
        edits.changedOutsideHistory(scene)
        undo.undo()
        assertTrue(scene.isDirty)
        save(scene)
        assertFalse(scene.isDirty)
        edits.sync()
        scene.isDirty = true
        edit(scene)
        undo.undo()
        assertTrue(scene.isDirty)
    }

    @Test
    fun ASavedPrefab_LeavesTheScenesOfItsInstancesUnsaved() {
        val events = EventSystem()
        val level = Scene("Level").also { it.addChild(GameObject("Crate")) }
        val stage = Scene("Crate").also { it.prefabSource = PrefabSource(File(dir, "Crate.prefab"), "crate") }
        val scenes = mockk<SceneManager>(relaxed = true) {
            every { openScenes } returns mutableListOf(level, stage)
            every { prefabInstancesOf("crate") } returns listOf(level.children.first())
        }
        val history = UndoRedoManager(events, LoggerService(), SceneEdits(scenes, events))
        history.executeCommand(RenameGameObjectCommand(level.children.first(), "Box", "Crate"))
        events.publish(SceneAction.Saved(stage))
        history.undo()
        assertTrue(level.isDirty)
        assertFalse(stage.isDirty)
    }

    @Test
    fun CommandsFindTheirScene_ThroughLambdasAndMaterials() {
        val scene = open("Main")
        val other = open("Other")
        val light = PointLightComponent(intensity = 1f)
        val material = Material()
        scene.addChild(GameObject("Lamp").addComponent(light))
        scene.addChild(GameObject("Mesh").addComponent(RenderComponent(material = material)))
        val commands = listOf<Command>(
            KeyedSetValueCommand("key", null, 1f, 2f) { light.intensity = it },
            EditMaterialCommand(material, MaterialState.of(material), MaterialState(roughness = 0.1f)),
        )
        commands.forEach { command ->
            undo.executeCommand(command)
            assertTrue(scene.isDirty, command.getDisplayName())
            assertFalse(other.isDirty)
            undo.undo()
            assertFalse(scene.isDirty, command.getDisplayName())
        }
    }

    @Test
    fun OpeningAndSwitchingScenes_ChangesNone() {
        val main = open("Main")
        val other = Scene("Other")
        undo.executeCommand(OpenSceneCommand(other, manager))
        undo.executeCommand(SwitchSceneCommand(main, manager))
        assertFalse(main.isDirty)
        assertFalse(other.isDirty)
    }

    @Test
    fun SaveAs_IsASavedPoint() {
        val scene = open("Main")
        edit(scene)
        val target = File(dir, "Copy.scene").path
        undo.executeCommand(SaveSceneAsCommand(scene, target, manager, LoggerService()))
        assertFalse(scene.isDirty)
        undo.undo()
        assertTrue(scene.isDirty)
        undo.redo()
        assertFalse(scene.isDirty)
    }

    @Test
    fun ClosingAfterASaveAndAnUndo_Asks() {
        val scene = open("Main")
        val registry = UnsavedAssetRegistry()
        registry.register(UnsavedScenes.source({ manager.openScenes }, Scene::name) { save(it) })
        val guard = CloseGuard(registry)
        edit(scene)
        save(scene)
        undo.undo()
        var closed = false
        assertFalse(guard.request(CloseTarget.EDITOR) { closed = true })
        assertEquals(listOf("Main"), guard.unsaved().map { it.name })
        assertTrue(guard.saveAll())
        assertTrue(closed)
    }
}
