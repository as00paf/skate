package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.ExportDetail
import com.pafoid.skate.engine.utils.ExportFailure
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import kotlinx.serialization.PolymorphicSerializer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

private const val SPINNER = """package game

import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable

@Serializable
class Spinner(var degreesPerSecond: Float = 90f) : Component()
"""

private const val GAME = """package game

import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.modules.component

object MyGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }
}
"""

/** The export packs `Code/` as `skate/code/module.jar`, and the launcher registers it from the pack. */
class GameModuleExportTest {
    @TempDir
    lateinit var dir: File

    private var host: ProjectModuleHost? = null

    @AfterEach
    fun tearDown() {
        host?.close()
    }

    private fun write(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }

    private fun project(): Project {
        val scene = write("Scenes/Main.scene", "{}")
        val file = write("Game.skateproject", "{}")
        return Project(name = "Game", projectPath = file.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
    }

    private fun export(): com.pafoid.skate.engine.utils.ExportResult =
        ProjectExporter(mockk<LoggerService>(relaxed = true)).export(project(), ExportOptions(target = ExportTarget.PACK_ONLY))

    /** The pack the way GameMain reads it: header atlas, then entries by path. */
    private fun packReader(builds: File): (String) -> ByteArray? {
        val bin = File(builds, "game.bin").readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        return GameModuleStartup.reader(ByteArrayPackSource(bin), atlas, header)
    }

    @Test
    fun Export_PacksTheModule_AndTheGameRegistersItsComponents() {
        write("Code/Spinner.kt", SPINNER)
        write("Code/Game.kt", GAME)
        write("Code/Setup.lua", "function register(hooks) end\n")
        write("Code/Setup.kts", "onCreate { ctx -> ctx.entity.name = \"set up\" }\n")

        val result = export()
        assertTrue(result.success, "$result")

        val read = packReader(result.outputDir)
        val packed = PackedGameModule.read(read) ?: error("the pack has no skate/code/module.json")
        assertEquals("game.MyGame", packed.info.entry)
        assertNull(read("Code/Spinner.kt"), "module sources ship compiled only")
        assertNull(read("Code/Game.kt"))
        assertNotNull(read("Code/Setup.lua"), "project scripts are packed like entity scripts")
        val index = PrecompiledScripts.decodeIndex(read(PrecompiledScripts.INDEX_PATH).orFail())
        val setup = read("Code/Setup.kts").orFail().toString(Charsets.UTF_8)
        assertTrue(PrecompiledScripts.keyOf(setup) in index, "project .kts is precompiled")

        val serializer = Serializer()
        val logger = mockk<LoggerService>(relaxed = true)
        host = GameModuleStartup.register("Game", read, serializer, logger)
        assertNotNull(host, "the module registers from the pack")
        val spinner = serializer.json.decodeFromString(PolymorphicSerializer(Component::class), """{"type":"game.Spinner","degreesPerSecond":45.0}""")
        assertFalse(spinner is MissingComponent)
        assertEquals("game.Spinner", spinner.javaClass.name)
    }

    @Test
    fun Export_ModuleCompileError_StopsTheExportWithPathAndLine() {
        write("Code/Spinner.kt", SPINNER.replace("90f", "\"ninety\""))
        write("Code/Game.kt", GAME)

        val result = export()
        assertEquals(ExportFailure.MODULE_FAILED, result.failure)
        assertEquals(ExportDetail.MODULE_ERRORS, result.detail)
        val detail = result.detailArgs.single()
        assertTrue(Regex("""Code/Spinner\.kt:7:\d+: """).containsMatchIn(detail), detail)
        assertFalse(File(result.outputDir, "game.bin").exists(), "nothing is packed")
    }

    @Test
    fun Export_WithoutCode_HasNoModule_AndTheGameStartsWithout() {
        val result = export()
        assertTrue(result.success, "$result")
        val read = packReader(result.outputDir)
        assertNull(PackedGameModule.read(read))
        assertNull(GameModuleStartup.register("Game", read, Serializer(), mockk(relaxed = true)))
    }
}
