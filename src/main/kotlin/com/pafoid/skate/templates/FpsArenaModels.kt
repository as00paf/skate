package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.project.AssetFolder
import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt

internal object FpsArenaModels {
    const val CRATE = "BreakableCrate.obj"
    const val BARREL = "ExplosiveBarrel.obj"
    const val CRATE_TEXTURE = "breakable_crate.png"
    const val BARREL_RADIUS = 0.32f
    const val BARREL_HEIGHT = 0.92f

    private const val TEXTURE_SIZE = 256
    private const val PLANK = 43
    private const val FRAME = 30
    private const val BARREL_SIDES = 20

    private val RED = Vector3f(0.72f, 0.09f, 0.06f)
    private val WARNING = Vector3f(0.95f, 0.72f, 0.1f)

    private val DRAWN: Map<String, () -> ObjMesh> =
        mapOf(CRATE to ::crate, BARREL to ::barrel)

    val PATHS: List<String> =
        DRAWN.keys.map { "Assets/${AssetFolder.MODELS.dirName}/$it" } +
            "Assets/${AssetFolder.TEXTURES.dirName}/$CRATE_TEXTURE"

    fun write(assetsDir: File) {
        val models = File(assetsDir, AssetFolder.MODELS.dirName).also { it.mkdirs() }
        DRAWN.forEach { (name, draw) -> draw().write(File(models, name)) }
        val textures = File(assetsDir, AssetFolder.TEXTURES.dirName).also { it.mkdirs() }
        ImageIO.write(crateTexture(), "png", File(textures, CRATE_TEXTURE))
    }

    private fun crate() = ObjMesh(textureOrigin = Vector3f(1f)).apply {
        box(Vector3f(-1f), Vector3f(1f), Vector3f(1f))
    }

    private fun barrel() = ObjMesh().apply {
        val half = BARREL_HEIGHT / 2f
        val body = BARREL_RADIUS * 0.94f
        val rings = listOf(
            LatheRing(0f, -half, RED), LatheRing(BARREL_RADIUS, -half, RED),
            LatheRing(BARREL_RADIUS, -half + 0.04f, RED), LatheRing(body, -half + 0.06f, RED),
            LatheRing(body, -0.13f, RED), LatheRing(BARREL_RADIUS, -0.11f, WARNING),
            LatheRing(BARREL_RADIUS, 0.11f, WARNING), LatheRing(body, 0.13f, RED),
            LatheRing(body, half - 0.06f, RED), LatheRing(BARREL_RADIUS, half - 0.04f, RED),
            LatheRing(BARREL_RADIUS, half, RED),
        )
        lathe(rings, BARREL_SIDES)
    }

    private fun crateTexture() = BufferedImage(TEXTURE_SIZE, TEXTURE_SIZE, BufferedImage.TYPE_INT_RGB).apply {
        for (y in 0 until TEXTURE_SIZE) for (x in 0 until TEXTURE_SIZE) setRGB(x, y, crateColor(x, y))
    }

    private fun crateColor(x: Int, y: Int): Int {
        val edge = TEXTURE_SIZE - 1
        val side = minOf(x, edge - x)
        val end = minOf(y, edge - y)
        val brace = abs(x - y)
        val framed = side < FRAME || end < FRAME || brace < FRAME / 2
        val upright = framed && side < FRAME
        val along = if (upright) y else x
        val across = if (upright) x else y
        val grain = ValueNoise.fractal(along / 256f, across / 32f, 8, if (framed) 7 else 3, 3)
        val board = if (framed) 1.12f else 0.8f + 0.12f * ValueNoise.hash(y / PLANK, 0, 5)
        val gap = when {
            framed -> side == FRAME - 1 || end == FRAME - 1 || brace == FRAME / 2 - 1
            else -> y % PLANK < 2
        }
        val light = board * (0.75f + 0.4f * grain) * if (gap) 0.45f else 1f
        fun byte(v: Float) = (v * light * 255f).roundToInt().coerceIn(0, 255)
        return (byte(0.72f) shl 16) or (byte(0.5f) shl 8) or byte(0.28f)
    }
}
