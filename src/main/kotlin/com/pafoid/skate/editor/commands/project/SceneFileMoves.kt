package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.project.Project
import java.io.File

fun sceneFileOf(project: Project, scene: Scene): File =
    scene.saveFile(ProjectLayout.scenesDir(project.getProjectDirectory()))

object SceneFileMoves {
    fun moveFile(from: File, to: File, registry: AssetRegistry?): Boolean {
        AssetMeta.sidecarOf(to).delete()
        val moved = AssetFileOps.move(from, to, registry)
        if (moved) moveFoliage(from, to)
        return moved
    }

    private fun moveFoliage(from: File, to: File) {
        val source = foliageFolder(from)
        if (source.isDirectory && source != foliageFolder(to)) source.renameTo(foliageFolder(to))
    }

    fun copyFoliage(from: File, to: File) {
        val source = foliageFolder(from)
        val target = foliageFolder(to)
        if (!source.isDirectory || source == target) return
        source.walkTopDown().filter { it.isFile && !AssetMeta.isSidecar(it) }.forEach {
            it.copyTo(File(target, it.relativeTo(source).path), overwrite = true)
        }
    }

    fun moved(from: File, to: File, projects: ProjectManager, sceneManager: SceneManager) {
        val source = from.absoluteFile.normalize()
        val target = to.absoluteFile.normalize()
        if (target.extension == "scene") moveFoliage(source, target)
        sceneManager.openScenes.forEach { scene ->
            scene.sourceFile?.let { file -> relocated(file, source, target)?.let { scene.sourceFile = it } }
        }
        val project = projects.currentProject ?: return
        val before = ProjectSceneList.State.of(project)
        val after = relocated(before, project, source, target)
        if (after == before) return
        after.restore(project)
        projects.isProjectDirty = true
    }

    private fun relocated(
        state: ProjectSceneList.State,
        project: Project,
        from: File,
        to: File,
    ): ProjectSceneList.State {
        val dir = project.getProjectDirectory().absoluteFile.normalize()
        fun moved(stored: String): File? {
            if (stored.isBlank()) return null
            val file = File(stored).let { if (it.isAbsolute) it else File(dir, stored) }.normalize()
            return relocated(file, from, to)
        }
        return ProjectSceneList.State(
            scenes = state.scenes.map { moved(it)?.path ?: it },
            defaultScene = moved(state.defaultScene)?.path ?: state.defaultScene,
            testScenes = state.testScenes.map { moved(it)?.relativeTo(dir)?.invariantSeparatorsPath ?: it },
        )
    }

    private fun relocated(file: File, from: File, to: File): File? = when {
        file == from -> to
        file.startsWith(from) -> File(to, file.relativeTo(from).path)
        else -> null
    }

    private fun foliageFolder(scene: File) = File(scene.path + FoliageMasks.FOLDER_SUFFIX)
}
