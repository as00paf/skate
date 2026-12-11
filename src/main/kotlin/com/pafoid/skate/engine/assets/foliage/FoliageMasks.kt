package com.pafoid.skate.engine.assets.foliage

import com.pafoid.skate.engine.assets.decode.ImageDecoder
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.platform.memory.NativeMemory
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.imageio.ImageIO
import kotlin.math.floor

/**
 * A painted foliage density mask (REN-29 §3.3, §10): one byte per texel, 0 = no plants, 255 = full density. Texel
 * (0, 0) is the patch's −X, −Z corner; rows run along +X and go up in Z.
 */
class DensityMask(val width: Int, val height: Int, val values: ByteArray = ByteArray(width * height) { -1 }) {
    init {
        require(width > 0 && height > 0 && values.size == width * height) { "mask size disagrees with its values" }
    }

    operator fun get(x: Int, z: Int): Float = (values[z * width + x].toInt() and 0xFF) / 255f

    operator fun set(x: Int, z: Int, density: Float) {
        values[z * width + x] = (density.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()
    }

    /** Bilinear density at [u], [v] (0..1 over the patch, clamped). */
    fun sample(u: Float, v: Float): Float {
        val x = (u.coerceIn(0f, 1f) * width - 0.5f).coerceIn(0f, (width - 1).toFloat())
        val z = (v.coerceIn(0f, 1f) * height - 0.5f).coerceIn(0f, (height - 1).toFloat())
        val x0 = floor(x).toInt(); val z0 = floor(z).toInt()
        val x1 = minOf(x0 + 1, width - 1); val z1 = minOf(z0 + 1, height - 1)
        val fx = x - x0; val fz = z - z0
        val top = get(x0, z0) + (get(x1, z0) - get(x0, z0)) * fx
        val bottom = get(x0, z1) + (get(x1, z1) - get(x0, z1)) * fx
        return top + (bottom - top) * fz
    }
}

/**
 * Where a `FoliageComponent`'s density masks live (AST-65, REN-29 §10): a sidecar folder of its scene,
 * `<scene>.foliage/<entity guid>/<layer>.png`, 8-bit grey PNGs. The folder also holds the `MESH` placement cache
 * (`placement.bin`, §4.6). It is packed with its scene and gets GUIDs like other project files.
 */
object FoliageMasks {
    const val FOLDER_SUFFIX = ".foliage"
    const val PLACEMENT_CACHE = "placement.bin"

    /** The sidecar folder of the scene at [scenePath] (a project or pack path). */
    fun folder(scenePath: String): String = scenePath.replace('\\', '/') + FOLDER_SUFFIX

    fun maskPath(scenePath: String, entityGuid: String, layer: Int): String = "${folder(scenePath)}/$entityGuid/$layer.png"

    fun placementPath(scenePath: String, entityGuid: String): String = "${folder(scenePath)}/$entityGuid/$PLACEMENT_CACHE"

    /** The mask at [path] (editor file or pack entry), or null when there is none or it cannot be decoded. */
    fun read(paths: AssetPaths, path: String): DensityMask? = paths.readBytes(path)?.let(::decode)

    /** The grey levels of [png] (a colour image is read as its luminance), or null when it cannot be decoded. */
    fun decode(png: ByteArray, images: ImageDecoder = PlatformDecoders.image): DensityMask? {
        val encoded = NativeMemory.alloc(png.size)
        try {
            encoded.put(png).flip()
            val image = images.decode(encoded, channels = 1) ?: return null
            try {
                return DensityMask(image.width, image.height, ByteArray(image.width * image.height).also { image.pixels.duplicate().get(it) })
            } finally {
                images.free(image.pixels)
            }
        } finally {
            NativeMemory.free(encoded)
        }
    }

    /**
     * Writes [mask] to [file] as an 8-bit grey PNG (through a temporary file, so a reader never sees half of it).
     * Editor painting only: it still uses ImageIO.
     */
    fun write(file: File, mask: DensityMask) {
        file.parentFile?.mkdirs()
        val image = BufferedImage(mask.width, mask.height, BufferedImage.TYPE_BYTE_GRAY)
        image.raster.setDataElements(0, 0, mask.width, mask.height, mask.values)
        val temp = File(file.parentFile, file.name + ".part")
        try {
            check(ImageIO.write(image, "png", temp)) { "no PNG writer for ${file.name}" }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }
}
