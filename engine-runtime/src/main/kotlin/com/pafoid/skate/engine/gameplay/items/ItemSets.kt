package com.pafoid.skate.engine.gameplay.items

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.BuiltInFeatures
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import java.io.File

/**
 * Bundled item files a game contributes without the engine importing it. The project's `Assets/Items/` files load
 * after them and override bundled ones with the same id.
 */
object ItemSets {
    private val sets = LinkedHashMap<String, List<String>>()

    fun register(id: String, paths: List<String>) {
        sets[id] = paths
    }

    fun unregister(id: String) {
        sets.remove(id)
    }

    val ids: Set<String> get() = sets.keys.also { BuiltInFeatures.register() }

    fun load(db: ItemDatabase, projectRoot: File?, read: (String) -> String? = CharacterConfigs::readText, packed: List<String> = emptyList()) {
        BuiltInFeatures.register()
        sets.values.forEach { db.loadAll(it, read) }
        projectRoot?.let { db.loadFolder(ProjectLayout.typeDir(it, AssetFolder.ITEMS)) }
        db.loadAll(packed, read)
    }

    /** Empty in the editor. */
    fun packedItems(paths: AssetPaths): List<String> =
        paths.packedFiles("${ProjectLayout.ASSETS_DIR}/${AssetFolder.ITEMS.dirName}").filter { it.endsWith(ItemDatabase.EXTENSION) }
}
