package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerLicense
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import org.joml.Vector3f
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt

internal object FpsArenaModels {
    const val PISTOL = "Pistol.glb"
    const val RIFLE = "Rifle.glb"
    const val SHOTGUN = "Shotgun.obj"
    const val LAUNCHER = "Launcher.obj"
    const val CRATE = "BreakableCrate.obj"
    const val BARREL = "ExplosiveBarrel.obj"
    const val CRATE_TEXTURE = "breakable_crate.png"
    const val BARREL_RADIUS = 0.32f
    const val BARREL_HEIGHT = 0.92f

    private const val RESOURCES = "/templates/fps/models"
    private const val TEXTURE_SIZE = 256
    private const val PLANK = 43
    private const val FRAME = 30
    private const val BARREL_SIDES = 20

    private val STEEL = Vector3f(0.16f, 0.17f, 0.19f)
    private val DARK = Vector3f(0.07f, 0.07f, 0.08f)
    private val WALNUT = Vector3f(0.33f, 0.18f, 0.09f)
    private val OLIVE = Vector3f(0.2f, 0.27f, 0.14f)
    private val RED = Vector3f(0.72f, 0.09f, 0.06f)
    private val WARNING = Vector3f(0.95f, 0.72f, 0.1f)

    private val DRAWN: Map<String, () -> ObjMesh> =
        mapOf(SHOTGUN to ::shotgun, LAUNCHER to ::launcher, CRATE to ::crate, BARREL to ::barrel)

    private class Credit(val file: String, val slug: String, val title: String)

    private val CREDITS = listOf(
        Credit(PISTOL, "service_pistol", "Service Pistol"),
        Credit(RIFLE, "bolt_action_rifle_7_62", "Bolt Action Rifle 7.62"),
    )

    val PATHS: List<String> =
        (CREDITS.map { it.file } + DRAWN.keys).map { "Assets/${AssetFolder.MODELS.dirName}/$it" } +
            "Assets/${AssetFolder.TEXTURES.dirName}/$CRATE_TEXTURE"

    fun write(projectDir: File, assetsDir: File) {
        val models = File(assetsDir, AssetFolder.MODELS.dirName).also { it.mkdirs() }
        DRAWN.forEach { (name, draw) -> draw().write(File(models, name)) }
        val textures = File(assetsDir, AssetFolder.TEXTURES.dirName).also { it.mkdirs() }
        ImageIO.write(crateTexture(), "png", File(textures, CRATE_TEXTURE))
        val ledger = CREDITS.fold(AttributionLedger.load(projectDir)) { ledger, credit ->
            ledger.upsert(entry(credit, download(credit.file, models)))
        }
        AttributionLedger.save(projectDir, ledger)
    }

    private fun download(name: String, models: File): AssetId {
        val source = checkNotNull(javaClass.getResourceAsStream("$RESOURCES/$name")) { "Missing $RESOURCES/$name" }
        val file = File(models, name)
        source.use { input -> file.outputStream().use(input::copyTo) }
        AssetMeta.read(file)?.let { return it.guid }
        val id = AssetId.generate()
        AssetMeta.write(file, AssetMeta(guid = id, importer = AssetMeta.importerFor(file)))
        return id
    }

    private fun entry(credit: Credit, id: AssetId) = LedgerEntry(
        assetIds = listOf(id.value),
        provider = "polyhaven",
        sourceId = credit.slug,
        variant = "gltf-1k",
        title = credit.title,
        sourceUrl = "https://polyhaven.com/a/${credit.slug}",
        authors = listOf(LedgerAuthor("Mateusz Sadek")),
        license = LedgerLicense("CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
        modifications = listOf("One gun kept from the set, merged into one mesh, textures reduced to 512 px"),
        retrievedAt = "2026-12-23T00:00:00Z",
        folders = listOf("Assets/${AssetFolder.MODELS.dirName}/${credit.file}"),
    )

    private fun ObjMesh.part(
        x: Float, y: ClosedFloatingPointRange<Float>, z: ClosedFloatingPointRange<Float>, color: Vector3f,
    ) =
        box(Vector3f(-x, y.start, z.start), Vector3f(x, y.endInclusive, z.endInclusive), color)

    private fun shotgun() = ObjMesh().apply {
        part(0.014f, 0.03f..0.058f, 0.05f..0.62f, STEEL)
        part(0.012f, 0f..0.026f, 0.05f..0.54f, DARK)
        part(0.022f, -0.012f..0.03f, 0.2f..0.38f, WALNUT)
        part(0.02f, -0.02f..0.06f, -0.16f..0.05f, STEEL)
        part(0.017f, -0.1f..-0.02f, -0.16f..-0.11f, WALNUT)
        part(0.018f, -0.07f..0.03f, -0.42f..-0.16f, WALNUT)
        part(0.003f, 0.058f..0.068f, 0.6f..0.612f, WARNING)
    }

    private fun launcher() = ObjMesh().apply {
        part(0.04f, -0.01f..0.07f, 0.02f..0.4f, OLIVE)
        part(0.03f, 0f..0.06f, 0.4f..0.41f, DARK)
        part(0.055f, -0.035f..0.085f, -0.12f..0.02f, STEEL)
        part(0.018f, -0.12f..-0.035f, -0.1f..-0.05f, DARK)
        part(0.018f, -0.11f..-0.01f, 0.2f..0.24f, DARK)
        part(0.022f, -0.04f..0.05f, -0.4f..-0.12f, DARK)
        part(0.004f, 0.07f..0.1f, 0.34f..0.35f, WARNING)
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
