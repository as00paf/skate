package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.project.NewProject

class RecordingProject(
    private val onCreateFile: (path: String, isDirectory: Boolean, content: String?) -> Unit = { _, _, _ -> },
) : ProjectControls {
    val opened = mutableListOf<String>()
    val created = mutableListOf<NewProject>()

    override fun open(path: String) {
        opened += path
    }

    override fun create(project: NewProject) {
        created += project
    }

    override fun createFile(path: String, isDirectory: Boolean, content: String?) =
        onCreateFile(path, isDirectory, content)

    fun install(): RecordingProject = also { EditorViews.project = it }
}
