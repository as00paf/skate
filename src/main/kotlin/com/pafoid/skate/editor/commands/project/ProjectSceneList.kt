package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.project.Project
import java.io.File

/**
 * Keeps a project's scene list ([Project.scenesPath]) and default scene in step with its scene files: the
 * project opens only the scenes it lists, so a scene file left out of the list is lost to the next session.
 */
object ProjectSceneList {
    /** The list and default scene of a project at one moment, to restore on undo. */
    data class State(val scenes: List<String>, val defaultScene: String, val testScenes: List<String> = emptyList()) {
        fun restore(project: Project) {
            project.scenesPath = scenes
            project.defaultScene = defaultScene
            project.testScenes = testScenes
        }

        companion object {
            fun of(project: Project) = State(project.scenesPath, project.defaultScene, project.testScenes)
        }
    }

    /** Where the editor writes the scene file of the scene [name]. */
    fun sceneFile(project: Project, name: String): File =
        File(ProjectLayout.scenesDir(projectDir(project)), "$name.scene").absoluteFile.normalize()

    /**
     * [stored] as a file: absolute, or relative to [projectDir]. An absolute path outside the project that is not on
     * disk comes from another machine (old projects) and falls back to `<project>/Scenes/<file>`.
     */
    fun resolve(stored: String, projectDir: File): File {
        val dir = projectDir.absoluteFile.normalize()
        val direct = File(stored)
        val candidate = (if (direct.isAbsolute) direct else File(dir, stored)).normalize()
        val usable = candidate.exists() || (direct.isAbsolute && candidate.startsWith(dir))
        val fileName = stored.substringAfterLast('\\').substringAfterLast('/')
        return if (usable) candidate else File(ProjectLayout.scenesDir(dir), fileName)
    }

    fun lists(project: Project, file: File): Boolean = indexOf(project, file) >= 0

    /** Adds [file] at the end of the list; the first scene of an empty list also becomes the default scene. */
    fun add(project: Project, file: File) {
        if (lists(project, file)) return
        project.scenesPath = project.scenesPath + file.absoluteFile.normalize().path
        if (project.defaultScene.isBlank()) project.defaultScene = file.absoluteFile.normalize().path
    }

    /** [from] becomes [to] in place (added when [from] is not listed); the default scene follows it. */
    fun replace(project: Project, from: File, to: File) {
        val index = indexOf(project, from)
        if (index < 0) return add(project, to)
        val path = to.absoluteFile.normalize().path
        val wasTest = TestScenes.isTest(project, from)
        project.scenesPath = project.scenesPath.toMutableList().apply { set(index, path) }.distinct()
        TestScenes.setTest(project, from, false)
        if (wasTest) TestScenes.setTest(project, to, true)
        if (isDefault(project, from)) project.defaultScene = path
    }

    /** Takes [file] out of the list; when it was the default scene, the first remaining scene is the default. */
    fun remove(project: Project, file: File) {
        val index = indexOf(project, file)
        if (index < 0) return
        project.scenesPath = project.scenesPath.toMutableList().apply { removeAt(index) }
        TestScenes.setTest(project, file, false)
        if (isDefault(project, file)) project.defaultScene = project.scenesPath.firstOrNull().orEmpty()
    }

    private fun isDefault(project: Project, file: File): Boolean =
        project.defaultScene.isNotBlank() && same(resolve(project.defaultScene, projectDir(project)), file)

    private fun indexOf(project: Project, file: File): Int {
        val dir = projectDir(project)
        return project.scenesPath.indexOfFirst { same(resolve(it, dir), file) }
    }

    private fun same(a: File, b: File) = a.absoluteFile.normalize() == b.absoluteFile.normalize()

    private fun projectDir(project: Project): File = File(project.projectPath).absoluteFile.parentFile
}
