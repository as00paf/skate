package com.pafoid.skate.editor.capture

import com.pafoid.skate.engine.render.capture.CapturedFrame
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

object CaptureImages {
    class Cell(val frame: CapturedFrame, val label: String)

    data class SheetLayout(val columns: Int, val rows: Int, val cellWidth: Int, val cellHeight: Int) {
        val width: Int get() = columns * cellWidth + (columns + 1) * GAP
        val height: Int get() = rows * (cellHeight + LABEL_HEIGHT) + (rows + 1) * GAP

        fun origin(index: Int): Pair<Int, Int> {
            val column = index % columns
            val row = index / columns
            return GAP + column * (cellWidth + GAP) to GAP + row * (cellHeight + LABEL_HEIGHT + GAP)
        }
    }

    const val GAP = 4
    const val LABEL_HEIGHT = 18
    const val MAX_COLUMNS = 4
    const val MAX_CELL_WIDTH = 480

    fun layout(count: Int, frameWidth: Int, frameHeight: Int, columns: Int? = null): SheetLayout {
        require(count > 0 && frameWidth > 0 && frameHeight > 0) { "empty sheet: $count frames of $frameWidth x $frameHeight" }
        require(columns == null || columns > 0) { "columns must be positive: $columns" }
        val columns = min(count, columns ?: min(MAX_COLUMNS, ceil(sqrt(count.toDouble())).toInt()))
        val rows = (count + columns - 1) / columns
        val cellWidth = min(frameWidth, MAX_CELL_WIDTH)
        val cellHeight = maxOf(1, (frameHeight.toLong() * cellWidth / frameWidth).toInt())
        return SheetLayout(columns, rows, cellWidth, cellHeight)
    }

    fun writePng(frame: CapturedFrame, file: File) = write(image(frame), file)

    fun writeSheet(cells: List<Cell>, file: File, columns: Int? = null) = write(sheet(cells, columns), file)

    fun write(image: BufferedImage, file: File) {
        file.absoluteFile.parentFile?.mkdirs()
        if (!ImageIO.write(image, "png", file)) throw IOException("no PNG writer")
    }

    fun sheet(cells: List<Cell>, columns: Int? = null): BufferedImage {
        val first = cells.firstOrNull()?.frame ?: throw IllegalArgumentException("a contact sheet needs at least one frame")
        val layout = layout(cells.size, first.width, first.height, columns)
        val out = BufferedImage(layout.width, layout.height, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.color = Color(24, 24, 24)
            g.fillRect(0, 0, layout.width, layout.height)
            g.font = Font(Font.SANS_SERIF, Font.PLAIN, 12)
            cells.forEachIndexed { i, cell ->
                val (x, y) = layout.origin(i)
                g.drawImage(image(cell.frame), x, y, layout.cellWidth, layout.cellHeight, null)
                g.color = Color(230, 230, 230)
                g.drawString(cell.label, x + 2, y + layout.cellHeight + LABEL_HEIGHT - 5)
            }
        } finally {
            g.dispose()
        }
        return out
    }

    fun preview(png: ByteArray, maxBytes: Int): ByteArray {
        if (png.size <= maxBytes) return png
        var image = ImageIO.read(ByteArrayInputStream(png)) ?: throw IOException("not a readable image")
        while (true) {
            val width = maxOf(1, image.width / 2)
            val height = maxOf(1, image.height / 2)
            val smaller = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val g = smaller.createGraphics()
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.drawImage(image, 0, 0, width, height, null)
            } finally {
                g.dispose()
            }
            val bytes = encode(smaller)
            if (bytes.size <= maxBytes || (width == 1 && height == 1)) return bytes
            image = smaller
        }
    }

    fun image(frame: CapturedFrame): BufferedImage {
        val out = BufferedImage(frame.width, frame.height, BufferedImage.TYPE_INT_RGB)
        val row = IntArray(frame.width)
        val rgba = frame.rgba
        for (y in 0 until frame.height) {
            var i = y * frame.width * CapturedFrame.BYTES_PER_PIXEL
            for (x in 0 until frame.width) {
                row[x] = ((rgba[i].toInt() and 0xFF) shl 16) or ((rgba[i + 1].toInt() and 0xFF) shl 8) or (rgba[i + 2].toInt() and 0xFF)
                i += CapturedFrame.BYTES_PER_PIXEL
            }
            out.setRGB(0, y, frame.width, 1, row, 0, frame.width)
        }
        return out
    }

    fun frame(image: BufferedImage): CapturedFrame {
        val w = image.width
        val rgba = ByteArray(w * image.height * CapturedFrame.BYTES_PER_PIXEL)
        val row = IntArray(w)
        var i = 0
        for (y in 0 until image.height) {
            image.getRGB(0, y, w, 1, row, 0, w)
            for (p in row) {
                rgba[i] = (p shr 16).toByte()
                rgba[i + 1] = (p shr 8).toByte()
                rgba[i + 2] = p.toByte()
                rgba[i + 3] = -1
                i += CapturedFrame.BYTES_PER_PIXEL
            }
        }
        return CapturedFrame(w, image.height, rgba)
    }

    private fun encode(image: BufferedImage): ByteArray =
        ByteArrayOutputStream().also { if (!ImageIO.write(image, "png", it)) throw IOException("no PNG writer") }.toByteArray()
}
