package com.pafoid.skate.engine.terrain.surface

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * Magic `SKTR`, format version, terrain id, world fingerprint, the surface id table, then every tile (sorted by
 * position) with its last-stamp and last-fade times, depths and surface bytes; deflated. Deterministic. Surfaces are
 * saved by id, not index, so adding or reordering surfaces never turns sand into snow; an unknown id loads as an
 * untouched texel.
 */
object TrailStateService {
    const val MAGIC = 0x534B5452 // "SKTR"
    const val VERSION = 1
    private const val TEXELS = TrailStore.TILE_TEXELS * TrailStore.TILE_TEXELS

    data class Header(val terrainId: String, val worldFingerprint: Long, val tiles: Int)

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
     * When [worldFingerprint] differs from the section's, the trails no longer fit the ground and the store is cleared
     * instead (trails are cosmetic). Returns true when restored.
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
