package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.providers.catalog.CatalogPackProvider
import com.pafoid.skate.editor.assetstore.convert.ConversionResult
import com.pafoid.skate.editor.assetstore.convert.UsdConverter
import com.pafoid.skate.editor.assetstore.providers.polyhaven.PolyHavenProvider
import com.pafoid.skate.editor.assetstore.providers.simready.SimReadyProvider
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.editor.events.AssetStoreEvent
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.material.MaterialSchema
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import com.pafoid.skate.engine.assets.attribution.AttributionLedger

/**
 * AST-28: each provider's import lands in the project's type folders (AST-26 §6) and still loads textured; re-import
 * overwrites in place and undo cleans up, from small real fixtures (a glTF with a `.bin` and a texture, an OBJ with
 * its `.mtl` and map, a texture set, an HDRI).
 */
class StoreTypedFoldersTest {
    @TempDir
    lateinit var tmp: File
    private lateinit var project: File
    private lateinit var registry: AssetRegistry
    private lateinit var importer: StoreImporter

    @BeforeEach
    fun setUp() {
        project = File(tmp, "project").apply { mkdirs() }
        ProjectLayout.create(project)
        registry = AssetRegistry(project)
        importer = StoreImporter(project, registry) { Instant.parse("2026-12-07T12:00:00Z") }
    }

    // --- Poly Haven ---

    @Test
    fun PolyHaven_Model_GoesToModelsWithItsLayout_AndLoadsTextured() {
        val provider = PolyHavenProvider(PolyHavenFixtures.http())
        val details = provider.details(StoreAssetRef("polyhaven", "WoodenTable_01"))
        val variant = details.variants.first { it.format == SourceFormat.GLTF }
        val staged = mapOf(
            "WoodenTable_01_1k.gltf" to gltf("WoodenTable_01.bin", "textures/WoodenTable_01_diff_1k.png"),
            "WoodenTable_01.bin" to triangleBin(),
            "textures/WoodenTable_01_diff_1k.png" to png(),
        )
        val dir = stage("polyhaven", "WoodenTable_01", variant.id, staged)
        val plan = provider.importPlan(details, variant, staged.keys.toList())

        val outcome = importer.import(StoreImportRequest(details, variant, dir, plan))

        val model = File(project, "Assets/Models/woodentable_01/WoodenTable_01_1k.gltf")
        assertEquals(File(project, "Assets/Models/woodentable_01").canonicalFile, outcome.targetDir.canonicalFile)
        assertTrue(File(project, "Assets/Models/woodentable_01/textures/WoodenTable_01_diff_1k.png").isFile)
        assertEquals(listOf("Assets/Models/woodentable_01"), ledger("polyhaven", "WoodenTable_01").folders)
        assertEquals("polyhaven", AssetMeta.read(model)!!.settings[StoreImporter.SETTING_PROVIDER])
        assertLoadsTextured(model, File(model.parentFile, "textures/WoodenTable_01_diff_1k.png"))
    }

    @Test
    fun PolyHaven_TextureSet_GoesToTexturesAndMaterials_ReimportsInPlace_AndUndoes() {
        val details = cc0Details("rock_wall_08", StoreAssetKind.TEXTURE_SET)
        val variant = StoreVariant("jpg-1k", SourceFormat.TEXTURE_SET, "1k", null)
        val maps = listOf("rock_wall_08_diff_1k.jpg", "rock_wall_08_nor_gl_1k.jpg", "rock_wall_08_arm_1k.jpg")
        val provider = PolyHavenProvider(PolyHavenFixtures.http())
        val first = importer.import(StoreImportRequest(details, variant, stage("polyhaven", "rock_wall_08", variant.id, maps.associateWith { png() }), provider.importPlan(details, variant, maps)))

        val skmat = File(project, "Assets/Materials/rock_wall_08.skmat")
        assertMaterialFindsItsMaps(skmat, "Assets/Textures/rock_wall_08/")
        assertEquals(listOf("Assets/Textures/rock_wall_08", "Assets/Materials/rock_wall_08.skmat"), ledger("polyhaven", "rock_wall_08").folders)
        val skmatId = AssetMeta.read(skmat)!!.guid
        val diff = File(project, "Assets/Textures/rock_wall_08/rock_wall_08_diff_1k.jpg")
        val diffId = AssetMeta.read(diff)!!.guid

        // Re-import without the ARM map: same files and GUIDs, the dropped map is removed.
        val fewer = maps.take(2)
        val second = importer.import(StoreImportRequest(details, variant.copy(id = "jpg-2k"), stage("polyhaven", "rock_wall_08", "jpg-2k", fewer.associateWith { png() }), provider.importPlan(details, variant, fewer)))
        assertEquals(skmatId, AssetMeta.read(skmat)!!.guid)
        assertEquals(diffId, AssetMeta.read(diff)!!.guid)
        assertFalse(File(project, "Assets/Textures/rock_wall_08/rock_wall_08_arm_1k.jpg").exists())
        assertFalse(File(project, "Assets/Materials/rock_wall_08_2.skmat").exists())

        importer.revert(second, details.summary.ref)
        assertTrue(File(project, "Assets/Textures/rock_wall_08/rock_wall_08_arm_1k.jpg").isFile)
        importer.revert(first, details.summary.ref)
        assertFalse(File(project, "Assets/Textures/rock_wall_08").exists())
        assertFalse(skmat.exists())
        assertTrue(File(project, "Assets/Textures").isDirectory && File(project, "Assets/Materials").isDirectory, "type folders stay")
        assertTrue(AttributionLedger.load(project).entries.isEmpty())
    }

    @Test
    fun SingleFile_GoesStraightIntoItsTypeFolder_ReimportsInPlace_AndUndoKeepsTheFolder() {
        val details = cc0Details("kloppenheim_06", StoreAssetKind.HDRI)
        val variant = StoreVariant("hdr-1k", SourceFormat.TEXTURE_SET, "1k", null)
        fun request(id: String, text: String) =
            StoreImportRequest(details, variant.copy(id = id), stage("polyhaven", "kloppenheim_06", id, mapOf("kloppenheim_06_1k.hdr" to text.toByteArray())),
                ImportPlan(listOf(ImportEntry("kloppenheim_06_1k.hdr", "kloppenheim_06_1k.hdr"))))
        val sky = File(project, "Assets/Textures/kloppenheim_06.hdr")
        val first = importer.import(request("hdr-1k", "v1"))
        assertTrue(sky.isFile)
        assertEquals(listOf("Assets/Textures/kloppenheim_06.hdr"), ledger("polyhaven", "kloppenheim_06").folders)
        val id = AssetMeta.read(sky)!!.guid

        val second = importer.import(request("hdr-2k", "v2"))
        assertEquals("v2", sky.readText())
        assertEquals(id, AssetMeta.read(sky)!!.guid)
        assertFalse(File(project, "Assets/Textures/kloppenheim_06_2.hdr").exists())

        importer.revert(second, details.summary.ref)
        assertEquals("v1", sky.readText())
        importer.revert(first, details.summary.ref)
        assertFalse(sky.exists())
        assertTrue(File(project, "Assets/Textures").isDirectory)
    }

    @Test
    fun AnotherItemsFiles_AreNeverShared_TheNewItemGetsASuffix() {
        File(project, "Assets/Materials/rock_wall_08.skmat").writeText("someone else's")
        val details = cc0Details("rock_wall_08", StoreAssetKind.TEXTURE_SET)
        val variant = StoreVariant("jpg-1k", SourceFormat.TEXTURE_SET, "1k", null)
        val maps = listOf("rock_wall_08_diff_1k.jpg")
        importer.import(StoreImportRequest(details, variant, stage("polyhaven", "rock_wall_08", variant.id, maps.associateWith { png() }),
            ImportPlan(maps.map { ImportEntry(it, it) }, MaterialSpec("rock_wall_08", mapOf(MaterialSchema.Companion.Tex.BASE_COLOR to maps[0])))))
        assertEquals("someone else's", File(project, "Assets/Materials/rock_wall_08.skmat").readText())
        assertMaterialFindsItsMaps(File(project, "Assets/Materials/rock_wall_08_2.skmat"), "Assets/Textures/rock_wall_08_2/")
    }

    // --- Kenney / Quaternius packs (downloaded zips) ---

    private val kenney = CatalogPackProvider.load("/assetstore/kenney.catalog.json", "assetstore.provider.kenney", "assetstore.provider.kenney.powered_by")
    private val quaternius = CatalogPackProvider.load("/assetstore/quaternius.catalog.json", "assetstore.provider.quaternius", null)

    private fun importPack(provider: CatalogPackProvider, ref: StoreAssetRef?, zip: File): StoreImportRequest {
        val events = mutableListOf<Event>()
        val service = AssetStoreService(AssetStoreRegistry(listOf(kenney, quaternius)), FakeStoreHttp(), InlineJobs, { events += it }, { project }, File(tmp, "cache"))
        service.selectProvider(provider.id)
        service.importPack(ref?.let { provider.details(it) }, zip)
        return (events.single() as AssetStoreEvent.ImportRequested).request.also { importer.import(it) }
    }

    @Test
    fun KenneyPack_GoesToOneModelsFolder_AndItsGltfLoadsTextured() {
        val zip = zip("kenney_mini-skate_1.0.zip", mapOf(
            "Models/glTF format/ramp.gltf" to gltf("ramp.bin", "Textures/colormap.png"),
            "Models/glTF format/ramp.bin" to triangleBin(),
            "Models/glTF format/Textures/colormap.png" to png(),
            "License.txt" to "CC0".toByteArray(),
        ))
        importPack(kenney, StoreAssetRef("kenney", "mini-skate"), zip)

        val model = File(project, "Assets/Models/mini-skate/ramp.gltf")
        assertTrue(model.isFile)
        assertEquals(listOf("Assets/Models/mini-skate"), ledger("kenney", "mini-skate").folders)
        assertLoadsTextured(model, File(project, "Assets/Models/mini-skate/Textures/colormap.png"))
    }

    @Test
    fun QuaterniusObjPack_GoesToModels_AndItsObjLoadsTexturedThroughTheMtl() {
        val zip = zip("Downtown City MegaKit[Standard].zip", mapOf(
            "OBJ/Car.obj" to OBJ.toByteArray(),
            "OBJ/Car.mtl" to "newmtl Paint\nmap_Kd Car.png\n".toByteArray(),
            "OBJ/Car.png" to png(),
        ))
        importPack(quaternius, null, zip)

        val model = File(project, "Assets/Models/downtowncitymegakit/Car.obj")
        assertTrue(model.isFile)
        assertTrue(File(project, "Assets/Models/downtowncitymegakit/Car.mtl").isFile)
        assertLoadsTextured(model, File(project, "Assets/Models/downtowncitymegakit/Car.png"))
    }

    // --- helpers ---

    // --- SimReady (AST-16e) ---

    @Test
    fun SimReady_ConvertedModel_GoesToModelsUnderThePackageName_AndLoadsTextured() {
        // Stands in for Blender: writes the glTF, its .bin and a texture the way skate_usd_to_gltf.py lays them out
        val converter = object : UsdConverter {
            override val id = "Blender"
            override fun isAvailable() = true
            override fun run(input: File, outDir: File, name: String, cancel: CancelToken): ConversionResult {
                val files = mapOf(
                    "$name.gltf" to gltf("$name.bin", "textures/t_barSoap_teal_d01_alb.png"),
                    "$name.bin" to triangleBin(),
                    "textures/t_barSoap_teal_d01_alb.png" to png(),
                )
                files.forEach { (path, bytes) -> File(outDir, path).apply { parentFile.mkdirs(); writeBytes(bytes) } }
                return ConversionResult.Converted("$name.gltf", files.keys.sorted(), emptyList(), "Blender 4.2.3")
            }
        }
        val provider = SimReadyProvider(SimReadyFixtures.http(), converter)
        val details = provider.details(StoreAssetRef(SimReadyProvider.ID, SimReadyFixtures.SOURCE_ID, SimReadyFixtures.SHA))
        val variant = details.variants.single()
        val usd = "simready_usd/sm_cleaning_barsoap_d01_01.usd"
        val downloaded = mapOf(usd to "#usda 1.0".toByteArray(), "simready_usd/Textures/t_barSoap_teal_d01_alb.png" to png())
        val dir = stage(SimReadyProvider.ID, SimReadyFixtures.SOURCE_ID, variant.id, downloaded)
        val prepared = provider.prepare(details, variant, dir, downloaded.keys.toList(), CancelToken())
        val plan = provider.importPlan(details, variant, prepared.staged)

        val outcome = importer.import(StoreImportRequest(details, variant, dir, plan, prepared.modifications))

        val folder = File(project, "Assets/Models/cleaning_barsoap_d01")
        assertEquals(folder.canonicalFile, outcome.targetDir.canonicalFile, "the package name, not the dataset path")
        val model = File(folder, "cleaning_barsoap_d01.gltf")
        assertTrue(File(folder, "cleaning_barsoap_d01.bin").isFile)
        assertFalse(folder.walkTopDown().any { UsdConverter.isUsd(it.name) }, "no USD in the project")
        val entry = ledger(SimReadyProvider.ID, SimReadyFixtures.SOURCE_ID)
        assertEquals(listOf("Assets/Models/cleaning_barsoap_d01"), entry.folders)
        assertEquals(listOf("converted USD -> glTF via Blender"), entry.modifications)
        assertEquals("simready", AssetMeta.read(model)!!.settings[StoreImporter.SETTING_PROVIDER])
        assertLoadsTextured(model, File(folder, "textures/t_barSoap_teal_d01_alb.png"))

        importer.revert(outcome, details.summary.ref)
        assertFalse(folder.exists())
        assertTrue(File(project, "Assets/Models").isDirectory)
    }

    private fun ledger(provider: String, sourceId: String) = AttributionLedger.load(project).find(provider, sourceId)!!

    private fun stage(provider: String, sourceId: String, variant: String, files: Map<String, ByteArray>): File {
        val dir = StorePaths.stagingDir(project, provider, sourceId, variant)
        files.forEach { (path, bytes) -> File(dir, path).apply { parentFile.mkdirs(); writeBytes(bytes) } }
        return dir
    }

    private fun zip(name: String, entries: Map<String, ByteArray>): File {
        val f = File(tmp, name)
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (path, bytes) -> z.putNextEntry(ZipEntry(path)); z.write(bytes); z.closeEntry() } }
        return f
    }

    /** Loads [model] with the engine's model loader: its base colour texture must be [texture], which exists. */
    private fun assertLoadsTextured(model: File, texture: File) {
        val decoded = mutableListOf<String>()
        val textures = mockk<TextureLoader>(relaxed = true)
        every { textures.decodeFromFile(any(), any()) } answers { decoded += firstArg<String>(); mockk(relaxed = true) }
        val loaded = AssimpLoader(textures, mockk(relaxed = true)).loadModel(model.path)
        assertTrue(loaded.mesh.isNotEmpty(), "no mesh in ${model.name}")
        assertTrue(loaded.mesh.any { it.material.baseColorTexture != null }, "no base colour texture in ${model.name}")
        val path = File(decoded.single())
        assertEquals(texture.canonicalFile, path.canonicalFile)
        assertTrue(path.isFile)
    }

    /** Every texture of the generated material is a project file under [prefix]. */
    private fun assertMaterialFindsItsMaps(skmat: File, prefix: String) {
        val textures = MaterialAsset.load(skmat).textures.values
        assertTrue(textures.isNotEmpty())
        textures.forEach {
            assertTrue(it.startsWith(prefix), it)
            assertTrue(File(project, it).isFile, it)
        }
    }

    private fun png(): ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()

    /** One triangle: three positions then three UVs, little-endian floats (60 bytes). */
    private fun triangleBin(): ByteArray {
        val buffer = ByteBuffer.allocate(60).order(ByteOrder.LITTLE_ENDIAN)
        floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f).forEach { buffer.putFloat(it) }
        return buffer.array()
    }

    private fun gltf(bin: String, image: String): ByteArray = """
        {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
         "meshes":[{"primitives":[{"attributes":{"POSITION":0,"TEXCOORD_0":1},"material":0}]}],
         "materials":[{"pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}],
         "textures":[{"source":0}],"images":[{"uri":"$image"}],
         "buffers":[{"uri":"$bin","byteLength":60}],
         "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":24}],
         "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},
                      {"bufferView":1,"componentType":5126,"count":3,"type":"VEC2"}]}
    """.trimIndent().toByteArray()

    private companion object {
        const val OBJ = "mtllib Car.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\nusemtl Paint\nf 1/1 2/2 3/3\n"
    }
}
