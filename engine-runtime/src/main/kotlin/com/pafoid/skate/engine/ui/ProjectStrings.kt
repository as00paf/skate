package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import java.io.File
import java.util.Properties

/**
 * A project's own game text: `Assets/strings.properties` and its `strings_<locale>.properties` translations, written
 * by the templates (HUD and menu text of Marble Run, Falling Blocks, ...). The editor layers them over the engine's
 * game tables in `Engine.gameStrings` while the project is open; an export packs them with the engine tables under
 * [PackedStrings.PACK_DIR], where the game already reads its text.
 */
object ProjectStrings {
    /** Label of the project's source in the game strings, so opening another project replaces it. */
    const val LABEL = "project:strings"

    /** The project's default-language table. */
    fun file(projectDir: File): File = File(ProjectLayout.assetsDir(projectDir), ProjectLayout.STRINGS_FILE)

    /**
     * Layers [projectDir]'s tables over the ones [strings] already has, replacing an earlier project's. A project
     * without a table only drops the earlier one. Returns whether the default table was read.
     */
    fun load(strings: StringManager, projectDir: File): Boolean {
        val table = file(projectDir)
        if (!table.isFile) {
            unload(strings)
            return false
        }
        return strings.addStrings(Source(table))
    }

    /** Removes the project's tables from [strings] (project closed). */
    fun unload(strings: StringManager) {
        strings.removeStrings(LABEL)
    }

    /** The default table and its translations as pack inputs under [PackedStrings.PACK_DIR], sorted by name. */
    fun packInputs(projectDir: File): List<PackInput> {
        val table = file(projectDir)
        if (!table.isFile) return emptyList()
        val base = table.nameWithoutExtension
        return table.absoluteFile.parentFile.listFiles { f -> f.isFile && f.extension == "properties" && isTableOf(base, f) }.orEmpty()
            .sortedBy { it.name }
            .map { PackInput(it.absolutePath, "${PackedStrings.PACK_DIR}/${it.name}", PackedStrings.TYPE, it.readBytes()) }
    }

    private fun isTableOf(base: String, file: File): Boolean {
        val name = file.nameWithoutExtension
        return name == base || (StringTables.isLocalized(name) && name.substringBeforeLast('_') == base)
    }

    /** The project's table read from disk under the fixed [LABEL]. */
    private class Source(table: File) : StringSource {
        private val files = StringSource.files(table.path)
        override val label = LABEL
        override fun baseTables(): List<String> = files.baseTables()
        override fun read(name: String): Properties? = files.read(name)
    }
}
