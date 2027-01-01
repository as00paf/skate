package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.templates.ObjMesh.Companion.TEXTURE_METRES
import com.pafoid.skate.templates.warehouse.WarehouseTextures
import org.joml.Vector3f
import org.joml.Vector3fc
import org.joml.Vector4f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

private const val FLOOR_TEXTURE = "arena_tiles.png"
private const val SHEET_TEXTURE = "arena_sheet.png"
private const val SHEET_NORMAL = "arena_sheet_normal.png"
private const val BRICK_TEXTURE = "arena_brick.png"
private const val BRICK_NORMAL = "arena_brick_normal.png"

private const val CONCRETE_TILE = 4f
private const val CENTIMETRES = 200f

private val BARE: Vector3fc = Vector3f(1f)
private val SKIRTING: Vector3fc = linear(0.62f, 0.65f, 0.7f)
private val OCHRE: Vector3fc = linear(0.95f, 0.7f, 0.28f)

internal class PaintBand(val height: Float, val color: Vector3fc)

internal class Finish(val surface: String, val roughness: Float, val metallic: Float = 0f)

internal enum class FpsArenaLook(
    private val texture: String,
    private val normal: String? = null,
    private val tint: Vector4f = Vector4f(1f),
    private val finish: Finish = Finish(SurfaceTypes.CONCRETE.id, roughness = 0.8f),
    private val tileMetres: Float = TEXTURE_METRES,
    private val bands: List<PaintBand> = emptyList(),
) {
    FLOOR(FLOOR_TEXTURE, tint = Vector4f(0.6f, 0.6f, 0.63f, 1f)),
    WALL(
        EngineDefaults.Textures.CONCRETE_SIMPLE, tileMetres = CONCRETE_TILE,
        bands = listOf(PaintBand(1.2f, SKIRTING), PaintBand(0.12f, OCHRE)),
    ),
    PLAIN(EngineDefaults.Textures.CONCRETE_SIMPLE, tileMetres = CONCRETE_TILE),
    COVER(
        EngineDefaults.Textures.CONCRETE_SIMPLE, tint = Vector4f(0.85f, 0.87f, 0.92f, 1f), tileMetres = CONCRETE_TILE,
    ),
    PLATFORM(
        SHEET_TEXTURE, SHEET_NORMAL, tint = Vector4f(0.3f, 0.48f, 0.4f, 1f),
        finish = Finish(SurfaceTypes.METAL.id, roughness = 0.55f),
    ),
    RAMP(EngineDefaults.Textures.METAL, finish = Finish(SurfaceTypes.METAL.id, roughness = 0.5f, metallic = 0.3f)),
    BRICK(BRICK_TEXTURE, BRICK_NORMAL, finish = Finish(SurfaceTypes.BRICK.id, roughness = 0.9f), tileMetres = 1.5f),
    LINE(EngineDefaults.Textures.CONCRETE_SIMPLE, tint = Vector4f(1f, 0.85f, 0.15f, 1f)),
    ;

    fun model(half: Vector3f): String {
        val size = (0..2).joinToString("x") { "${(half[it] * CENTIMETRES).roundToInt()}" }
        return "Arena_${name.lowercase()}_$size.obj"
    }

    fun mesh(half: Vector3f) = ObjMesh(scale = half, textureOrigin = half).apply {
        var low = -half.y
        bands.forEach { band ->
            layer(half, low, low + band.height, band.color)
            low += band.height
        }
        layer(half, low, half.y, BARE)
    }

    private fun ObjMesh.layer(half: Vector3f, low: Float, high: Float, color: Vector3fc) =
        box(Vector3f(-half.x, low, -half.z), Vector3f(half.x, high, half.z), color)

    fun material(assetsPrefix: String) = Material(
        baseColorTexture = Texture(filePath = path(assetsPrefix, texture)),
        normalMap = normal?.let { Texture(filePath = path(assetsPrefix, it)) },
        baseColor = Vector4f(tint), roughnessFactor = finish.roughness, metallicFactor = finish.metallic,
        surface = finish.surface,
    )

    fun render(assetsPrefix: String, half: Vector3f) = RenderComponent(
        `3dModel`("$assetsPrefix${AssetFolder.MODELS.dirName}/${model(half)}"), material(assetsPrefix),
        textureScale = TEXTURE_METRES / tileMetres,
    )

    private fun path(assetsPrefix: String, file: String) =
        if (file in DRAWN) "$assetsPrefix${AssetFolder.TEXTURES.dirName}/$file" else file

    companion object {
        private const val BRICK_WIDTH = 64
        private const val COURSE = 32
        private const val BRICK_JOINT = 3f
        private val MORTAR = Vector3f(0.62f, 0.6f, 0.56f)

        private val DRAWN: Map<String, () -> BufferedImage> = mapOf(
            FLOOR_TEXTURE to MarbleRunTextures::stone,
            SHEET_TEXTURE to WarehouseTextures::sheet, SHEET_NORMAL to WarehouseTextures::sheetNormal,
            BRICK_TEXTURE to ::brick, BRICK_NORMAL to ::brickNormal,
        )

        private val shapes: Set<Pair<FpsArenaLook, Vector3f>>
            get() = (FpsArenaTemplate.ARENA + FpsRange.BOXES).map { it.look to it.half }.toSet() +
                (BRICK to FpsRange.PANEL_HALF)

        val PATHS: List<String>
            get() = shapes.map { (look, half) -> "Assets/${AssetFolder.MODELS.dirName}/${look.model(half)}" } +
                DRAWN.keys.map { "Assets/${AssetFolder.TEXTURES.dirName}/$it" }

        fun write(assetsDir: File) {
            val models = File(assetsDir, AssetFolder.MODELS.dirName)
            shapes.forEach { (look, half) -> look.mesh(half).write(File(models, look.model(half))) }
            val textures = File(assetsDir, AssetFolder.TEXTURES.dirName).also { it.mkdirs() }
            DRAWN.forEach { (name, draw) -> ImageIO.write(draw(), "png", File(textures, name)) }
        }

        private fun shifted(x: Int, y: Int) = x + if (y / COURSE % 2 == 1) BRICK_WIDTH / 2 else 0

        private fun face(x: Int, y: Int): Float {
            val along = shifted(x, y) % BRICK_WIDTH
            val up = y % COURSE
            val edge = minOf(minOf(along, BRICK_WIDTH - 1 - along), minOf(up, COURSE - 1 - up))
            return ((edge - 1f) / BRICK_JOINT).coerceIn(0f, 1f)
        }

        private fun brick() = MarbleRunTextures.square { x, y ->
            val column = shifted(x, y) / BRICK_WIDTH % (MarbleRunTextures.STONE_SIZE / BRICK_WIDTH)
            val fired = 0.72f + 0.4f * ValueNoise.hash(column, y / COURSE, 13)
            val rough = 0.8f + 0.4f * MarbleRunTextures.grain(x, y)
            Vector3f(MORTAR).lerp(Vector3f(0.66f, 0.33f, 0.24f).mul(fired), face(x, y)).mul(rough)
        }

        private fun brickNormal() = MarbleRunTextures.normals { x, y ->
            0.8f * face(x, y) + 0.5f * MarbleRunTextures.grain(x, y)
        }
    }
}
