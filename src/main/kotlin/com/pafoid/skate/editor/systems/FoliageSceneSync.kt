package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.FoliageSystem

class FoliageSceneSync(
    private val foliage: () -> FoliageSystem?,
    private val currentScene: () -> Scene?,
    private val hasProject: () -> Boolean,
) {
    var scenePath: String? = null
        private set

    fun sync() {
        val path = currentScene()?.takeIf { hasProject() }?.let(::scenePathOf)
        val system = foliage() ?: return
        if (path != system.scenePath) system.scenePath = path
        scenePath = path
    }

    fun invalidateMasks() {
        foliage()?.invalidateMasks()
    }

    companion object {
        fun scenePathOf(scene: Scene): String? =
            if (scene.prefabSource != null) null else "${ProjectLayout.SCENES_DIR}/${scene.name}.scene"
    }
}
