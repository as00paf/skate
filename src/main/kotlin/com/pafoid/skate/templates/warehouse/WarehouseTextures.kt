package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.templates.ValueNoise
import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

internal object WarehouseTextures {
    const val SHEET = "warehouse_sheet.png"
    const val SHEET_NORMAL = "warehouse_sheet_normal.png"
    const val TARMAC = "warehouse_tarmac.png"
    const val SHADE = "warehouse_shade.png"
    const val MURAL = "warehouse_mural.png"
    const val MURAL_BURST = "warehouse_mural_burst.png"

    private const val SIZE = 512
    private const val RIBS = 16

    private val DRAWN: Map<String, () -> BufferedImage> = mapOf(
        SHEET to ::sheet, SHEET_NORMAL to ::sheetNormal, TARMAC to ::tarmac, SHADE to ::shade,
        MURAL to MuralArt::letters, MURAL_BURST to MuralArt::burst,
    )

    val files: Collection<String> get() = DRAWN.keys

    const val INDOOR_SKY_LIGHT = 0.28f

    fun write(folder: File) {
        folder.mkdirs()
        DRAWN.forEach { (name, draw) -> ImageIO.write(draw(), "png", File(folder, name)) }
    }

    private fun shade() = image(4) { _, _ -> Vector3f(INDOOR_SKY_LIGHT) }

    private fun rib(x: Int): Float {
        val wave = 0.5f + 0.5f * sin(2f * PI.toFloat() * RIBS * x / SIZE)
        return ValueNoise.smooth(((wave - 0.25f) * 2f).coerceIn(0f, 1f))
    }

    private fun grain(x: Int, y: Int, period: Int, seed: Int) =
        ValueNoise.fractal(x.toFloat() / SIZE, y.toFloat() / SIZE, period, seed, 4)

    private fun sheet() = image(SIZE) { x, y ->
        val streak = ValueNoise.fractal(x.toFloat() / SIZE, y.toFloat() / SIZE * 0.125f, 32, 5, 2)
        val dirt = 0.88f + 0.1f * grain(x, y, 4, 11) + 0.12f * (streak - 0.5f)
        val seam = if (y < 3) 0.6f else 1f
        Vector3f(1f, 0.99f, 0.97f).mul(dirt * seam * (0.72f + 0.28f * rib(x)))
    }

    private fun sheetNormal() = image(SIZE) { x, _ ->
        val slope = rib(Math.floorMod(x + 1, SIZE)) - rib(Math.floorMod(x - 1, SIZE))
        Vector3f(-slope * 3f, 0f, 1f).normalize().mul(0.5f).add(0.5f, 0.5f, 0.5f)
    }

    private fun tarmac() = image(SIZE) { x, y ->
        val stone = ValueNoise.hash(x / 2, y / 2, 3)
        val speck = if (stone > 0.93f) 0.16f else 0f
        Vector3f(1f, 1f, 1.03f).mul(0.36f + 0.05f * grain(x, y, 4, 17) + 0.05f * stone + speck)
    }

    private fun image(size: Int, color: (Int, Int) -> Vector3f) =
        BufferedImage(size, size, BufferedImage.TYPE_INT_RGB).apply {
            for (y in 0 until size) for (x in 0 until size) {
                val c = color(x, y)
                setRGB(x, y, (byte(c.x) shl 16) or (byte(c.y) shl 8) or byte(c.z))
            }
        }

    private fun byte(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)
}
