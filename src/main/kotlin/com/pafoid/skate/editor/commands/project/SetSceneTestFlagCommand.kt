package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.systems.ProjectManager
import java.io.File

class SetSceneTestFlagCommand(
    private val projects: ProjectManager,
    private val file: File,
    private val test: Boolean,
) : Command {
    private var before = false

    override fun execute() {
        projects.changeSceneList {
            before = TestScenes.isTest(it, file)
            TestScenes.setTest(it, file, test)
        }
    }

    override fun undo() {
        projects.changeSceneList { TestScenes.setTest(it, file, before) }
    }

    override fun getDisplayName(): String = "Set Test Scene"
    override fun getTargetName(): String? = file.nameWithoutExtension
}
