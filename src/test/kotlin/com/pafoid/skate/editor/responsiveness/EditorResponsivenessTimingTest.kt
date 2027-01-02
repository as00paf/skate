package com.pafoid.skate.editor.responsiveness

import com.pafoid.skate.editor.commands.project.OpenSceneFileCommand
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.createDefaultScenes
import com.pafoid.skate.templates.editorEngine
import com.pafoid.skate.templates.showcase.FeatureShowcase
import com.pafoid.skate.testing.orFail
import com.sun.management.ThreadMXBean
import io.mockk.every
import io.mockk.mockk
import jdk.jfr.Recording
import jdk.jfr.consumer.RecordingFile
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.MethodOrderer
import org.junit.jupiter.api.Order
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.TestMethodOrder
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Collections

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation::class)
class EditorResponsivenessTimingTest {

    private val dir: File = kotlin.io.path.createTempDirectory("qa19-timing").toFile()
    private val serializer = Serializer()
    private val events = EventSystem()
    private val systems = SystemManager()
    private val textures: MutableSet<String> = Collections.synchronizedSet(linkedSetOf())
    private val models: MutableSet<String> = Collections.synchronizedSet(linkedSetOf())
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any<String>()) } answers { models += firstArg<String>(); `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any(), any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { textures += firstArg<String>(); Texture(filePath = firstArg()) }
        every { it.getSound(any()) } answers { SoundBuffer(firstArg()).apply { bufferId = 1 } }
    }
    private val sceneManager = SceneManager(assets, events, serializer, systems, LoggerService())
    private lateinit var projects: ProjectManager
    private lateinit var prefabs: PrefabsGenerator
    private val report = StringBuilder()

    @BeforeAll
    fun setUp() {
        NativeLibraryLoader().loadNativeLibrary()
        val engine = editorEngine(assets, sceneManager, serializer, events, LoggerService(), systems)
        prefabs = engine.prefabsGenerator
        projects = ProjectManager(engine)
    }

    @AfterAll
    fun tearDown() {
        println(report)
        runCatching { File("build/qa19-timings.txt").apply { parentFile.mkdirs() }.writeText(report.toString()) }
        runCatching { systems.destroy() }
        runCatching { dir.deleteRecursively() }
    }

    private fun record(name: String, ms: Double) {
        report.appendLine("QA-19 timing | %-48s | %9.1f ms".format(name, ms))
    }

    private inline fun <T> timed(block: () -> T): Pair<T, Double> {
        val start = System.nanoTime()
        val value = block()
        return value to (System.nanoTime() - start) / 1e6
    }

    @Test
    @Order(1)
    fun CreateProject_SplitIntoBackgroundAndMainThreadSteps() {
        repeat(CREATE_RUNS) { run ->
            val label = if (run == 0) "cold" else "warm"
            val name = "Timing$run"
            val (built, backgroundMs) = timed { onWorker { projects.buildProject(name, dir, SHOWCASE, projects.prepareProjectFolder(name, dir, SHOWCASE).getOrThrow()) } }
            assertTrue(built.isSuccess, built.exceptionOrNull()?.toString())
            record("create project: copy assets + build scenes (bg thread, $label)", backgroundMs)
            val prepared = built.getOrThrow()
            assertTrue(prepared.scenes.scenes.isNotEmpty() && prepared.scenes.failed.isEmpty(), prepared.scenes.failed.toString())

            val (_, closeMs) = timed { if (projects.hasProject()) projects.closeProject() }
            record("create project: close the open project (MAIN, $label)", closeMs)
            val (created, openMs) = timed { projects.openCreatedProject(prepared) }
            assertTrue(created.isSuccess, created.exceptionOrNull()?.toString())
            record("create project: open (MAIN, fake assets, $label)", openMs)

            val opened = sceneManager.openScenes.toList()
            assertEquals(prepared.scenes.scenes.size, opened.size)
            assertTrue(prepared.scenes.scenes.all { scene -> opened.any { it === scene } }, "the open step rebuilt the scenes on the main thread")
        }
        assertTrue(sceneManager.openScenes.any { it.name == FeatureShowcase.SCENE_NAME })
    }

    private fun <T> onWorker(block: () -> T): T {
        var result: Result<T>? = null
        val worker = Thread { result = runCatching(block) }
        worker.start()
        worker.join()
        return result.orFail().getOrThrow()
    }

    @Test
    @Order(2)
    fun PlayAndStop_SnapshotOfTheNewProjectScenes_StaysWithinItsWorkBudget() {
        val open = sceneManager.openScenes.toList()
        val capture = { open.map { ScenePlaySnapshot.capture(it, serializer) } }
        val snapshots = capture()
        val restore = { snapshots.map { it.decode(serializer) } }
        restore()
        record("play: capture ${open.size} open scenes (MAIN, best of 5)", bestMs(capture))
        record("stop: decode ${open.size} snapshots (MAIN, best of 5)", bestMs(restore))

        val texts = open.map { serializer.encodeFile(FileKind.SCENE, it) }
        val savedChars = texts.sumOf { it.length }
        val namedSidecars = sidecarsNamedIn(texts)
        assertTrue(namedSidecars.isNotEmpty(), "the open scenes name no project asset")
        val sidecarReads = fileReads { namedSidecars.forEach { it.readText() } }
        val captureHere = { open.map { ScenePlaySnapshot.capture(it, serializer, writer = Runnable::run) } }
        val captureWork = workOf(savedChars, captureHere)
        val restoreWork = workOf(savedChars, restore)
        val doubledCapture = workOf(savedChars) { repeat(2) { captureHere() } }
        val doubledRestore = workOf(savedChars) { repeat(2) { restore() } }
        report.appendLine("QA-19 work | $savedChars chars, ${namedSidecars.size} sidecars named: $sidecarReads reads")
        report.appendLine("QA-19 work | capture $captureWork, twice $doubledCapture")
        report.appendLine("QA-19 work | restore $restoreWork, twice $doubledRestore")

        assertAll(
            { assertTrue(captureWork.bytesPerChar < CAPTURE_BYTES_PER_CHAR, "Play capture: $captureWork") },
            { assertTrue(captureWork.fileReads <= sidecarReads, "over $sidecarReads reads: $captureWork") },
            { assertTrue(restoreWork.bytesPerChar < RESTORE_BYTES_PER_CHAR, "Stop restore: $restoreWork") },
            { assertEquals(0, restoreWork.fileReads, "Stop restore read files") },
            { assertTrue(doubledCapture.bytesPerChar > CAPTURE_BYTES_PER_CHAR, "doubled: $doubledCapture") },
            { assertTrue(doubledCapture.fileReads > sidecarReads, "doubled: $doubledCapture") },
            { assertTrue(doubledRestore.bytesPerChar > RESTORE_BYTES_PER_CHAR, "doubled: $doubledRestore") },
        )
    }

    private data class Work(val bytesPerChar: Double, val fileReads: Int)

    private fun bestMs(block: () -> Any?): Double = (1..WORK_RUNS).minOf { timed(block).second }

    private fun workOf(savedChars: Int, block: () -> Any?): Work =
        Work((1..WORK_RUNS).minOf { allocatedBytes(block) }.toDouble() / savedChars, fileReads(block))

    private fun allocatedBytes(block: () -> Any?): Long {
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val id = Thread.currentThread().id
        val before = threads.getThreadAllocatedBytes(id)
        block()
        return threads.getThreadAllocatedBytes(id) - before
    }

    private fun fileReads(block: () -> Any?): Int {
        val thread = Thread.currentThread().id
        val file = File(dir, "reads.jfr").toPath()
        Recording().use { recording ->
            recording.enable("jdk.FileRead").withoutThreshold().withoutStackTrace()
            recording.start()
            block()
            recording.stop()
            recording.dump(file)
        }
        return RecordingFile.readAllEvents(file)
            .filter { it.eventType.name == "jdk.FileRead" && it.thread?.javaThreadId == thread }
            .count { it.getString("path")?.endsWith(".jar") == false }
    }

    private fun sidecarsNamedIn(texts: List<String>): List<File> =
        File(dir, LAST_PROJECT).walkTopDown().filter { it.isFile && AssetMeta.isSidecar(it) }.filter { sidecar ->
            val guid = AssetMeta.decode(sidecar.readText()).guid.value
            texts.any { guid in it }
        }.toList()

    @Test
    @Order(3)
    fun OpenAndSaveScene_ShowcaseTimings() {
        val file = File(dir, "$LAST_PROJECT/Scenes/${FeatureShowcase.SCENE_NAME}.scene")
        assertTrue(file.exists())
        report.appendLine("QA-19 showcase scene file: ${file.length() / 1024} KB")
        val (decoded, decodeMs) = timed { OpenSceneFileCommand.decode(file, serializer) }
        assertTrue(decoded.isSuccess)
        record("open scene: decode showcase (bg)", decodeMs)
        val showcase = sceneManager.openScenes.first { it.name == FeatureShowcase.SCENE_NAME }
        val saveDir = File(dir, "save").path
        val (_, saveMs) = timed { sceneManager.saveScene(showcase, saveDir) }
        record("save scene: showcase (MAIN)", saveMs)
    }

    @Test
    @Order(4)
    fun RealAssetDecode_OfTheAssetsANewProjectLoads() {
        val textureLoader = TextureLoader()
        var textureTotal = 0.0
        val textureFiles = textures.mapNotNull(::resolve).distinctBy { it.name to it.length() }
        textureFiles.forEach { f ->
            val (_, ms) = timed { textureLoader.decodeFromFile(f.path) }
            textureTotal += ms
            record("decode texture ${f.name}", ms)
        }
        record("decode textures total (${textureFiles.size}, MAIN today)", textureTotal)
        var modelTotal = 0.0
        val modelFiles = models.mapNotNull(::resolve).distinctBy { it.name to it.length() }
        modelFiles.forEach { f ->
            val (_, ms) = timed { AssimpLoader.readFile(f.path) }
            modelTotal += ms
            record("import model ${f.name} (${f.length() / 1024} KB)", ms)
        }
        record("import models total (${modelFiles.size}, MAIN today)", modelTotal)
        report.appendLine("QA-19 unresolved asset keys: ${(textures + models).filter { resolve(it) == null }}")
        assertTrue(modelFiles.isNotEmpty(), "no model resolved from $models")
    }

    @Test
    @Order(5)
    fun ScriptCompile_ShowcaseSeedScript_ColdAndWarm() {
        val text = javaClass.getResource("/templates/showcase/${FeatureShowcase.SEED_SCRIPT}").orFail().readText()
        val source = ScriptSource(FeatureShowcase.SEED_SCRIPT, text)
        val host = KotlinScriptHost()
        try {
            val (cold, coldMs) = timed { host.load(source) }
            record("script compile ${FeatureShowcase.SEED_SCRIPT} (MAIN, cold)", coldMs)
            assertTrue(cold is ScriptLoadResult.Success, "$cold")
            val (_, reloadMs) = timed { host.reload(source) }
            record("script compile ${FeatureShowcase.SEED_SCRIPT} (MAIN, warm compiler)", reloadMs)
            val (_, cachedMs) = timed { host.load(source) }
            record("script load ${FeatureShowcase.SEED_SCRIPT} (memory cache hit)", cachedMs)
        } finally {
            host.close()
        }
    }

    @Test
    @Order(6)
    fun CreateProject_SceneGenerationAlone() {
        val (scenes, ms) = timed { prefabs.createDefaultScenes(serializer, File(dir, "generated")) }
        record("create project: generate+save ${scenes.size} scenes (MAIN, warm)", ms)
        assertTrue(scenes.any { it.name == FeatureShowcase.SCENE_NAME })
    }

    private fun resolve(key: String): File? {
        val candidates = listOf(File(key), File("assets", key.removePrefix("engine:")), File(key.removePrefix("assets/").let { "assets/$it" }))
        return candidates.firstOrNull { it.isFile }
    }

    private companion object {
        val SHOWCASE = NewProjectSettings(template = "feature-showcase")
        const val CAPTURE_BYTES_PER_CHAR = 55.0
        const val RESTORE_BYTES_PER_CHAR = 9.0
        const val WORK_RUNS = 5
        const val CREATE_RUNS = 3
        const val LAST_PROJECT = "Timing${CREATE_RUNS - 1}"
    }
}
