package com.pafoid.skate.engine.assets.cooked

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.SdfGlyph
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * Baked SDF font atlases (AST-73, TLG-12 §6 slice 8): the export writes each packed font's atlas, generated with its
 * import settings, as `<font>.sdffont`, and the default UI font's as [DEFAULT_PATH], so the game needs no font
 * rasterizer. Big-endian; magic and [VERSION], then a deflated body: atlas size, metrics, glyphs, distances.
 */
object CookedFontFormat {
    const val EXTENSION = "sdffont"
    const val VERSION = 1
    private const val MAGIC = 0x534B4641 // "SKFA"
    private const val MAX_SIDE = 16384

    /** The baked default UI font (`SdfFont.create()` with no file). */
    const val DEFAULT_PATH = "engine:Fonts/default.$EXTENSION"

    fun cookedPath(path: String): String = "$path.$EXTENSION"

    fun encode(data: SdfFontData): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply { writeInt(MAGIC); writeInt(VERSION); flush() }
        DataOutputStream(DeflaterOutputStream(out)).use { d ->
            d.writeInt(data.width); d.writeInt(data.height)
            d.writeFloat(data.lineHeight); d.writeFloat(data.ascent); d.writeInt(data.spread)
            d.writeInt(data.glyphs.size)
            for ((code, g) in data.glyphs) {
                d.writeInt(code); d.writeInt(g.x); d.writeInt(g.y); d.writeInt(g.w); d.writeInt(g.h); d.writeFloat(g.advance)
            }
            d.write(data.distances)
        }
        return out.toByteArray()
    }

    /** An [IOException] for a foreign, short or newer file. */
    fun decode(bytes: ByteArray): SdfFontData {
        val header = DataInputStream(ByteArrayInputStream(bytes))
        try {
            if (header.readInt() != MAGIC) throw IOException("not a .$EXTENSION file")
            val version = header.readInt()
            if (version > VERSION) throw IOException(".$EXTENSION version $version is newer than this engine reads ($VERSION)")
            if (version < 1) throw IOException("bad .$EXTENSION version $version")
            DataInputStream(InflaterInputStream(ByteArrayInputStream(bytes, 8, bytes.size - 8))).use { d ->
                val width = d.readInt()
                val height = d.readInt()
                if (width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) throw IOException("bad .$EXTENSION atlas $width x $height")
                val lineHeight = d.readFloat()
                val ascent = d.readFloat()
                val spread = d.readInt()
                val count = d.readInt()
                if (count !in 0..0x10FFFF) throw IOException("bad .$EXTENSION glyph count $count")
                val glyphs = LinkedHashMap<Int, SdfGlyph>(count)
                repeat(count) {
                    val code = d.readInt()
                    glyphs[code] = SdfGlyph(d.readInt(), d.readInt(), d.readInt(), d.readInt(), d.readFloat())
                }
                val distances = ByteArray(width * height).also { d.readFully(it) }
                return SdfFontData(width, height, distances, glyphs, lineHeight, ascent, spread)
            }
        } catch (e: EOFException) {
            throw IOException(".$EXTENSION file is cut short", e)
        }
    }
}

/** Finds baked font atlases in an exported game (AST-73). */
object CookedFonts {
    /** The baked atlas beside the font file at [path]; null when there is none or the font is newer. */
    fun readFile(path: String): SdfFontData? {
        val cooked = File(CookedFontFormat.cookedPath(path)).takeIf { it.isFile } ?: return null
        val font = File(path)
        if (font.isFile && font.lastModified() > cooked.lastModified()) return null
        return CookedFontFormat.decode(cooked.readBytes())
    }

    /** The baked default UI font of the pack behind [paths]; null outside an exported game. */
    fun readDefault(paths: AssetPaths): SdfFontData? {
        if (paths.packedSize(CookedFontFormat.DEFAULT_PATH) == null) return null
        return paths.readBytes(CookedFontFormat.DEFAULT_PATH)?.let(CookedFontFormat::decode)
    }
}
