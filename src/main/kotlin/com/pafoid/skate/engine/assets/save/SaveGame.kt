package com.pafoid.skate.engine.assets.save

import com.pafoid.skate.engine.BuildConfig
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * A save game (REN-28 §15.10.5): named sections of opaque bytes, each owned by the system that writes it (scene
 * state, terrain state, game data). Sections the reader does not know are kept as they are and written back on save.
 * Saves are tied to the engine version that wrote them, with no migration (AST-18 decision 2).
 */
class SaveGame(sections: Map<String, ByteArray> = emptyMap()) {
    private val sections = sortedMapOf<String, ByteArray>()

    init {
        for ((name, bytes) in sections) put(name, bytes)
    }

    val names: Set<String> get() = sections.keys

    operator fun get(name: String): ByteArray? = sections[name]?.copyOf()

    operator fun contains(name: String): Boolean = name in sections

    fun put(name: String, bytes: ByteArray) {
        require(name.isNotBlank()) { "Save section name must not be blank" }
        sections[name] = bytes.copyOf()
    }

    fun remove(name: String): ByteArray? = sections.remove(name)

    /** Deterministic: sections are written sorted by name, so equal saves encode to equal bytes. */
    fun encode(engineVersion: String = BuildConfig.ENGINE_VERSION): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(SAVE_MAGIC)
            out.writeShort(SAVE_FORMAT_VERSION)
            out.writeUTF(engineVersion)
            out.writeInt(sections.size)
            for ((name, data) in sections) {
                out.writeUTF(name)
                out.writeInt(data.size)
                out.write(data)
            }
        }
        return bytes.toByteArray()
    }

    override fun equals(other: Any?): Boolean =
        other is SaveGame && other.sections.keys == sections.keys &&
            sections.all { (name, data) -> data.contentEquals(other.sections.getValue(name)) }

    override fun hashCode(): Int = sections.entries.fold(0) { h, (name, data) -> 31 * h + name.hashCode() + data.contentHashCode() }

    companion object {
        fun decode(bytes: ByteArray, engineVersion: String = BuildConfig.ENGINE_VERSION): SaveGame {
            DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                require(bytes.size >= 4 && input.readInt() == SAVE_MAGIC) { "Not a save game (bad magic)" }
                val format = input.readUnsignedShort()
                require(format == SAVE_FORMAT_VERSION) { "Save format $format is not supported (current $SAVE_FORMAT_VERSION)" }
                val writtenBy = input.readUTF()
                if (writtenBy != engineVersion) throw SaveVersionMismatchException(writtenBy, engineVersion)
                val save = SaveGame()
                repeat(input.readInt()) {
                    val name = input.readUTF()
                    val data = ByteArray(input.readInt())
                    input.readFully(data)
                    save.sections[name] = data
                }
                return save
            }
        }
    }
}

const val SAVE_MAGIC = 0x534B5356 // "SKSV"
const val SAVE_FORMAT_VERSION = 1

class SaveVersionMismatchException(val savedBy: String, val running: String) :
    IllegalStateException("This save was made with engine $savedBy and cannot be loaded by engine $running")
