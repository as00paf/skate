package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.FoliageSystem

/**
 * EDT-160 (REN-38, AST-65): tells [FoliageSystem] which scene file is open, so it finds the scene's foliage sidecars
 * (`<scene>.foliage/<entity guid>/<layer>.png` density masks and placement caches).
 *
 * The editor saves a scene to `Scenes/<name>.scene` in the project, so the path follows the
 * current scene: opening one, switching tabs, renaming, Save As and closing all change it. [sync] runs every editor
 * frame and only writes the system when the path changed (which drops its cached masks). A prefab stage has no
 * foliage sidecars (null).
 */
class FoliageSceneSync(
    private val foliage: () -> FoliageSystem?,
    private val currentScene: () -> Scene?,
    private val hasProject: () -> Boolean,
) {
    /** The scene path last given to the system. */
    var scenePath: String? = null
        private set

    fun sync() {
        val path = currentScene()?.takeIf { hasProject() }?.let(::scenePathOf)
        val system = foliage() ?: return
        if (path != system.scenePath) system.scenePath = path
        scenePath = path
    }

    /**
     * Re-reads every density mask on the system's next update: call after a paint stroke wrote a mask, so the
     * patch regrows at once instead of at the system's next periodic check.
     */
    fun invalidateMasks() {
        foliage()?.invalidateMasks()
    }

    companion object {
        /** The project-relative file [scene] is saved to, or null for a prefab stage. */
        fun scenePathOf(scene: Scene): String? =
            if (scene.prefabSource != null) null else "${ProjectLayout.SCENES_DIR}/${scene.name}.scene"
    }
}
