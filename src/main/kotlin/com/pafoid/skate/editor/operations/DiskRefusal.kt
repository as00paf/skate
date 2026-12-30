package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.Scene
import java.io.File

enum class DiskRefusal {
    NAME_OPERATIONS,
    RUN_AGAIN,
}

internal fun DiskChanges.refuseIfChanged(scenes: List<Scene>, project: Boolean = false) {
    val refusal = refusal ?: return
    val written = scenes.mapNotNull(::document) + listOfNotNull(if (project) projectDocument() else null)
    val changed = written.filter { theirs(it) != null }
    if (changed.isNotEmpty()) throw OpFailure(refusal.message(session, changed))
}

internal fun DiskChanges.refuseIfChanged(scene: Scene) = refuseIfChanged(listOf(scene))

internal fun DiskChanges.refuseIfProjectChanged() = refuseIfChanged(emptyList(), project = true)

internal fun DiskChanges.load(scene: Scene) {
    session.engine.sceneManager.flushSaves()
    val document = document(scene)
        ?: throw OpFailure("'${scene.name}' was not read from a scene file: it cannot be reloaded")
    reload.load(document)
}

internal fun DiskChanges.loadProject() = reload.load(projectDocument() ?: throw OpFailure("No project is open"))

private fun DiskRefusal.message(session: EditorSession, changed: List<DiskChanges.Document>): String {
    val root = session.projectFile.parentFile.normalize()
    val files = changed.joinToString { pathIn(root, it.file) }
    if (this == DiskRefusal.RUN_AGAIN) {
        return "nothing was saved, because another program also changed $files: run it again"
    }
    val load = changed.joinToString { session.call(it, "reload") }
    val overwrite = changed.joinToString { session.call(it, "save", "overwrite true") }
    return "Nothing was saved, because another program changed $files since this session last read or wrote it. " +
        "Load that version, which drops this session's unsaved changes to it ($load), " +
        "or overwrite it with this session's ($overwrite). Then repeat this call."
}

private fun pathIn(root: File, file: File): String =
    (if (file.startsWith(root)) file.relativeTo(root) else file).invariantSeparatorsPath

private fun EditorSession.call(document: DiskChanges.Document, verb: String, option: String? = null): String {
    val scene = scenes.firstOrNull { it.sourceFile == document.file }?.let { "scene '${sceneRef(it)}'" }
    val arguments = listOfNotNull(scene, option).joinToString(" and ")
    return (if (scene == null) "project.$verb" else "scene.$verb") + if (arguments.isEmpty()) "" else " with $arguments"
}
