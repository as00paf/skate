package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.templates.ObjMesh.Companion.TEXTURE_METRES
import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

internal object FpsArenaModels {
    const val CRATE = "BreakableCrate.obj"
    const val BARREL = "ExplosiveBarrel.obj"
    const val CRATE_TEXTURE = "breakable_crate.png"
    const val BARREL_TEXTURE = "explosive_barrel.png"
    const val TARGET_TEXTURE = "range_target.png"
    const val BARREL_RADIUS = 0.32f
    const val BARREL_HEIGHT = 0.92f

    private const val TEXTURE_SIZE = 256
    private const val PLANK = 43
    private const val FRAME = 30
    private const val BARREL_SIDES = 20

    private const val BARREL_BAND = 0.12f
    private const val RED = 0xDC5344
    private const val PAPER = 0xF2EEE2
    private const val TARGET_RINGS = 5
    private const val WARNING = 0xF9DC59
    private val WHITE = Vector3f(1f)

    val CRATE_PATHS: List<String> = listOf(
        "Assets/${AssetFolder.MODELS.dirName}/$CRATE", "Assets/${AssetFolder.TEXTURES.dirName}/$CRATE_TEXTURE",
    )

    val PATHS: List<String> = CRATE_PATHS + "Assets/${AssetFolder.MODELS.dirName}/$BARREL" +
        listOf(BARREL_TEXTURE, TARGET_TEXTURE).map { "Assets/${AssetFolder.TEXTURES.dirName}/$it" }

    fun write(assetsDir: File) {
        val models = File(assetsDir, AssetFolder.MODELS.dirName).also { it.mkdirs() }
        barrel().write(File(models, BARREL))
        writeCrate(assetsDir)
        val textures = File(assetsDir, AssetFolder.TEXTURES.dirName)
        ImageIO.write(barrelTexture(), "png", File(textures, BARREL_TEXTURE))
        ImageIO.write(targetTexture(), "png", File(textures, TARGET_TEXTURE))
    }

    fun writeCrate(assetsDir: File) {
        crate().write(File(assetsDir, "${AssetFolder.MODELS.dirName}/$CRATE"))
        val texture = File(assetsDir, "${AssetFolder.TEXTURES.dirName}/$CRATE_TEXTURE").also { it.parentFile.mkdirs() }
        ImageIO.write(crateTexture(), "png", texture)
    }

    fun crateLook(assetsPrefix: String): RenderComponent {
        val texture = Texture(filePath = "$assetsPrefix${AssetFolder.TEXTURES.dirName}/$CRATE_TEXTURE")
        val wood = Material(baseColorTexture = texture, roughnessFactor = 0.85f, surface = SurfaceTypes.WOOD.id)
        return RenderComponent(`3dModel`("$assetsPrefix${AssetFolder.MODELS.dirName}/$CRATE"), wood)
    }

    private fun crate() = ObjMesh(textureOrigin = Vector3f(1f)).apply {
        box(Vector3f(-1f), Vector3f(1f), Vector3f(1f))
    }

    private fun barrel() = ObjMesh(textureOrigin = Vector3f(0f, 0f, TEXTURE_METRES / 2f)).apply {
        val half = BARREL_HEIGHT / 2f
        val body = BARREL_RADIUS * 0.94f
        val profile = listOf(
            0f to -half, BARREL_RADIUS to -half, BARREL_RADIUS to -half + 0.04f, body to -half + 0.06f,
            body to -0.13f, BARREL_RADIUS to -0.11f, BARREL_RADIUS to 0.11f, body to 0.13f,
            body to half - 0.06f, BARREL_RADIUS to half - 0.04f, BARREL_RADIUS to half,
        )
        lathe(profile.map { (radius, y) -> LatheRing(radius, y, WHITE) }, BARREL_SIDES)
    }

    private fun barrelTexture() = BufferedImage(TEXTURE_SIZE, TEXTURE_SIZE, BufferedImage.TYPE_INT_RGB).apply {
        for (y in 0 until TEXTURE_SIZE) {
            val height = minOf(y + 0.5f, TEXTURE_SIZE - y - 0.5f) / TEXTURE_SIZE * TEXTURE_METRES
            val color = if (height < BARREL_BAND) WARNING else RED
            for (x in 0 until TEXTURE_SIZE) setRGB(x, y, color)
        }
    }

    private fun targetTexture() = BufferedImage(TEXTURE_SIZE, TEXTURE_SIZE, BufferedImage.TYPE_INT_RGB).apply {
        val center = TEXTURE_SIZE / 2f
        for (y in 0 until TEXTURE_SIZE) for (x in 0 until TEXTURE_SIZE) {
            val ring = (hypot(x + 0.5f - center, y + 0.5f - center) / (center / TARGET_RINGS)).toInt()
            setRGB(x, y, if (ring < TARGET_RINGS && ring % 2 == 0) RED else PAPER)
        }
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
