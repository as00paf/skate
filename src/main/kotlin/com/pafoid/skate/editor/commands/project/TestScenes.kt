package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.project.Project
import java.io.File

object TestScenes {
    fun isTest(project: Project, file: File): Boolean = file.absoluteFile.normalize() in files(project)

    fun files(project: Project): List<File> = project.testScenes.map { File(projectDir(project), it).normalize() }

    fun setTest(project: Project, file: File, test: Boolean) {
        val dir = projectDir(project)
        val target = file.absoluteFile.normalize()
        val others = project.testScenes.filterNot { File(dir, it).normalize() == target }
        project.testScenes = if (test) others + target.relativeTo(dir).invariantSeparatorsPath else others
    }

    private fun projectDir(project: Project): File = File(project.projectPath).absoluteFile.parentFile.normalize()
}
