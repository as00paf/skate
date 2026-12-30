package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.project.Project
import java.io.File

fun ProjectManager.changeSceneList(edit: (Project) -> Unit) {
    val project = currentProject ?: return
    val before = ProjectSceneList.State.of(project)
    edit(project)
    if (ProjectSceneList.State.of(project) != before) saveSceneList()
}

object ProjectSceneList {
    data class State(val scenes: List<String>, val defaultScene: String, val testScenes: List<String> = emptyList()) {
        fun restore(project: Project) {
            project.scenesPath = scenes
            project.defaultScene = defaultScene
            project.testScenes = testScenes
        }

        fun withChanges(before: State, theirs: State) = State(
            withChanges(scenes, before.scenes, theirs.scenes),
            if (defaultScene == before.defaultScene) theirs.defaultScene else defaultScene,
            withChanges(testScenes, before.testScenes, theirs.testScenes),
        )

        private fun withChanges(mine: List<String>, before: List<String>, theirs: List<String>) =
            mine.filter { it in theirs || it !in before } + theirs.filter { it !in before && it !in mine }

        companion object {
            fun of(project: Project) = State(project.scenesPath, project.defaultScene, project.testScenes)
        }
    }

    fun sceneFile(project: Project, name: String): File =
        File(ProjectLayout.scenesDir(projectDir(project)), "$name.scene").absoluteFile.normalize()

    fun resolve(stored: String, projectDir: File): File {
        val dir = projectDir.absoluteFile.normalize()
        val direct = File(stored)
        val candidate = (if (direct.isAbsolute) direct else File(dir, stored)).normalize()
        val usable = candidate.exists() || (direct.isAbsolute && candidate.startsWith(dir))
        val fileName = stored.substringAfterLast('\\').substringAfterLast('/')
        return if (usable) candidate else File(ProjectLayout.scenesDir(dir), fileName)
    }

    fun lists(project: Project, file: File): Boolean = indexOf(project, file) >= 0

    fun add(project: Project, file: File) {
        if (lists(project, file)) return
        project.scenesPath = project.scenesPath + file.absoluteFile.normalize().path
        if (project.defaultScene.isBlank()) project.defaultScene = file.absoluteFile.normalize().path
    }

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
