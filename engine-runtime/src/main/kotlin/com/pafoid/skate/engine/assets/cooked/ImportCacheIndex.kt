package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import com.pafoid.skate.engine.assets.serialization.SchemaMigrations
import com.pafoid.skate.engine.assets.serialization.UnsupportedSchemaException
import com.pafoid.skate.engine.assets.serialization.writeAtomically
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files

/**
 * ImportCache's `index.json` ([FileKind.IMPORT_CACHE_INDEX]): what each source's key was computed for, and when each
 * entry was last used. Not thread-safe: ImportCache holds its own lock around every call.
 */
internal class ImportCacheIndex(private val file: File) {
    /** The size, mtime and settings hash [key] was computed for; [path] is project-relative when inside the project. */
    @Serializable
    data class Row(
        val kind: String,
        val path: String,
        val size: Long,
        val mtime: Long,
        val settings: String,
        val key: String,
    ) {
        fun sameStamp(other: Row) = copy(path = other.path, key = other.key) == other
    }

    @Serializable
    data class EntryUse(val lastUse: Long)

    /** [rows] by source GUID (or `path:<path>` for a source without a `.meta`); [entries] by `<kind>/<key>`. */
    @Serializable
    data class Data(
        val rows: MutableMap<String, Row> = HashMap(),
        val entries: MutableMap<String, EntryUse> = HashMap(),
    )

    private var loaded: Data? = null
    private var dirty = false

    /**
     * Loads on first use. A corrupt or outdated index is deleted and a new one started; one that cannot be read now
     * (another process is replacing it) is left alone.
     */
    val data: Data
        get() = loaded ?: load().also { loaded = it }

    private fun load(): Data {
        val bytes = runCatching { Files.readAllBytes(file.toPath()) }.getOrElse { return Data() }
        return runCatching { decode(String(bytes, Charsets.UTF_8)) }.getOrElse {
            file.delete()
            Data()
        }
    }

    /**
     * The stored key when the row [id] has the same stamp as [current] (a moved file only updates the path), else
     * [current] replaces the row and null is returned: the caller hashes the source and calls [setKey].
     */
    fun trustedKey(id: String, current: Row): String? {
        val row = data.rows[id]?.takeIf { it.sameStamp(current) } ?: return null
        if (row.path != current.path) put(id, row.copy(path = current.path))
        return row.key
    }

    fun put(id: String, row: Row) {
        data.rows[id] = row
        dirty = true
    }

    fun touch(entryId: String, time: Long) {
        data.entries[entryId] = EntryUse(time)
        dirty = true
    }

    fun lastUse(entryId: String): Long? = data.entries[entryId]?.lastUse

    fun forget(entryId: String) {
        if (data.entries.remove(entryId) != null) dirty = true
    }

    /** The `<kind>/<key>` of every entry a row points to. */
    fun liveEntryIds(): Set<String> = data.rows.values.mapTo(HashSet()) { "${it.kind}/${it.key}" }

    /** Never throws: when the file cannot be replaced the changes stay in memory for the next flush. */
    fun flush() {
        val current = loaded ?: return
        if (!dirty) return
        dirty = runCatching { writeAtomically(file, encode(current).toByteArray(Charsets.UTF_8)) }.isFailure
    }

    fun reset() {
        loaded = Data()
        dirty = false
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(data: Data): String {
            val body = json.encodeToJsonElement(Data.serializer(), data).jsonObject
            val schema = SchemaMigrations.SCHEMA_KEY to JsonPrimitive(FileKind.IMPORT_CACHE_INDEX.currentSchema)
            return json.encodeToString(JsonObject.serializer(), JsonObject(mapOf(schema) + body))
        }

        /** No migrations (rule 8): an older schema, including none, throws [OutdatedSchemaException]. */
        fun decode(text: String): Data {
            val root = json.parseToJsonElement(text).jsonObject
            val schema = root[SchemaMigrations.SCHEMA_KEY]?.jsonPrimitive?.intOrNull ?: 0
            val kind = FileKind.IMPORT_CACHE_INDEX
            if (schema > kind.currentSchema) throw UnsupportedSchemaException(kind, schema)
            if (schema < kind.currentSchema) throw OutdatedSchemaException(kind, schema)
            return json.decodeFromJsonElement(Data.serializer(), JsonObject(root - SchemaMigrations.SCHEMA_KEY))
        }
    }
}
