package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import java.io.File

/**
 * The prefab assets of a project, by id (ECS-28): every `.prefab` under the project's `Assets/` folder. The files
 * are read again only when one of them is added, removed or modified, so a prefab edited on disk is seen on the next
 * lookup. Unreadable files are reported through [onError] once per change and are left out.
 */
class PrefabLibrary(
    serializer: Serializer,
    private val onError: (File, Throwable) -> Unit = { _, _ -> },
) {
    private val store = PrefabStore(serializer)
    private var root: File? = null
    private var stamp: List<Pair<String, Long>> = emptyList()
    private var assets: Map<String, PrefabAsset> = emptyMap()

    /** The prefab [id] of the project at [projectRoot]; null without a project or when no file has that id. */
    fun find(projectRoot: File?, id: String): PrefabAsset? {
        refresh(projectRoot)
        return assets[id]
    }

    private fun refresh(projectRoot: File?) {
        val dir = projectRoot?.takeIf { it.isDirectory }?.let(ProjectLayout::assetsDir)
        val files = dir?.takeIf { it.isDirectory }?.walkTopDown()
            ?.filter { it.isFile && it.extension == PrefabStore.EXTENSION }?.sortedBy { it.path }?.toList().orEmpty()
        val now = files.map { it.path to it.lastModified() }
        if (projectRoot == root && now == stamp) return
        root = projectRoot
        stamp = now
        assets = if (dir == null) emptyMap() else store.loadAll(dir, onError)
    }
}
