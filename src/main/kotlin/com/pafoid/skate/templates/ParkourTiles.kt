package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

internal object ParkourTiles {
    private val MODEL = "${AssetFolder.MODELS.dirName}/ParkourGround.obj"
    private val TEXTURE = "${AssetFolder.TEXTURES.dirName}/parkour_tiles.png"
    val PATHS = listOf("Assets/$MODEL", "Assets/$TEXTURE")

    data class Slab(val name: String, val min: Vector3f, val max: Vector3f) {
        val center: Vector3f get() = Vector3f(min).add(max).mul(0.5f)
        val half: Vector3f get() = Vector3f(max).sub(min).mul(0.5f)
    }

    fun write(assetsDir: File) {
        val mesh = ObjMesh()
        val course = ParkourTemplate.COURSE.filter { it.color == ParkourTemplate.FLOOR }.map { it.slab }
        (course + ParkourLabScene.GROUND).forEach { mesh.box(it.min, it.max, if (it.max.y < 0f) PIT else GROUND) }
        mesh.write(File(assetsDir, MODEL))
        val texture = File(assetsDir, TEXTURE)
        texture.parentFile.mkdirs()
        ImageIO.write(tiles(), "png", texture)
    }

    fun ground() = GameObject("Ground tiles (1 m)")
        .addComponent(Transform())
        .addComponent(RenderComponent(`3dModel`("Assets/$MODEL"), Material(
            baseColorTexture = Texture(filePath = "Assets/$TEXTURE"), roughnessFactor = 0.85f,
        )))

    private fun tiles() = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB).apply {
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val edge = minOf(minOf(x % TILE, y % TILE), TILE - 1 - maxOf(x % TILE, y % TILE))
            val dark = (x / TILE + y / TILE) % 2 == 1
            setRGB(x, y, if (edge < JOINT) JOINT_COLOR else if (dark) DARK_TILE else LIGHT_TILE)
        }
    }

    private const val SIZE = 512
    private const val TILE = SIZE / ObjMesh.TEXTURE_METRES.toInt()
    private const val JOINT = 3
    private const val LIGHT_TILE = 0xB4B6BA
    private const val DARK_TILE = 0xA2A5AA
    private const val JOINT_COLOR = 0x6E7278

    private val GROUND = Vector3f(1f)
    private val PIT = linear(0.6f, 0.62f, 0.68f)
}
