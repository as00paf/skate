package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SaveProjectCommand
import com.pafoid.skate.editor.commands.project.SaveSceneCommand
import com.pafoid.skate.engine.assets.serialization.FileVersion
import com.pafoid.skate.engine.assets.serialization.writeFailureReason
import com.pafoid.skate.engine.ecs.Scene
import java.io.File
import java.io.IOException

enum class DiskConflictKind { SCRIPT, SCENE, PROJECT }

class DiskConflict(
    val file: File,
    val kind: DiskConflictKind,
    val keepMine: () -> Unit,
    val loadTheirs: () -> Unit,
)

class DiskChanges internal constructor(private val session: EditorSession) {
    var ask: ((DiskConflict) -> Unit)? = null

    var onReloaded: (File) -> Unit = {}

    private val reload = DiskReload(session) { onReloaded(it) }
    private val asked = HashMap<File, FileVersion>()

    private val sceneManager get() = session.engine.sceneManager
    private val projects get() = session.projects

    class Document internal constructor(
        val file: File,
        val kind: DiskConflictKind,
        private val version: FileVersion?,
        internal val hasUnsavedChanges: () -> Boolean,
        internal val save: () -> Unit,
        internal val load: () -> Unit,
    ) {
        fun changedText(): String? {
            if (version == null || !file.isFile) return null
            return file.readText().takeIf(version::differsFrom)
        }
    }

    val documents: List<Document>
        get() = session.scenes.mapNotNull(::document) + listOfNotNull(projectDocument())

    val isWriting: Boolean get() = sceneManager.isWritingScenes

    private fun document(scene: Scene): Document? {
        val file = scene.sourceFile?.takeIf { scene.prefabSource == null } ?: return null
        return Document(
            file, DiskConflictKind.SCENE, scene.fileVersion,
            hasUnsavedChanges = { scene.isDirty },
            save = { session.execute(SaveSceneCommand(scene, projects, sceneManager)) },
            load = { reload.scene(file) },
        )
    }

    private fun projectDocument(): Document? {
        val project = projects.currentProject ?: return null
        return Document(
            project.getProjectFile().absoluteFile.normalize(), DiskConflictKind.PROJECT, projects.projectVersion,
            hasUnsavedChanges = { projects.hasUnsavedSettings },
            save = { session.execute(SaveProjectCommand(projects)) },
            load = reload::project,
        )
    }

    fun mayWrite(scene: Scene): Boolean = ask == null || document(scene)?.let(::theirs) == null

    fun writeScene(scene: Scene, write: () -> Unit): Boolean = write(document(scene), write)

    fun writeProject(write: () -> Unit): Boolean = write(projectDocument(), write)

    private fun write(document: Document?, write: () -> Unit): Boolean {
        val theirs = if (ask == null || document == null) null else theirs(document)
        if (document == null || theirs == null) write() else raise(document, theirs, write)
        return theirs == null
    }

    private fun theirs(document: Document): String? {
        if (sceneManager.isWritingScenes) sceneManager.flushSaves()
        return try {
            document.changedText()
        } catch (e: IOException) {
            throw OpFailure("Could not read ${document.file.path}: ${writeFailureReason(e)}")
        }
    }

    private fun raise(document: Document, theirs: String, write: () -> Unit) {
        val conflict = DiskConflict(
            document.file, document.kind,
            keepMine = {
                reportFailure {
                    val now = theirs(document)
                    if (now == null || now == theirs) write() else raise(document, now, write)
                }
            },
            loadTheirs = { reload(document) },
        )
        asked[document.file] = FileVersion(theirs)
        ask?.invoke(conflict)
    }

    fun settle(file: File) {
        val document = documents.firstOrNull { it.file == file } ?: return
        val theirs = theirs(document) ?: return
        when {
            !document.hasUnsavedChanges() -> reload(document)
            asked[document.file]?.differsFrom(theirs) != false -> raise(document, theirs, document.save)
        }
    }

    private fun reportFailure(action: () -> Unit) {
        try {
            action()
        } catch (e: OpFailure) {
            if (e.errorTitleKey == null) session.toast(e.message.orEmpty(), true)
        }
    }
}
