package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.core.StringSource
import java.io.File

object PackedStrings {
    const val PACK_DIR = "strings/game"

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
        StringSource.memory("pack:$PACK_DIR", tables.filterKeys(::isTable).mapKeys { it.key.substringAfterLast('/') })
}
