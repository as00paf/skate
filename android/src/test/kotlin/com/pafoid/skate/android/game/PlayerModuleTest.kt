package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.modules.EngineHooks
import com.pafoid.skate.engine.modules.GameHooks
import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.scripting.modules.JvmModuleLoader
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import io.mockk.mockk
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

/** A module as a project's `Code/` would make one: it records what the host calls. */
class RecordingModule : GameModule {
    override fun register(hooks: GameHooks) {
        calls += "register"
    }

    override fun install(engine: Engine, hooks: EngineHooks) {
        calls += "install"
    }

    companion object {
        val calls = mutableListOf<String>()
    }
}

/**
 * The player's module boot on the JVM: the same path the device takes, with the JVM jar loader in place of
 * `DexModuleLoader` (ART only). The device runs the dex in `ShowcaseModuleTest`.
 */
class PlayerModuleTest {
    private val logger = mockk<LoggerService>(relaxed = true)
    private var host: ProjectModuleHost? = null

    @Before
    fun setUp() = RecordingModule.calls.clear()

    @After
    fun tearDown() {
        host?.close()
    }

    private val entry = RecordingModule::class.java.name
    private val jarPath = "${PackedGameModule.DIR}/module.jar"

    private fun info(entry: String = this.entry) = PackedGameModule.encode(PackedGameModule.Info(entry, "key-1"))

    private fun jar(): ByteArray {
        val name = RecordingModule::class.java.name.replace('.', '/') + ".class"
        val bytes = checkNotNull(javaClass.classLoader!!.getResourceAsStream(name)).use { it.readBytes() }
        return ByteArrayOutputStream().also { out ->
            JarOutputStream(out).use { jar ->
                jar.putNextEntry(JarEntry(name))
                jar.write(bytes)
                jar.closeEntry()
            }
        }.toByteArray()
    }

    private fun register(pack: Map<String, ByteArray>, assets: Map<String, ByteArray> = emptyMap()) =
        PlayerModule.register("Game", pack::get, assets::get, Serializer(), logger, JvmModuleLoader).also { host = it }

    @Test
    fun artifactPath_isTheModuleBesideItsInfo_withTheLoadersExtension() {
        assertEquals("skate/code/module.jar", PlayerModule.artifactPath(JvmModuleLoader))
        assertEquals(jarPath, PlayerModule.artifactPath(JvmModuleLoader))
    }

    @Test
    fun register_packWithModule_registersIt_andPlayInstallsAndCloseReleasesIt() {
        val host = checkNotNull(register(mapOf(PackedGameModule.INFO_PATH to info()), assets = mapOf(jarPath to jar())))

        assertEquals(entry, host.entry)
        assertEquals(listOf("register"), RecordingModule.calls)
        verify { logger.log("Game module $entry registered", source = "game", outputToConsole = true) }
        host.startPlay(mockk(relaxed = true))
        assertEquals(listOf("register", "install"), RecordingModule.calls)
        host.close()
        // A second launch in the same process registers again: the first released its hooks
        RecordingModule.calls.clear()
        assertNotNull(register(mapOf(PackedGameModule.INFO_PATH to info()), assets = mapOf(jarPath to jar())))
        assertEquals(listOf("register"), RecordingModule.calls)
    }

    @Test
    fun register_assetMissing_readsTheArtifactFromThePack() {
        assertNotNull(register(mapOf(PackedGameModule.INFO_PATH to info(), jarPath to jar())))
    }

    @Test
    fun register_packWithoutModule_isNull() {
        assertNull(register(emptyMap()))
        assertEquals(emptyList<String>(), RecordingModule.calls)
    }

    @Test
    fun register_artifactMissing_logsAndRunsWithout() {
        assertNull(register(mapOf(PackedGameModule.INFO_PATH to info())))
        verify { logger.logGame(match { it.contains("skate/code/module.jar is missing") }, LoggerService.LogLevel.ERROR) }
    }

    @Test
    fun register_unreadableInfo_logsAndRunsWithout() {
        assertNull(register(mapOf(PackedGameModule.INFO_PATH to "{not json".toByteArray(), jarPath to jar())))
        verify { logger.logError(any(), any(), "game") }
    }

    @Test
    fun register_entryNotInTheModule_logsAndRunsWithout() {
        assertNull(register(mapOf(PackedGameModule.INFO_PATH to info("game.Missing"), jarPath to jar())))
        verify { logger.logGame(match { it.startsWith("Game module: ") && it.contains("game.Missing") }, LoggerService.LogLevel.ERROR) }
    }
}
