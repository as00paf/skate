package com.pafoid.skate.engine.gameplay.items

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import java.io.File
import java.util.logging.Logger

/** A later definition with the same id replaces the earlier one, so project files override the bundled defaults. */
class ItemDatabase {
    private val items = LinkedHashMap<String, ItemDef>()
    private val logger = Logger.getLogger("ItemDatabase")

    val warnings = mutableListOf<String>()

    val all: Collection<ItemDef> get() = items.values

    operator fun get(id: String): ItemDef? = items[id]

    fun clear() {
        items.clear()
        warnings.clear()
    }

    fun register(def: ItemDef) {
        if (def.id.isBlank()) return warn("Item without an id ignored")
        if (items.put(def.id, def) != null) warn("Duplicate item id '${def.id}': the last definition wins")
    }

    /** Null (with a warning) when invalid. */
    fun load(path: String, text: String): ItemDef? = try {
        engineJson.decodeFromString(ItemDef.serializer(), text).also(::register)
    } catch (e: Exception) {
        warn("Invalid item file '$path': ${e.message}")
        null
    }

    /** Sorted, so the result does not depend on the file system order. */
    fun loadFolder(dir: File): Int {
        if (!dir.isDirectory) return 0
        return dir.walkTopDown().filter { it.isFile && it.name.endsWith(EXTENSION) }.sortedBy { it.path }
            .count { load(it.path, it.readText()) != null }
    }

    fun loadAll(paths: List<String>, read: (String) -> String? = CharacterConfigs::readText): Int = paths.count { path ->
        val text = read(path)
        if (text == null) warn("Item file '$path' not found")
        text != null && load(path, text) != null
    }

    private fun warn(message: String) {
        warnings += message
        logger.warning(message)
    }

    companion object {
        const val EXTENSION = ".item.json"
    }
}
