package com.pafoid.skate.engine.terrain.surface

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * The trail section of a save game (REN-44 §4.2, human Q2): magic `SKTR`, format version, terrain id, world
 * fingerprint, the table of surface ids the tiles use, then every tile (sorted by position) with its last-stamp and
 * last-fade game times, 16-bit depths and surface bytes; deflated. Next to the scatter `SKSD` section in the save
 * container (AST-41); opaque bytes to it. Encoding is deterministic: encoding a store restored from a section gives
 * the same bytes.
 *
 * Surfaces are saved by id, not by their index in [SurfaceTypes.ALL], so adding or reordering surfaces in a later
 * version never turns sand into snow; an id that no longer exists loads as an untouched texel (no trail).
 */
object TrailStateService {
    const val MAGIC = 0x534B5452 // "SKTR"
    const val VERSION = 1
    private const val TEXELS = TrailStore.TILE_TEXELS * TrailStore.TILE_TEXELS

    /** The header of a section, read without its tiles. */
    data class Header(val terrainId: String, val worldFingerprint: Long, val tiles: Int)

    /** Encodes [store] of terrain [terrainId] whose world hashes to [worldFingerprint]. */
    fun snapshot(terrainId: String, worldFingerprint: Long, store: TrailStore): ByteArray {
        val tiles = ArrayList<TrailTile>(store.tileCount).also { list -> store.forEachTile { list += it } }
        tiles.sortWith(compareBy<TrailTile>({ it.tx }, { it.tz }))
        // Surface table: ids in first-use order over the sorted tiles, so the bytes are deterministic
        val table = ArrayList<String>()
        val local = IntArray(256)
        for (t in tiles) for (b in t.surface) {
            val s = b.toInt() and 255
            if (s == 0 || local[s] != 0) continue
            table += (SurfaceTypes.byCode(s) ?: SurfaceTypes.DEFAULT).id
            local[s] = table.size
        }
        val raw = ByteArrayOutputStream()
        DataOutputStream(raw).use { out ->
            out.writeInt(MAGIC); out.writeShort(VERSION)
            out.writeUTF(terrainId); out.writeLong(worldFingerprint)
            out.writeShort(table.size)
            table.forEach(out::writeUTF)
            out.writeInt(tiles.size)
            for (t in tiles) {
                out.writeInt(t.tx); out.writeInt(t.tz)
                out.writeFloat(t.lastStamp); out.writeFloat(t.lastDecay)
                for (d in t.depth) out.writeChar(d.code)
                for (b in t.surface) out.writeByte(local[b.toInt() and 255])
            }
        }
        val packed = ByteArrayOutputStream()
        DeflaterOutputStream(packed).use { it.write(raw.toByteArray()) }
        return packed.toByteArray()
    }

    fun header(bytes: ByteArray): Header = read(bytes) { input, id, fingerprint -> Header(id, fingerprint, input.readTilesCount()) }

    /**
     * Restores [bytes] into [store], replacing its trails. When [worldFingerprint] is given and differs from the
     * section's (a patch changed the terrain under the save), the trails no longer fit the ground: the store is
     * cleared instead (trails are cosmetic). Returns true when trails were restored.
     */
    fun restore(bytes: ByteArray, store: TrailStore, worldFingerprint: Long? = null): Boolean = read(bytes) { input, _, fingerprint ->
        if (worldFingerprint != null && worldFingerprint != fingerprint) {
            store.clear()
            return@read false
        }
        val table = IntArray(input.readUnsignedShort() + 1)
        for (i in 1 until table.size) {
            val surface = SurfaceTypes.find(input.readUTF())
            table[i] = if (surface == null) 0 else SurfaceTypes.code(surface)
        }
        val tiles = ArrayList<TrailTile>()
        repeat(input.readInt()) {
            val t = TrailTile(input.readInt(), input.readInt())
            t.lastStamp = input.readFloat(); t.lastDecay = input.readFloat()
            for (p in 0 until TEXELS) t.depth[p] = input.readChar()
            for (p in 0 until TEXELS) {
                val s = table.getOrElse(input.readUnsignedByte()) { 0 }
                t.surface[p] = s.toByte()
                if (s == 0) t.depth[p] = 0.toChar()
            }
            tiles += t
        }
        store.restore(tiles)
        true
    }

    private fun DataInputStream.readTilesCount(): Int {
        repeat(readUnsignedShort()) { readUTF() }
        return readInt()
    }

    private inline fun <T> read(bytes: ByteArray, body: (DataInputStream, String, Long) -> T): T {
        val raw = InflaterInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
        DataInputStream(ByteArrayInputStream(raw)).use { input ->
            require(input.readInt() == MAGIC) { "Not a trail section (bad magic)" }
            val version = input.readUnsignedShort()
            require(version == VERSION) { "Trail section version $version is not supported (current $VERSION)" }
            return body(input, input.readUTF(), input.readLong())
        }
    }
}
