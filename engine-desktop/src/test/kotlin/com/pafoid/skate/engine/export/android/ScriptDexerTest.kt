package com.pafoid.skate.engine.export.android

import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.utils.AssetInfo
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScriptDexerTest {

    @TempDir
    lateinit var dir: File

    /** A pretend dex: the jar's bytes behind a marker, so each output can be traced to its jar. */
    private val fakeDex: (ByteArray) -> ByteArray = { "dex:".toByteArray() + it }

    private val keyA = PrecompiledScripts.keyOf("a")
    private val keyB = PrecompiledScripts.keyOf("b")

    private fun scripts(vararg keys: String): Map<String, ByteArray> =
        keys.associate { PrecompiledScripts.artifactPath(it, ScriptDexer.JAR) to "jar-$it".toByteArray() } +
            (PrecompiledScripts.INDEX_PATH to PrecompiledScripts.encodeIndex(keys.associateWith { "Script_$it" }))

    @Test
    fun DexScripts_WritesOneDexPerIndexedScript_AtItsPackPath() {
        val pack = scripts(keyA, keyB)

        val written = ScriptDexer(fakeDex).dexScripts(pack::get, dir)

        assertEquals(listOf(keyA, keyB).sorted().map { File(dir, "skate/scripts/$it.dex") }, written)
        assertContentEquals(fakeDex("jar-$keyA".toByteArray()), File(dir, "skate/scripts/$keyA.dex").readBytes())
    }

    @Test
    fun DexScripts_PackWithModule_DexesItLast() {
        val pack = scripts(keyA) + module()

        val written = ScriptDexer(fakeDex).dexScripts(pack::get, dir)

        assertEquals(listOf(File(dir, "skate/scripts/$keyA.dex"), File(dir, "skate/code/module.dex")), written)
        assertEquals(ScriptDexer.MODULE_DEX_PATH, "skate/code/module.dex")
        assertContentEquals(fakeDex("module-jar".toByteArray()), File(dir, ScriptDexer.MODULE_DEX_PATH).readBytes())
    }

    @Test
    fun DexScripts_ModuleWithoutScripts_DexesTheModule() {
        val written = ScriptDexer(fakeDex).dexScripts(module()::get, dir)

        assertEquals(listOf(File(dir, ScriptDexer.MODULE_DEX_PATH)), written)
    }

    @Test
    fun DexScripts_ModuleInfoWithoutJar_Fails() {
        val pack = module() - PackedGameModule.JAR_PATH

        val error = assertFailsWith<IOException> { ScriptDexer(fakeDex).dexScripts(pack::get, dir) }

        assertTrue(error.message.orFail().contains(PackedGameModule.JAR_PATH), error.message)
    }

    @Test
    fun DexScripts_JarWithoutModuleInfo_IsNoModule() {
        val pack = mapOf(PackedGameModule.JAR_PATH to "stray".toByteArray())

        assertEquals(emptyList(), ScriptDexer(fakeDex).dexScripts(pack::get, dir))
    }

    private fun module(): Map<String, ByteArray> = mapOf(
        PackedGameModule.JAR_PATH to "module-jar".toByteArray(),
        PackedGameModule.INFO_PATH to PackedGameModule.encode(PackedGameModule.Info("game.Module", "k1")),
    )

    @Test
    fun DexScripts_PackWithoutIndex_WritesNothing() {
        assertEquals(emptyList(), ScriptDexer(fakeDex).dexScripts({ null }, dir))
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun DexScripts_IndexedJarMissing_Fails() {
        val pack = scripts(keyA) - PrecompiledScripts.artifactPath(keyA, ScriptDexer.JAR)
        val error = assertFailsWith<IOException> { ScriptDexer(fakeDex).dexScripts(pack::get, dir) }
        assertTrue(error.message.orFail().contains("$keyA.jar"), error.message)
    }

    @Test
    fun DexPack_ReadsTheScriptsOfAGameBin() {
        val bin = writePack(scripts(keyA) + ("Assets/Scenes/Main.scene" to "{}".toByteArray()))

        val written = ScriptDexer(fakeDex).dexPack(bin, dir)

        assertEquals(listOf(File(dir, "skate/scripts/$keyA.dex")), written)
        assertContentEquals(fakeDex("jar-$keyA".toByteArray()), written.single().readBytes())
    }

    @Test
    fun FromSdk_PicksTheNewestStableBuildToolsAndPlatform() {
        listOf("35.0.1", "36.0.0", "38.0.0-rc1").forEach { File(dir, "build-tools/$it/lib/d8.jar").apply { parentFile.mkdirs() }.writeText("") }
        File(dir, "build-tools/37.0.0").mkdirs() // no d8.jar
        listOf("android-36", "android-37.0").forEach { File(dir, "platforms/$it/android.jar").apply { parentFile.mkdirs() }.writeText("") }

        val command = assertNotNull(D8.fromSdk(dir)).command(File("in.jar"), File("out"))

        assertEquals(File(dir, "build-tools/36.0.0/lib/d8.jar").path, command[command.indexOf("-cp") + 1])
        assertEquals(File(dir, "platforms/android-37.0/android.jar").path, command[command.indexOf("--lib") + 1])
        assertEquals(listOf(D8.MAIN_CLASS, "--release", "--min-api", "36"), command.subList(3, 7))
        assertEquals(listOf("--output", "out", "in.jar"), command.takeLast(3))
    }

    @Test
    fun FromSdk_WithoutBuildTools_IsNull() {
        assertNull(D8.fromSdk(dir))
    }

    @Test
    fun AndroidSdkDir_PrefersAndroidHome_ThenSdkRoot_ThenLocalAppData() {
        val home = File(dir, "home").apply { mkdirs() }
        val root = File(dir, "root").apply { mkdirs() }
        val studio = File(dir, "Android/Sdk").apply { mkdirs() }
        val env = mutableMapOf("ANDROID_HOME" to home.path, "ANDROID_SDK_ROOT" to root.path, "LOCALAPPDATA" to dir.path)

        assertEquals(home, androidSdkDir(env::get))
        env["ANDROID_HOME"] = File(dir, "missing").path
        assertEquals(root, androidSdkDir(env::get))
        env.remove("ANDROID_SDK_ROOT")
        assertEquals(studio, androidSdkDir(env::get))
        assertNull(androidSdkDir { null })
    }

    /** Runs the SDK's d8 when this machine has one (the build host does). */
    @Test
    fun D8_DexesAJarOfClasses() {
        val d8 = androidSdkDir()?.let(D8::fromSdk)
        assumeTrue(d8 != null, "no Android SDK with build-tools")

        val dex = d8.orFail().dex(jarOf(ScriptDexer::class.java))

        assertContentEquals("dex\n".toByteArray(), dex.copyOf(4))
    }

    private fun jarOf(type: Class<*>): ByteArray {
        val name = type.name.replace('.', '/') + ".class"
        val bytes = checkNotNull(type.classLoader.getResourceAsStream(name)).use { it.readBytes() }
        return ByteArrayOutputStream().also { out ->
            JarOutputStream(out).use { jar ->
                jar.putNextEntry(JarEntry(name))
                jar.write(bytes)
                jar.closeEntry()
            }
        }.toByteArray()
    }

    /** A game.bin as the export writes it: the atlas size, the atlas, then the entries. */
    private fun writePack(entries: Map<String, ByteArray>): File {
        val inputs = entries.map { (path, bytes) -> PackInput(path, path, FileType.UNKNOWN.name, bytes) }
        val result = PackBuilder.build("Test", inputs)
        val atlas = Atlas()
        result.manifest.entries.forEach { e ->
            val extension = File(e.path).extension
            atlas[extension] = atlas[extension].orEmpty() + AssetInfo(FileType.UNKNOWN, e.path, e.position, e.storedSize, e.rawSize, e.compressed, e.sha256)
        }
        val encoded = Serializer().encode(atlas).toByteArray(Charsets.UTF_8)
        return File(dir, "game.bin").apply {
            writeBytes(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(encoded.size).array() + encoded + result.data)
        }
    }
}
