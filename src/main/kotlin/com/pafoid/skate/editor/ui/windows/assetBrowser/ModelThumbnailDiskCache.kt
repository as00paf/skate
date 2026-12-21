package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.utils.Hashing
import org.lwjgl.system.MemoryUtil
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO

/**
 * Model thumbnails as PNG files in the project's cache folder (`.skate/cache/thumbnails`, git-ignored), one per model
 * version: the name hashes the path, size and modification time, so an edited model gets a new file.
 */
class ModelThumbnailDiskCache(private val dir: File) {

    fun fileFor(model: File): File {
        val stamp = "${model.absolutePath}|${model.length()}|${model.lastModified()}"
        return File(dir, Hashing.sha1(stamp) + ".png")
    }

    fun cached(model: File): File? = fileFor(model).takeIf { it.isFile && it.length() > 0 }

    /** Writes top-down RGBA8 [rgba] (width×height); false when the file could not be written. */
    fun store(model: File, rgba: ByteBuffer, width: Int, height: Int): Boolean {
        dir.mkdirs()
        val target = fileFor(model)
        val partial = File(dir, target.name + ".tmp")
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) {
            val i = (y * width + x) * 4
            val channel = { c: Int -> rgba.get(i + c).toInt() and 0xFF }
            image.setRGB(x, y, (channel(3) shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2))
        }
        val written = runCatching { ImageIO.write(image, "png", partial) }.getOrDefault(false)
        if (written && partial.renameTo(target)) return true
        partial.delete()
        return false
    }

    companion object {
        fun dirFor(projectRoot: File): File = File(ProjectLayout.ensureHiddenDir(projectRoot), "cache/thumbnails")

        /** [src] rows bottom-up (as read back) into a new top-down buffer, freed with `MemoryUtil.memFree`. */
        fun flipRows(src: ByteBuffer, width: Int, height: Int): ByteBuffer {
            val out = MemoryUtil.memAlloc(width * height * 4)
            val row = width * 4
            for (y in 0 until height) {
                for (i in 0 until row) out.put((height - 1 - y) * row + i, src.get(y * row + i))
            }
            return out
        }
    }
}
