package com.pafoid.skate.architecture

import com.pafoid.skate.templates.createDefaultScenes
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.render.material.MaterialAsset
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

/**
 * AST-09: saved scenes reference assets relative to the project, so projects can move and be exported. These guards
 * check the default project's scenes and keep [AssetPaths.PATH_KEYS] in sync with the serializable path fields.
 */
class ProjectRelativePathsGuardTest {
    @TempDir
    lateinit var dir: File

    private fun strings(e: JsonElement, at: String = "$"): List<Pair<String, String>> = when (e) {
        is JsonObject -> e.flatMap { (k, v) -> strings(v, "$at.$k") }
        is JsonArray -> e.flatMapIndexed { i, v -> strings(v, "$at[$i]") }
        is JsonPrimitive -> if (e.isString) listOf(at to e.content) else emptyList()
    }

    @Test
    fun DefaultProjectScenes_SaveNoAbsolutePaths() {
        val root = File(dir, "Game").absoluteFile
        val assets = File(root, "Assets").also { it.mkdirs() }
        val assetsManager = mockk<AssetsManager>(relaxed = true)
        val sceneManager = mockk<SceneManager>(relaxed = true)
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns assetsManager
            every { it.sceneManager } returns sceneManager
            every { it.logger } returns LoggerService()
        }
        // Loaders keep the requested path, like the real ones, so every reference reaches the saved JSON.
        every { assetsManager.loadModel(any<String>()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { assetsManager.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        every { assetsManager.getBundledTexture(any()) } answers { Texture(filePath = firstArg()) }
        every { assetsManager.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { sceneManager.createNewScene(any(), any()) } answers { Scene(firstArg()) }

        val generator = PrefabsGenerator(engine).apply { projectAssetsDir = assets.absolutePath + File.separator }
        val serializer = Serializer(AssetPaths().apply { projectRoot = root })
        val scenes = generator.createDefaultScenes(serializer, File(root, "Scenes").also { it.mkdirs() })

        val absolute = scenes.flatMap { scene ->
            strings(Json.parseToJsonElement(serializer.encodeFile(FileKind.SCENE, scene)), scene.name)
                .filter { (_, value) -> AssetPaths.isAbsolute(value) }
        }
        assertTrue(scenes.isNotEmpty())
        assertTrue(absolute.isEmpty(), "absolute paths in saved default scenes:\n" + absolute.joinToString("\n") { "${it.first} = ${it.second}" })

        val skmats = root.walkTopDown().filter { it.extension == MaterialAsset.EXTENSION }.toList()
        val skmatAbsolute = skmats.flatMap { f -> MaterialAsset.load(f).textures.values.filter(AssetPaths::isAbsolute) }
        assertTrue(skmatAbsolute.isEmpty(), "absolute texture paths in .skmat: $skmatAbsolute")
    }

    @Test
    fun PathKeys_CoverEverySerializableAssetPathField() {
        val sourceRoot = Paths.get(System.getProperty("user.dir"), "src/main/kotlin/com/pafoid/skate")
        val scanned = listOf("engine/ecs", "engine/assets/data", "engine/ui", "engine/render/material", "engine/project/Project.kt")
        val found = scanned.flatMap { rel ->
            Files.walk(sourceRoot.resolve(rel)).use { s -> s.filter { it.isRegularFile() && it.toString().endsWith(".kt") }.toList() }
        }.map { it to it.readText() }.filter { (_, text) -> text.contains("@Serializable") }.flatMap { (file, text) ->
            pathFields(text).map { it to sourceRoot.relativize(file).invariantSeparatorsPathString }
        }
        val missing = found.filter { (name, _) -> name !in AssetPaths.PATH_KEYS }
        assertTrue(found.isNotEmpty())
        assertTrue(missing.isEmpty(), "serialized path fields not in AssetPaths.PATH_KEYS (add them, or make them @Transient): $missing")
    }

    @Test
    fun PathFieldDetection_MatchesWholeWords_AndSkipsAssetRefGuids() {
        val source = """
            @Serializable
            data class AiComponent(
                var profile: String = "",
                var profileName: String? = null,
                var filed: Boolean = false,
                @field:AssetRef(AssetFolder.DATA, endsWith = ".aiprofile") var tuningAsset: String = "",
                @field:AssetRef(AssetFolder.MODELS)
                var meshFile: String? = null,
                var soundFilePath: String = "",
                var iconPath: String? = null,
                var exportFolder: String = "",
                var splashClips: List<String> = emptyList(),
                var sourceFiles: MutableList<String> = mutableListOf(),
                var path: String = "",
                @Transient var cachePath: String = "",
                private var scratchPath: String = "",
                // var oldPath: String = "",
            )
        """

        assertEquals(listOf("soundFilePath", "iconPath", "exportFolder", "splashClips", "sourceFiles", "path"), pathFields(source))
    }

    companion object {
        private val STRING_FIELD = Regex("""(?:var|val)\s+(\w+)\s*:\s*(?:String\??|(?:Mutable)?List<String>)""")

        /** Whole camel-case words that make a saved String field a path: `profile` or `filed` are not one. */
        private val PATH_WORDS = setOf("path", "paths", "file", "files", "folder", "folders", "clips")

        private val ASSET_REF = Regex("""@(?:field:)?AssetRef\b""")

        /** The words of a camel-case name, lower case: `soundFilePath` is sound, file, path. */
        private fun words(name: String) = name.split(Regex("""(?<=[a-z0-9])(?=[A-Z])|_""")).map { it.lowercase() }

        /**
         * Saved String fields of [source] whose name holds a path word, except `@Transient` and private ones and
         * `@AssetRef` fields (an asset GUID, or a path the inspector resolves: QA-33). An annotation on the line above
         * the field counts.
         */
        fun pathFields(source: String): List<String> {
            val lines = source.lines()
            return lines.indices.mapNotNull { i ->
                val line = lines[i]
                val trimmed = line.trimStart()
                if (trimmed.startsWith("//") || trimmed.startsWith("*") || line.contains("@Transient") || line.contains("private ")) return@mapNotNull null
                val name = STRING_FIELD.find(line)?.groupValues?.get(1) ?: return@mapNotNull null
                val annotationAbove = lines.getOrNull(i - 1)?.trim()?.takeIf { it.startsWith("@") && !STRING_FIELD.containsMatchIn(it) }.orEmpty()
                if (ASSET_REF.containsMatchIn(line) || ASSET_REF.containsMatchIn(annotationAbove)) return@mapNotNull null
                name.takeIf { words(it).any(PATH_WORDS::contains) }
            }
        }
    }
}
