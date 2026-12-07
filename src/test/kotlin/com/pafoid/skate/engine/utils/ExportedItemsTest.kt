package com.pafoid.skate.engine.utils

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.pack.PackManifest
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

/**
 * AST-42: a scene that equips items packs the bundled item files and the engine models they name, plus the project's
 * own `Assets/Items/` files and their models; the exported game loads every item and its model from the pack alone.
 */
class ExportedItemsTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")

    private fun saveProject(equip: Boolean = true): Project {
        File(project, "Assets/Models").mkdirs()
        File("assets/Models/cube.obj").copyTo(File(project, "Assets/Models/crown.obj"))
        File(project, "Assets/Items/crown.item.json").apply { parentFile.mkdirs() }.writeText(
            """{ "id": "game.crown", "equip": { "slot": "HEAD", "model": "Assets/Models/crown.obj" } }""",
        )
        val wearer = GameObject("Skater")
        if (equip) wearer.addComponent(EquipmentComponent(linkedMapOf("HEAD" to ItemStack("skate.hat", 1), "EYES" to ItemStack("skate.glasses", 1))))
        val scene = Scene("Main").apply { addChild(wearer) }
        val sceneFile = File(project, "Scenes/Main.scene").also { it.parentFile.mkdirs() }
        sceneFile.writeText(Serializer(AssetPaths().apply { projectRoot = project.absoluteFile }).encodeFile(FileKind.SCENE, scene))
        val file = File(project, "Game.skateproject").also { it.writeText("{}") }
        return Project(name = "Game", projectPath = file.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
    }

    /** Exports pack-only, deletes the project and opens the pack as the exported game does. */
    private fun export(equip: Boolean = true): Pair<AssetPaths, List<String>> {
        assertTrue(ProjectExporter(mockk<LoggerService>(relaxed = true), File(dir, "no-strings")).export(saveProject(equip), ExportOptions(target = ExportTarget.PACK_ONLY)).success)
        val builds = File(project, AssetsPacker.BUILDS_DIR)
        val bin = File(builds, AssetsPacker.BIN_FILE).readBytes()
        val manifest = Serializer().json.decodeFromString(PackManifest.serializer(), File(builds, "manifest.json").readText())
        project.deleteRecursively()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        val paths = AssetPaths().apply {
            pack = resolver
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        return paths to manifest.entries.map { it.path }
    }

    @Test
    fun Export_PacksBundledItemsTheirModelsAndProjectItems() {
        val (_, packed) = export()
        val expected = EngineDefaults.Items.ALL + listOf("engine:Models/cylinder.obj", "engine:Models/cube.obj", "Assets/Items/crown.item.json", "Assets/Models/crown.obj")
        expected.forEach { assertTrue(it in packed, "$it missing from $packed") }
    }

    @Test
    fun Export_WithoutItemComponents_LeavesTheBundledItemsOut_ButKeepsProjectItems() {
        val (_, packed) = export(equip = false)
        assertTrue(EngineDefaults.Items.ALL.none { it in packed }, "no scene equips anything: $packed")
        assertTrue("Assets/Items/crown.item.json" in packed, "project items are found by folder, so always packed")
    }

    @Test
    fun ExportedGame_LoadsEveryItemAndItsModelFromThePack() {
        val (paths, _) = export()
        val packedItems = ItemSets.packedItems(paths)
        assertEquals(listOf("Assets/Items/crown.item.json"), packedItems)

        val db = ItemDatabase()
        ItemSets.register("ast42", EngineDefaults.Items.ALL)
        try {
            ItemSets.load(db, null, read = paths::readText, packed = packedItems)
        } finally {
            ItemSets.unregister("ast42")
        }
        for (id in listOf("skate.hat", "skate.glasses", "game.crown")) {
            val model = db[id]?.equip?.model
            assertNotNull(model, "$id loaded with a model")
            assertNotNull(paths.readBytes(model!!), "$id's model $model is in the pack")
        }

        val previous = RhiContext.device
        RhiContext.device = FakeRhiDevice()
        try {
            val hat = paths.localPath(db["skate.hat"]!!.equip!!.model)
            assertFalse(AssimpLoader(TextureLoader(), VAOLoader()).loadModel(hat).mesh.isEmpty(), "the hat mesh loads from the pack")
        } finally {
            RhiContext.device = previous
        }
    }
}
