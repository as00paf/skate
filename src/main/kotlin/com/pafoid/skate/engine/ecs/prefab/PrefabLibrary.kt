package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import java.io.File

/**
 * The prefab assets of a project, by id (ECS-28): every `.prefab` under the project's `Assets/` folder. The files
 * are read again only when one of them is added, removed or modified, so a prefab edited on disk is seen on the next
 * lookup. Unreadable files are reported through [onError] once per change and are left out. When two files share an
 * id, the last one in path order wins, for [find] and [fileOf] alike.
 */
class PrefabLibrary(
    serializer: Serializer,
    private val onError: (File, Throwable) -> Unit = { _, _ -> },
) {
    private val store = PrefabStore(serializer)
    private var root: File? = null
    private var stamp: List<Triple<String, Long, Long>> = emptyList()
    private var assets: Map<String, Pair<PrefabAsset, File>> = emptyMap()

    /** The prefab [id] of the project at [projectRoot]; null without a project or when no file has that id. */
    fun find(projectRoot: File?, id: String): PrefabAsset? {
        refresh(projectRoot)
        return assets[id]?.first
    }

    /** The `.prefab` file [find] reads [id] from (ECS-23: where Apply writes); null when no file has that id. */
    fun fileOf(projectRoot: File?, id: String): File? {
        refresh(projectRoot)
        return assets[id]?.second
    }

    private fun refresh(projectRoot: File?) {
        val dir = projectRoot?.takeIf { it.isDirectory }?.let(ProjectLayout::assetsDir)
        val files = dir?.takeIf { it.isDirectory }?.walkTopDown()
            ?.filter { it.isFile && it.extension == PrefabStore.EXTENSION }?.sortedBy { it.path }?.toList().orEmpty()
        val now = files.map { Triple(it.path, it.lastModified(), it.length()) }
        if (projectRoot == root && now == stamp) return
        root = projectRoot
        stamp = now
        val loaded = LinkedHashMap<String, Pair<PrefabAsset, File>>()
        files.forEach { file ->
            try {
                val asset = store.load(file)
                loaded[asset.id] = asset to file
            } catch (e: Exception) {
                onError(file, e)
            }
        }
        assets = loaded
    }
}

/**
 * Saves [asset] to [file] and makes sure the file's modification time moves forward, so every [PrefabLibrary] sees
 * the change even when two saves fall in the same clock tick (an Apply undone right away).
 */
fun PrefabStore.saveChanged(asset: PrefabAsset, file: File) {
    val before = if (file.exists()) file.lastModified() else 0L
    save(asset, file)
    if (file.lastModified() <= before) file.setLastModified(before + MTIME_STEP_MS)
}

private const val MTIME_STEP_MS = 1000L
