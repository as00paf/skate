package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.project.Project
import java.io.File

/** The scenes of a project flagged as test scenes ([Project.testScenes]). */
object TestScenes {
    fun isTest(project: Project, file: File): Boolean = project.testScenes.any { matches(project, it, file) }

    fun setTest(project: Project, file: File, test: Boolean) {
        val others = project.testScenes.filterNot { matches(project, it, file) }
        project.testScenes = if (test) others + file.absoluteFile.normalize().path else others
    }

    private fun matches(project: Project, stored: String, file: File): Boolean {
        val dir = File(project.projectPath).absoluteFile.parentFile
        return ProjectSceneList.resolve(stored, dir).absoluteFile.normalize() == file.absoluteFile.normalize()
    }
}
