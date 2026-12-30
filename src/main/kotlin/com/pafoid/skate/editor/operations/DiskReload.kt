package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.OpenSceneFileCommand
import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.systems.PlayHistoryRebinder
import com.pafoid.skate.editor.systems.PrePlayObjects
import com.pafoid.skate.editor.systems.sceneOf
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.events.SceneAction
import java.io.File

internal class DiskReload(private val session: EditorSession, private val onReloaded: (File) -> Unit) {
    private val sceneManager get() = session.engine.sceneManager

    operator fun invoke(document: DiskChanges.Document) {
        try {
            load(document)
        } catch (e: OpFailure) {
            val title = when (document.kind) {
                DiskConflictKind.PROJECT -> "error.open_project.title"
                DiskConflictKind.PREFAB -> "error.open_prefab.title"
                else -> "error.open_scene.title"
            }
            session.engine.eventSystem.publish(EditorError(title, e.message))
        }
    }

    @Suppress("TooGenericExceptionCaught") // a file another program wrote can fail to decode in many ways
    fun load(document: DiskChanges.Document) {
        try {
            session.reloading(document.load)
        } catch (e: Exception) {
            throw OpFailure("${document.file.path}: ${e.message ?: e.javaClass.simpleName}").apply { initCause(e) }
        }
        onReloaded(document.file)
    }

    fun scene(file: File) {
        val old = session.scenes.firstOrNull { it.savedFile == file } ?: return
        val decoded = OpenSceneFileCommand.decode(file, session.engine.serializer).getOrThrow()
        val scene = requireNotNull(decoded) { "The file holds no scene" }
        replace(old, scene) { sceneManager.replaceScene(old, scene) }
    }

    fun prefab(file: File) {
        val old = session.scenes.firstOrNull { it.savedFile == file } ?: return
        val stage = sceneManager.readPrefab(old.prefabSource?.file ?: file)
        stage.guid = old.guid
        val unsaved = session.scenes.filter { it.isDirty }
        replace(old, stage) {
            sceneManager.replacePrefab(old, stage).mapNotNull(::sceneOf).distinct()
                .forEach { instancesRebuilt(it, wasUnsaved = it in unsaved) }
        }
    }

    private fun instancesRebuilt(scene: Scene, wasUnsaved: Boolean) {
        val edits = session.undoRedo.sceneEdits
        if (wasUnsaved) {
            edits?.changedOutsideHistory(scene)
        } else {
            scene.isDirty = false
            edits?.reloaded(scene, scene)
        }
    }

    private fun replace(old: Scene, scene: Scene, swap: () -> Unit) {
        ScenePlaySnapshot.keepSessionIds(old, scene)
        scene.uId = old.uId
        val objects = PrePlayObjects(listOf(old))
        val selected = old.selectedGameObjects
        swap()
        old.isDirty = false
        val follow = objects.mapping(listOf(scene))
        scene.setSelection(selected.mapNotNull { follow(it) as? GameObject })
        session.undoRedo.narrowHistory { PlayHistoryRebinder(follow).rebind(it).first }
        session.undoRedo.sceneEdits?.reloaded(old, scene)
    }

    fun project() {
        val added = session.projects.loadFromFile()
        val current = sceneManager.currentScene
        val open = session.scenes.mapNotNull { it.sourceFile }
        added.filter { it !in open && it.isFile }.forEach { file ->
            OpenSceneFileCommand.decode(file, session.engine.serializer)
                .onSuccess { scene -> scene?.let(sceneManager::openScene) }
                .onFailure { session.engine.eventSystem.publish(SceneAction.OpenFailed("${file.path}: ${it.message}")) }
        }
        if (current != null && current !== sceneManager.currentScene) sceneManager.switchScene(current)
    }
}
