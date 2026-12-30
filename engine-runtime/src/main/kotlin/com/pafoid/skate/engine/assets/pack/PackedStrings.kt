package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.utils.AssetsResolver
import java.io.File

object PackedStrings {
    const val PACK_DIR = "strings/game"

    private const val LABEL = "pack:$PACK_DIR"

    /** Matches `FileType.TEXT`. */
    const val TYPE = "TEXT"

    fun inputs(sourceDir: File): List<PackInput> =
        sourceDir.listFiles { f -> f.isFile && f.extension == "properties" }.orEmpty()
            .sortedBy { it.name }
            .map { PackInput(it.absolutePath, "$PACK_DIR/${it.name}", TYPE, it.readBytes()) }

    fun isTable(packPath: String): Boolean =
        packPath.startsWith("$PACK_DIR/") && '/' !in packPath.removePrefix("$PACK_DIR/") && packPath.endsWith(".properties")

    /** Paths outside [PACK_DIR] are ignored. */
    fun source(tables: Map<String, ByteArray>): StringSource =
        StringSource.memory(LABEL, tables.filterKeys(::isTable).mapKeys { it.key.substringAfterLast('/') })

    /** Layers the tables of the open pack over the ones [strings] has; false when the pack has none. */
    fun load(strings: StringManager, pack: AssetsResolver): Boolean {
        val tables = pack.readAll(::isTable)
        if (tables.isEmpty()) return false
        strings.addStrings(source(tables))
        return true
    }

    /** Removes the pack's tables from [strings] (project closed). */
    fun unload(strings: StringManager) {
        strings.removeStrings(LABEL)
    }
}
