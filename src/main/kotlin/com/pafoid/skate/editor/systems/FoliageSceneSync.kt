package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import java.io.File

class FoliageSceneSync(
    private val foliage: () -> FoliageSystem?,
    private val currentScene: () -> Scene?,
    private val projectDir: () -> File?,
) {
    var scenePath: String? = null
        private set

    fun sync() {
        val path = projectDir()?.let { dir -> currentScene()?.let { scenePathOf(it, dir) } }
        val system = foliage() ?: return
        if (path != system.scenePath) system.scenePath = path
        scenePath = path
    }

    fun invalidateMasks() {
        foliage()?.invalidateMasks()
    }

    companion object {
        fun scenePathOf(scene: Scene, projectDir: File): String? {
            if (scene.prefabSource != null) return null
            val dir = projectDir.absoluteFile.normalize()
            val file = scene.saveFile(ProjectLayout.scenesDir(dir))
            return (if (file.startsWith(dir)) file.relativeTo(dir) else file).invariantSeparatorsPath
        }
    }
}
