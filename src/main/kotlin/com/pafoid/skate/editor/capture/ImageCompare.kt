package com.pafoid.skate.editor.capture

import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

object ImageCompare {
    data class Mask(val x: Int, val y: Int, val width: Int, val height: Int) {
        fun contains(px: Int, py: Int): Boolean = px >= x && py >= y && px < x + width && py < y + height
    }

    data class Options(
        val tolerance: Int = DEFAULT_TOLERANCE,
        val perceptual: Double = 0.0,
        val maxDiff: Double = 0.0,
        val masks: List<Mask> = emptyList(),
    ) {
        init {
            require(tolerance in 0..MAX_LEVEL) { "tolerance must be from 0 to $MAX_LEVEL" }
            require(perceptual in 0.0..1.0) { "perceptual must be from 0 to 1" }
            require(maxDiff in 0.0..1.0) { "maxDiff must be from 0 to 1" }
        }
    }

    class Result(
        val compared: Int,
        val different: Int,
        val maxDelta: Int,
        val diff: BufferedImage,
        private val maxDiff: Double,
    ) {
        val share: Double get() = if (compared == 0) 0.0 else different.toDouble() / compared
        val matches: Boolean get() = share <= maxDiff
    }

    sealed interface FileComparison {
        data class Unreadable(val file: File) : FileComparison

        data class SizeChanged(
            val baselineWidth: Int,
            val baselineHeight: Int,
            val shotWidth: Int,
            val shotHeight: Int,
        ) : FileComparison

        class Compared(val result: Result, val baseline: BufferedImage, val shot: BufferedImage) : FileComparison {
            fun writeDiff(file: File) = CaptureImages.write(result.diff, file)

            fun cells(label: String): List<CaptureImages.Cell> = listOf(
                CaptureImages.Cell(CaptureImages.frame(baseline), "$label: baseline"),
                CaptureImages.Cell(CaptureImages.frame(shot), "$label: shot"),
                CaptureImages.Cell(CaptureImages.frame(result.diff), "$label: ${result.different} px differ"),
            )
        }
    }

    const val DEFAULT_TOLERANCE = 2
    const val MAX_LEVEL = 255

    const val DIFF_RGB = 0xFF0000

    private const val WY = 0.5053
    private const val WI = 0.299
    private const val WQ = 0.1957
    private const val MAX_YIQ_DELTA = 35215.0

    private const val FADE = 0.1

    fun compareFiles(baseline: File, shot: File, options: Options = Options()): FileComparison {
        val b = read(baseline)
        val s = read(shot)
        return when {
            b == null -> FileComparison.Unreadable(baseline)
            s == null -> FileComparison.Unreadable(shot)
            b.width != s.width || b.height != s.height ->
                FileComparison.SizeChanged(b.width, b.height, s.width, s.height)
            else -> FileComparison.Compared(compare(b, s, options), b, s)
        }
    }

    fun writeSheet(cells: List<CaptureImages.Cell>, file: File) =
        CaptureImages.writeSheet(cells, file, columns = SHEET_COLUMNS)

    private const val SHEET_COLUMNS = 3

    private fun read(file: File): BufferedImage? = try {
        if (file.isFile) ImageIO.read(file) else null
    } catch (_: IOException) {
        null
    }

    fun compare(baseline: BufferedImage, actual: BufferedImage, options: Options = Options()): Result {
        require(baseline.width == actual.width && baseline.height == actual.height) {
            "sizes differ: ${baseline.width}x${baseline.height} and ${actual.width}x${actual.height}"
        }
        val w = baseline.width
        val h = baseline.height
        val diff = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val a = IntArray(w)
        val b = IntArray(w)
        val out = IntArray(w)
        var compared = 0
        var different = 0
        var maxDelta = 0
        for (y in 0 until h) {
            baseline.getRGB(0, y, w, 1, a, 0, w)
            actual.getRGB(0, y, w, 1, b, 0, w)
            for (x in 0 until w) {
                val grey = faded(a[x])
                if (options.masks.any { it.contains(x, y) }) {
                    out[x] = masked(grey)
                    continue
                }
                compared++
                val delta = channelDelta(a[x], b[x])
                maxDelta = max(maxDelta, delta)
                val differs = delta > options.tolerance &&
                    (options.perceptual <= 0.0 || distance(a[x], b[x]) > options.perceptual)
                if (differs) different++
                out[x] = if (differs) DIFF_RGB else (grey shl 16) or (grey shl 8) or grey
            }
            diff.setRGB(0, y, w, 1, out, 0, w)
        }
        return Result(compared, different, maxDelta, diff, options.maxDiff)
    }

    fun channelDelta(p: Int, q: Int): Int = max(
        abs(((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)),
        max(abs(((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)), abs((p and 0xFF) - (q and 0xFF))),
    )

    fun distance(p: Int, q: Int): Double {
        val r = ((p shr 16) and 0xFF) - ((q shr 16) and 0xFF).toDouble()
        val g = ((p shr 8) and 0xFF) - ((q shr 8) and 0xFF).toDouble()
        val bl = (p and 0xFF) - (q and 0xFF).toDouble()
        val y = r * 0.29889531 + g * 0.58662247 + bl * 0.11448223
        val i = r * 0.59597799 - g * 0.27417610 - bl * 0.32180189
        val q2 = r * 0.21147017 - g * 0.52261711 + bl * 0.31114694
        return sqrt((WY * y * y + WI * i * i + WQ * q2 * q2) / MAX_YIQ_DELTA)
    }

    private fun faded(rgb: Int): Int {
        val luma = ((rgb shr 16) and 0xFF) * 0.299 + ((rgb shr 8) and 0xFF) * 0.587 + (rgb and 0xFF) * 0.114
        return (MAX_LEVEL + (luma - MAX_LEVEL) * FADE).toInt().coerceIn(0, MAX_LEVEL)
    }

    private fun masked(grey: Int): Int {
        val rg = grey * 3 / 4
        return (rg shl 16) or (rg shl 8) or MAX_LEVEL
    }
}
