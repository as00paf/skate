package com.pafoid.skate.cli

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.WeaponSounds
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val SAVED_FILES = setOf("scene", "skateproject", "prefab", "skmat", "json")
private const val EXPORTS_AT_ONCE = 2

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SampleExportTest {

    private class Sample(val name: String, val build: (File) -> File)

    private val samples = listOf(
        Sample("falling-blocks") { TestProjects.sample("falling-blocks", it) },
        Sample("marble-run") { TestProjects.sample("marble-run", it) },
        Sample("parkour") { TestProjects.sample("parkour", it) },
        Sample("racing") { TestProjects.sample("racing", it) },
        Sample("fps") { TestProjects.sample("fps", it) },
        Sample("feature-showcase") { TestProjects.sample("feature-showcase", it) },
        Sample("new-project") { TestProjects.create("Blank", it) },
    )

    private val root: File = Files.createTempDirectory("skate-sample-export").toFile()

    private val built: Map<String, File> by lazy {
        samples.associate { it.name to it.build(File(root, "src-${it.name}").also(File::mkdirs)) }
    }

    @AfterAll
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun Samples_SaveNoAbsolutePaths() {
        built.forEach { (name, projectFile) ->
            val saved = projectFile.parentFile.walkTopDown().onEnter { it.name != ".skate" }
                .filter { it.extension in SAVED_FILES }.toList()
            assertTrue(saved.size >= 2, "$name: $saved")
            saved.forEach { file ->
                val absolute = strings(Serializer().json.parseToJsonElement(file.readText())).filter(AssetPaths::isAbsolute)
                assertEquals(emptyList(), absolute, "$name/${file.name} has machine paths")
            }
        }
    }

    @Test
    fun Pack_UsesTheLayoutsBuildsFolder_NotADifferentlyCasedOne() {
        withTempDir { dir ->
            val projectFile = TestProjects.create("Cased", dir)
            val bin = File(TestProjects.call(CliCommand.Pack(projectFile.path)).getValue("pack").jsonPrimitive.content)
            assertEquals(ProjectLayout.BUILDS_DIR, bin.parentFile.name)
            assertEquals(projectFile.parentFile.canonicalFile, bin.parentFile.parentFile.canonicalFile)
            val names = checkNotNull(projectFile.parentFile.list()) { "No folder ${projectFile.parent}" }.toList()
            assertTrue(ProjectLayout.BUILDS_DIR in names, names.toString())
            assertTrue(names.none { it != ProjectLayout.BUILDS_DIR && it.equals(ProjectLayout.BUILDS_DIR, ignoreCase = true) }, names.toString())
        }
    }

    @Test
    fun CliExportedSamples_LoadFromAnotherFolder() {
        withTempDir { dir ->
            val sources = built.mapValues { (name, projectFile) ->
                val copy = File(dir, "src-$name")
                projectFile.parentFile.copyRecursively(copy)
                File(copy, projectFile.name)
            }
            val pool = Executors.newFixedThreadPool(EXPORTS_AT_ONCE)
            try {
                sources.map { (name, projectFile) ->
                    val export = CliCommand.Export(projectFile.path, File(dir, "out-$name").path)
                    pool.submit<JsonObject> { TestProjects.call(export) }
                }.forEach { it.get() }
            } finally {
                pool.shutdownNow()
            }
            sources.values.forEach { it.parentFile.deleteRecursively() }

            sources.forEach { (name, projectFile) ->
                val resolver = openPack(File(dir, "out-$name/game.bin"))
                val paths = AssetPaths().apply { pack = resolver }
                val serializer = Serializer(paths)
                val project = serializer.decodeFile<Project>(FileKind.PROJECT, text(resolver, projectFile.name))
                assertTrue(project.scenesPath.isNotEmpty(), name)
                project.scenesPath.forEach { scenePath ->
                    val sceneText = text(resolver, scenePath)
                    val scene = serializer.decodeFile<Scene>(FileKind.SCENE, sceneText)
                    assertTrue(scene.children.isNotEmpty() || name == "new-project", "$name: empty $scenePath")
                    val missing = references(Serializer().json.parseToJsonElement(sceneText)).filter { paths.readBytes(it) == null && !bundled(it) }
                    assertEquals(emptyList(), missing, "$name/$scenePath references missing from the pack")
                }
                assertTrue(text(resolver, project.defaultScene).isNotEmpty(), "$name: default scene")
            }
        }
    }

    private fun bundled(path: String) =
        javaClass.classLoader.getResource(path.replace('\\', '/').trimStart('/')) != null

    private fun text(resolver: AssetsResolver, path: String): String =
        resolver.resolveBytes(path)?.toString(Charsets.UTF_8) ?: error("$path is not in the pack (${resolver.assetsAtlas.values.flatten().map { it.path }})")

    private fun openPack(bin: File): AssetsResolver {
        val bytes = bin.readBytes()
        val header = ByteBuffer.wrap(bytes, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bytes.copyOfRange(4, header).toString(Charsets.UTF_8))
        return AssetsResolver(Serializer(), LoggerService()).also { it.initialize(atlas, bytes, header) }
    }

    private fun strings(element: JsonElement): List<String> = when (element) {
        is JsonObject -> element.values.flatMap(::strings)
        is JsonArray -> element.flatMap(::strings)
        is JsonPrimitive -> if (element.isString) listOf(element.content) else emptyList()
    }

    private fun references(element: JsonElement): List<String> = when (element) {
        is JsonObject -> element.flatMap { (key, value) -> if (key in AssetPaths.PATH_KEYS) strings(value) else references(value) }
        is JsonArray -> element.flatMap(::references)
        else -> emptyList()
    }.filter { it.isNotBlank() && !WeaponSounds.isMuted(it) }.distinct()

    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("skate-sample-export").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
