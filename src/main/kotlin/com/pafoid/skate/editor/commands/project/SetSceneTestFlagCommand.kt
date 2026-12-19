package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.project.Project
import java.io.File

/** Flags or unflags the scene [file] as a test scene, which the export leaves out by default. */
class SetSceneTestFlagCommand(
    private val project: Project,
    private val file: File,
    private val test: Boolean,
) : Command {
    private var before: List<String> = emptyList()

    override fun execute() {
        before = project.testScenes
        TestScenes.setTest(project, file, test)
    }

    override fun undo() {
        project.testScenes = before
    }

    override fun getDisplayName(): String = "Set Test Scene"
    override fun getTargetName(): String? = file.nameWithoutExtension
}
