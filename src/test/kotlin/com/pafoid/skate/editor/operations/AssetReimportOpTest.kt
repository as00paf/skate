package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.loaders.CachedModelReader
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.templates.EmptyTemplate
import io.mockk.mockk
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory

class AssetReimportOpTest {
    private val dir = createTempDirectory("skate-reimport").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }
    private val root: File = run {
        val args = buildJsonObject {
            put("name", "Demo")
            put("folder", dir.absolutePath)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        }
        when (val created = ProjectLifecycleOps.create.invoke(session, args)) {
            is OpResult.Ok -> File(created.data.jsonObject.getValue("projectFile").jsonPrimitive.content).parentFile
            is OpResult.Failed -> error(created.message)
        }
    }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun asset(path: String) = File(root, path).also { it.parentFile.mkdirs() }

    private fun reimport(path: String): OpResult =
        ImportCacheOps.reimport.invoke(session, buildJsonObject { put("path", path) })

    private fun result(path: String): Pair<String, String> {
        val result = reimport(path)
        assertTrue(result is OpResult.Ok, "$path: $result")
        val data = (result as OpResult.Ok).data as JsonObject
        return data.getValue("kind").jsonPrimitive.content to data.getValue("cacheEntryDeleted").jsonPrimitive.content
    }

    @Test
    fun Reimport_DeletesTheEntriesExportCooked_AndOnlyThose() {
        val image = asset("Assets/Textures/grid.png")
        ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB), "png", image)
        val font = File("assets/Fonts/VictorMono-Regular.ttf").copyTo(asset("Assets/Fonts/mono.ttf"))
        val model = File("assets/Models/Foliage/tree_pine_lod0.glb").copyTo(asset("Assets/Models/tree.glb"))
        val registry = AssetRegistry(root)
        listOf(image, font, model).forEach { registry.register(it) }
        val game = Project(
            name = "Demo",
            projectPath = File(root, "Demo.skateproject").absolutePath,
            defaultScene = "",
            scenesPath = emptyList(),
        )
        AssetsPacker.forgetCookedTextures()
        val packer = AssetsPacker(mockk(relaxed = true), File(dir, "no-strings"))
        assertTrue(packer.pack(game, onlyReferenced = false))

        val assets = mapOf("texture" to image, "font" to font, "model" to model)
        for ((kind, file) in assets) {
            val path = file.relativeTo(root).invariantSeparatorsPath
            assertEquals(kind to "true", result(path), "the entry export wrote for $path")
            assertEquals(kind to "false", result(path), "nothing left for $path")
        }
    }

    @Test
    fun Reimport_OfAModel_CooksItAgainOnTheNextRead() {
        val model = File("assets/Models/Foliage/tree_pine_lod0.glb").copyTo(asset("Assets/Models/tree.glb"))
        val cache = ImportCache.shared(root)
        val reader = CachedModelReader(cacheFor = { cache })
        reader.read(model.path)
        reader.read(model.path)
        assertEquals(1, cache.misses)

        assertEquals("model" to "true", result("Assets/Models/tree.glb"))
        reader.read(model.path)

        assertEquals(2, cache.misses)
    }

    @Test
    fun Reimport_RefusesOtherFilesAndMissingOnes() {
        asset("Assets/Data/notes.txt").writeText("x")
        assertTrue("not a model, texture or font" in (reimport("Assets/Data/notes.txt") as OpResult.Failed).message)
        assertTrue("not found" in (reimport("Assets/Models/none.glb") as OpResult.Failed).message)
        assertTrue("outside the project" in (reimport("../elsewhere.png") as OpResult.Failed).message)
    }
}
