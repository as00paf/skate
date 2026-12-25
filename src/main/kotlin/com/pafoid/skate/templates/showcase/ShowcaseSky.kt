package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import org.joml.Vector3f
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

object ShowcaseSky {

    private const val FILE = "Textures/ShowcaseSky.png"
    private const val WIDTH = 1024
    private const val HEIGHT = 512
    private const val RGB_MAX = 255f
    private const val DITHER_SEED = 59
    private val ZENITH = Vector3f(0.03f, 0.24f, 0.6f)
    private val HORIZON = Vector3f(0.42f, 0.66f, 0.9f)
    private val GROUND = Vector3f(0.3f, 0.36f, 0.42f)

    fun texture(assets: String): Texture {
        if (assets.isBlank()) return Texture(filePath = EngineDefaults.Textures.SKY_HDRI)
        val file = File(assets, FILE)
        if (File(assets).isDirectory) {
            file.parentFile.mkdirs()
            ImageIO.write(clearSky(), "png", file)
        }
        return Texture(filePath = file.path)
    }

    private fun clearSky() = BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB).apply {
        val horizonRow = HEIGHT / 2
        val random = Random(DITHER_SEED)
        for (y in 0 until HEIGHT) {
            val fromHorizon = abs(y - horizonRow) / horizonRow.toFloat()
            val color = Vector3f(HORIZON).lerp(if (y < horizonRow) ZENITH else GROUND, sqrt(fromHorizon))
            for (x in 0 until WIDTH) setRGB(x, y, dithered(color, random))
        }
    }

    private fun dithered(color: Vector3f, random: Random): Int {
        fun level(channel: Float) = (channel * RGB_MAX + random.nextFloat()).toInt().coerceAtMost(RGB_MAX.toInt())
        return Color(level(color.x), level(color.y), level(color.z)).rgb
    }
}
