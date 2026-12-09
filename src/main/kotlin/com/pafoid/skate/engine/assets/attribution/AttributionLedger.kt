package com.pafoid.skate.engine.assets.attribution

import com.pafoid.skate.engine.assets.project.ProjectLayout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

@Serializable
data class LedgerAuthor(val name: String, val url: String? = null)

@Serializable
data class LedgerLicense(val spdx: String, val url: String = "")

/** One imported store item and the GUIDs of every file it put in the project (AST-16 §6.2). */
@Serializable
data class LedgerEntry(
    val assetIds: List<String>,
    val provider: String,
    val sourceId: String,
    val revision: String? = null,
    val variant: String? = null,
    val title: String,
    val sourceUrl: String,
    val authors: List<LedgerAuthor> = emptyList(),
    val license: LedgerLicense,
    val modifications: List<String> = emptyList(),
    val retrievedAt: String,
    /**
     * What the import put in the project, project-relative with `/` (AST-28): item folders (`Assets/Models/<slug>`,
     * `Assets/Textures/<slug>`) and single files (`Assets/Materials/<slug>.skmat`). Undo and re-import find the files
     * through them, without the registry.
     */
    val folders: List<String> = emptyList(),
)

/** `<project>/.skate/attribution.json`: committed with the project, never scanned into the `AssetRegistry`. */
@Serializable
data class AttributionLedger(val schema: Int = CURRENT_SCHEMA, val entries: List<LedgerEntry> = emptyList()) {

    fun find(provider: String, sourceId: String): LedgerEntry? = entries.firstOrNull { it.provider == provider && it.sourceId == sourceId }

    /** Replaces the entry for the same (provider, sourceId), or appends. */
    fun upsert(entry: LedgerEntry): AttributionLedger =
        copy(entries = entries.filterNot { it.provider == entry.provider && it.sourceId == entry.sourceId } + entry)

    fun remove(provider: String, sourceId: String): AttributionLedger =
        copy(entries = entries.filterNot { it.provider == provider && it.sourceId == sourceId })

    /** Drops [ids] from every entry and removes entries left without files (asset deleted in the editor). */
    fun removeAssetIds(ids: Set<String>): AttributionLedger =
        copy(entries = entries.map { it.copy(assetIds = it.assetIds - ids) }.filter { it.assetIds.isNotEmpty() })

    /** Entries with at least one file in [ids] (credits for a packed export, AST-16 §6.2). */
    fun entriesFor(ids: Set<String>): List<LedgerEntry> = entries.filter { e -> e.assetIds.any { it in ids } }

    companion object {
        /** 2 (AST-28): `folder` became [LedgerEntry.folders], with imports in the type folders. */
        const val CURRENT_SCHEMA = 2
        const val FILE_NAME = "attribution.json"

        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

        fun file(projectDir: File): File = File(projectDir, "${ProjectLayout.HIDDEN_DIR}/$FILE_NAME")

        fun encode(ledger: AttributionLedger): String = json.encodeToString(serializer(), ledger)

        fun decode(text: String): AttributionLedger {
            val element = json.parseToJsonElement(text)
            val schema = (element as? JsonObject)?.get("schema")?.jsonPrimitive?.int ?: CURRENT_SCHEMA
            return json.decodeFromJsonElement(serializer(), migrate(schema, element))
        }

        /**
         * Upgrade hook mirroring `SchemaMigrations`. Schema 1 ledgers (imports under `Assets/Store/`, before AST-26)
         * are not converted (AST-26 decision 7): they are reported as unsupported.
         */
        fun migrate(schema: Int, element: JsonElement): JsonElement {
            require(schema <= CURRENT_SCHEMA) { "Attribution ledger schema $schema is newer than supported $CURRENT_SCHEMA" }
            if (schema < CURRENT_SCHEMA) throw UnsupportedLedgerException(schema)
            return element
        }

        /**
         * AST-25: drops [ids] (GUIDs of deleted files) from the project's ledger, removing entries left without files.
         * Returns the original versions of the entries it changed, for [restoreEntries]; the file is untouched (and an
         * empty list returned) when no entry refers to [ids] or the project has no ledger.
         */
        fun forgetAssets(projectDir: File, ids: Set<String>): List<LedgerEntry> {
            if (ids.isEmpty() || !file(projectDir).isFile) return emptyList()
            val ledger = load(projectDir)
            val touched = ledger.entriesFor(ids)
            if (touched.isNotEmpty()) save(projectDir, ledger.removeAssetIds(ids))
            return touched
        }

        /** Undo of [forgetAssets]: puts the original [entries] back (replacing their trimmed versions). */
        fun restoreEntries(projectDir: File, entries: List<LedgerEntry>) {
            if (entries.isEmpty()) return
            save(projectDir, entries.fold(load(projectDir)) { ledger, entry -> ledger.upsert(entry) })
        }

        fun load(projectDir: File): AttributionLedger {
            val f = file(projectDir)
            return if (f.isFile) decode(f.readText()) else AttributionLedger()
        }

        fun save(projectDir: File, ledger: AttributionLedger) {
            ProjectLayout.ensureHiddenDir(projectDir)
            file(projectDir).writeText(encode(ledger))
        }
    }
}

/** A ledger written before AST-28 (schema [schema]); projects from before the typed folders are unsupported. */
class UnsupportedLedgerException(val schema: Int) :
    java.io.IOException("Attribution ledger schema $schema is from before typed asset folders and is not supported; remove .skate/attribution.json to import again")
