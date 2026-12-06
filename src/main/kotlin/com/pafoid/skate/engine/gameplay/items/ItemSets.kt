package com.pafoid.skate.engine.gameplay.items

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import java.io.File

/**
 * Bundled item files that game code contributes to the engine's [ItemDatabase] without the engine importing the
 * game (ECS-20), like `ActionPresets` for actions. A game registers its files at startup; the engine reloads the
 * database on each scene init from every registered file, then the open project's `Assets/Items/` folder, whose
 * files override bundled ones with the same id (GPL-24 §7).
 */
object ItemSets {
    private val sets = LinkedHashMap<String, List<String>>()

    /** Adds or replaces the item set [id] (registering twice is harmless). */
    fun register(id: String, paths: List<String>) {
        sets[id] = paths
    }

    fun unregister(id: String) {
        sets.remove(id)
    }

    val ids: Set<String> get() = sets.keys

    /** Loads every registered set into [db], then the project's item folder when [projectRoot] is known. */
    fun load(db: ItemDatabase, projectRoot: File?, read: (String) -> String? = CharacterConfigs::readText) {
        sets.values.forEach { db.loadAll(it, read) }
        projectRoot?.let { db.loadFolder(ProjectLayout.typeDir(it, AssetFolder.ITEMS)) }
    }
}
