package com.pafoid.skate.engine.render.ui

import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.SamplerDesc
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.rhi.Wrap
import com.pafoid.skate.engine.assets.cooked.CookedFonts
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.decode.FontFace
import com.pafoid.skate.engine.assets.decode.PlacedGlyph
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ui.FontImportSettings
import java.io.File
import org.lwjgl.BufferUtils

/**
 * One glyph of an SDF atlas. [x],[y],[w],[h] is the atlas cell in texels (including the distance-field spread);
 * [advance] is the pen advance in base pixels; the cell's top-left sits at the pen position minus the spread.
 */
class SdfGlyph(val x: Int, val y: Int, val w: Int, val h: Int, val advance: Float)

/** CPU-side result of SDF font generation: an 8-bit distance atlas (128 = outline) and glyph metrics. */
class SdfFontData(
    val width: Int,
    val height: Int,
    /** One byte per texel: distance mapped so 0.5 is the glyph edge. */
    val distances: ByteArray,
    val glyphs: Map<Int, SdfGlyph>,
    /** Font ascent + descent in base pixels (the unscaled line height). */
    val lineHeight: Float,
    val ascent: Float,
    val spread: Int,
)

/** Signed-distance-field generation; pure, no GL. Glyphs come from a platform [FontFace] (`PlatformDecoders.fonts`). */
object SdfGenerator {
    /**
     * Converts an 8-bit coverage image to a distance field. Output 128 lies on the outline, 255 is [spread] texels
     * or more inside, 0 is [spread] texels or more outside.
     */
    fun distanceField(coverage: ByteArray, w: Int, h: Int, spread: Int): ByteArray {
        val out = ByteArray(w * h)
        val maxSq = (spread * spread).toFloat()
        for (y in 0 until h) for (x in 0 until w) {
            val inside = (coverage[y * w + x].toInt() and 0xFF) >= 128
            var best = maxSq
            for (dy in -spread..spread) {
                val yy = y + dy
                if (yy !in 0 until h) continue
                for (dx in -spread..spread) {
                    val d = (dx * dx + dy * dy).toFloat()
                    if (d >= best) continue
                    val xx = x + dx
                    if (xx !in 0 until w) continue
                    if (((coverage[yy * w + xx].toInt() and 0xFF) >= 128) != inside) best = d
                }
            }
            val dist = kotlin.math.sqrt(best)
            val signed = if (inside) dist else -dist
            out[y * w + x] = (128f + signed / spread * 128f).toInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    /** Where each glyph sits in the atlas, and the atlas size: the cheap half of [generate] (no rasterizing), for estimates. */
    class Layout(val glyphs: Map<Int, SdfGlyph>, val atlasWidth: Int, val atlasHeight: Int, val lineHeight: Int, val ascent: Int)

    /** Lays out [chars] of [face] (already at its base pixel size); characters it cannot draw are left out. */
    fun layout(face: FontFace, chars: IntArray, spread: Int = 8, atlasWidth: Int = 1024): Layout {
        val ascent = face.ascent
        val lineHeight = ascent + face.descent

        val cellH = lineHeight + 2 * spread
        val glyphs = LinkedHashMap<Int, SdfGlyph>()
        var penX = 0
        var penY = 0
        for (code in chars.distinct().filter(face::canDisplay)) {
            val adv = face.advance(code)
            val cellW = kotlin.math.ceil(adv).toInt() + 2 * spread
            if (penX + cellW > atlasWidth) { penX = 0; penY += cellH }
            glyphs[code] = SdfGlyph(penX, penY, cellW, cellH, adv)
            penX += cellW
        }
        return Layout(glyphs, atlasWidth, penY + cellH, lineHeight, ascent)
    }

    /** Rasterizes [chars] with [face] and packs their distance fields into one atlas. */
    fun generate(face: FontFace, chars: IntArray, spread: Int = 8, atlasWidth: Int = 1024): SdfFontData {
        val layout = layout(face, chars, spread, atlasWidth)
        val glyphs = layout.glyphs
        val ascent = layout.ascent
        val lineHeight = layout.lineHeight
        val atlasHeight = layout.atlasHeight

        val coverage = face.rasterize(atlasWidth, atlasHeight, glyphs.map { (code, glyph) ->
            PlacedGlyph(code, (glyph.x + spread).toFloat(), (glyph.y + spread + ascent).toFloat())
        })

        // Fields are computed per cell so neighbouring glyphs never bleed into each other.
        val distances = ByteArray(atlasWidth * atlasHeight)
        for (glyph in glyphs.values) {
            val cell = ByteArray(glyph.w * glyph.h)
            for (yy in 0 until glyph.h) System.arraycopy(coverage, (glyph.y + yy) * atlasWidth + glyph.x, cell, yy * glyph.w, glyph.w)
            val field = distanceField(cell, glyph.w, glyph.h, spread)
            for (yy in 0 until glyph.h) System.arraycopy(field, yy * glyph.w, distances, (glyph.y + yy) * atlasWidth + glyph.x, glyph.w)
        }
        return SdfFontData(atlasWidth, atlasHeight, distances, glyphs, lineHeight.toFloat(), ascent.toFloat(), spread)
    }

    /** Printable Latin ranges (ASCII, Latin-1, Latin Extended-A) plus common punctuation. */
    val LATIN: IntArray = (32..126).toList().plus(160..255).plus(256..383).plus(listOf(0x2013, 0x2014, 0x2018, 0x2019, 0x201C, 0x201D, 0x2026, 0x20AC)).toIntArray()
}

/** Proportional font rendered from a signed-distance atlas: text stays crisp at any size (see the batch shader). */
class SdfFont(val texture: Texture, private val data: SdfFontData) : UiFont {
    private val fallback = data.glyphs['?'.code]

    fun destroy() {
        texture.rhi?.close()
        texture.rhi = null
        texture.texId = 0
    }

    companion object {
        /**
         * Default UI font: proportional SDF atlas (Latin, Latin-1, Latin Extended-A); pass a TTF/OTF [file] for a custom
         * typeface. The atlas is the one baked at export when there is one ([load]). Must run on the GL thread.
         */
        fun create(file: File? = null, settings: FontImportSettings = FontImportSettings(), paths: AssetPaths? = null): SdfFont {
            val data = load(file, settings, paths)
            return SdfFont(upload(data), data)
        }

        /**
         * GUI-31: the atlas baked at export (AST-73) when there is one, so an exported game needs no font rasterizer:
         * `<file>.sdffont` beside [file], or the pack's baked default font behind [paths] when [file] is null.
         * Otherwise (the editor, or a missing or unreadable baked file) it is [generate]d.
         */
        fun load(file: File?, settings: FontImportSettings = FontImportSettings(), paths: AssetPaths? = null): SdfFontData {
            val baked = runCatching {
                if (file != null) CookedFonts.readFile(file.path) else paths?.let(CookedFonts::readDefault)
            }.getOrNull()
            return baked ?: generate(file, settings)
        }

        /** The atlas size and glyph count [file] would get under [settings], without rasterizing it (GUI-22). */
        fun estimate(file: File?, settings: FontImportSettings = FontImportSettings()): SdfGenerator.Layout {
            val s = settings.sanitized()
            return SdfGenerator.layout(PlatformDecoders.fonts.open(file, s.basePx), s.charset.chars, s.spread, s.atlasWidth)
        }

        /** The CPU-side atlas for [file] (the default font when null) under [settings] (GUI-22); no GL. */
        fun generate(file: File?, settings: FontImportSettings = FontImportSettings()): SdfFontData {
            val s = settings.sanitized()
            return SdfGenerator.generate(PlatformDecoders.fonts.open(file, s.basePx), s.charset.chars, s.spread, s.atlasWidth)
        }

        private fun upload(data: SdfFontData): Texture {
            val buffer = BufferUtils.createByteBuffer(data.width * data.height * 4)
            for (d in data.distances) buffer.put(-1).put(-1).put(-1).put(d)
            buffer.flip()
            val texture = Texture(data.width, data.height, 1, 4, false, null)
            // Clamped so glyphs on the atlas border never sample the opposite side (was legacy GL_CLAMP)
            val rhi = RhiContext.require().createTexture(TextureDesc(
                TextureType.TEXTURE_2D, PixelFormat.RGBA8, data.width, data.height,
                sampler = SamplerDesc(minFilter = Filter.LINEAR, magFilter = Filter.LINEAR, wrap = Wrap.CLAMP_TO_EDGE),
            ))
            rhi.upload(0, 0, buffer)
            texture.rhi = rhi
            texture.texId = rhi.nativeHandle.toInt()
            return texture
        }
    }

    private fun glyph(c: Char): SdfGlyph? = data.glyphs[c.code] ?: fallback

    override fun measure(text: String, size: Float): Float {
        val scale = size / data.lineHeight
        var w = 0f
        for (c in text) glyph(c)?.let { w += it.advance * scale }
        return w
    }

    override fun draw(list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float): Float {
        val scale = size / data.lineHeight
        val pad = data.spread * scale
        var pen = x
        for (c in text) {
            val gl = glyph(c) ?: continue
            list.drawSdfGlyph(
                texture, pen - pad, y - pad, gl.w * scale, gl.h * scale,
                gl.x / data.width.toFloat(), gl.y / data.height.toFloat(),
                (gl.x + gl.w) / data.width.toFloat(), (gl.y + gl.h) / data.height.toFloat(),
                r, g, b, a,
            )
            pen += gl.advance * scale
        }
        return pen - x
    }
}
