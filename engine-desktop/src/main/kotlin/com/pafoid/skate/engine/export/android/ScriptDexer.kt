package com.pafoid.skate.engine.export.android

import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Turns a pack's precompiled Kotlin scripts and its game module into dex for Android, which cannot load JVM class
 * files. Each `skate/scripts/<key>.jar` of the pack becomes `skate/scripts/<key>.dex` under the output folder: APK
 * assets at the same paths, which the player reads beside `game.bin`. The pack itself is unchanged, so one pack serves
 * every platform. [dex] converts one jar (`d8` by default).
 */
class ScriptDexer(private val dex: (ByteArray) -> ByteArray) {

    /** Returns the dex files written, one per script in the pack's index; none when the pack has no index. */
    fun dexPack(pack: File, outputDir: File): List<File> {
        val (atlas, header) = readAtlas(pack)
        return FileChannelPackSource(pack).use { source ->
            val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, source, header) }
            dexScripts({ path -> resolver.find(path)?.let(resolver::read) }, outputDir)
        }
    }

    /**
     * [readBytes] reads pack paths. Also dexes the pack's game module (`skate/code/module.jar`) to
     * [MODULE_DEX_PATH], last in the list.
     */
    fun dexScripts(readBytes: (String) -> ByteArray?, outputDir: File): List<File> {
        val index = readBytes(PrecompiledScripts.INDEX_PATH)?.let(PrecompiledScripts::decodeIndex).orEmpty()
        val scripts = index.keys.sorted().map { key ->
            val jarPath = PrecompiledScripts.artifactPath(key, JAR)
            val jar = readBytes(jarPath) ?: throw IOException("the pack's script index names $jarPath, which it does not hold")
            write(outputDir, PrecompiledScripts.artifactPath(key, DEX), dex(jar))
        }
        return scripts + listOfNotNull(dexModule(readBytes, outputDir))
    }

    /** Null when the pack has no module (no `module.json`). */
    private fun dexModule(readBytes: (String) -> ByteArray?, outputDir: File): File? {
        if (readBytes(PackedGameModule.INFO_PATH) == null) return null
        val jar = readBytes(PackedGameModule.JAR_PATH)
            ?: throw IOException(
                "the pack names a game module but does not hold ${PackedGameModule.JAR_PATH}; export the game again",
            )
        return write(outputDir, MODULE_DEX_PATH, dex(jar))
    }

    private fun write(outputDir: File, path: String, bytes: ByteArray): File = File(outputDir, path).apply {
        parentFile.mkdirs()
        writeBytes(bytes)
    }

    private fun readAtlas(pack: File): Pair<Atlas, Int> = FileChannelPackSource(pack).use { source ->
        val header = ByteBuffer.wrap(source.read(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        Serializer().decode<Atlas>(source.read(Int.SIZE_BYTES.toLong(), header - Int.SIZE_BYTES).toString(Charsets.UTF_8)) to header
    }

    companion object {
        const val JAR = "jar"
        const val DEX = "dex"

        /** The game module's dex, an APK asset; the player's `DexModuleLoader` reads it at the same path. */
        const val MODULE_DEX_PATH = "${PackedGameModule.DIR}/module.$DEX"

        /** The player's minSdk: no desugaring below it is needed. */
        const val MIN_API = 36
    }
}

/**
 * The SDK's `d8` (build-tools `lib/d8.jar`), run in its own JVM so a failure cannot exit the caller. [androidJar] is
 * the platform's `android.jar`, the library d8 checks against.
 */
class D8(private val d8Jar: File, private val androidJar: File?, private val java: File = currentJava()) {

    fun dex(jar: ByteArray): ByteArray {
        val work = Files.createTempDirectory("skate-d8").toFile()
        try {
            val input = File(work, "classes.jar").apply { writeBytes(jar) }
            val output = File(work, "out").apply { mkdirs() }
            val log = File(work, "d8.log")
            val process = ProcessBuilder(command(input, output))
                .redirectErrorStream(true)
                .redirectOutput(log)
                .start()
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw IOException("d8 did not finish within $TIMEOUT_SECONDS s")
            }
            if (process.exitValue() != 0) throw IOException("d8 failed (exit ${process.exitValue()}): ${log.readText().trim()}")
            val dexFiles = output.listFiles { f -> f.extension == ScriptDexer.DEX }.orEmpty()
            // A script's classes fit one dex (64K methods); several would need a multi-dex loader
            return dexFiles.singleOrNull()?.readBytes()
                ?: throw IOException("d8 wrote ${dexFiles.size} dex files, expected 1")
        } finally {
            work.deleteRecursively()
        }
    }

    fun command(input: File, output: File): List<String> = buildList {
        add(java.path)
        add("-cp")
        add(d8Jar.path)
        add(MAIN_CLASS)
        add("--release")
        add("--min-api")
        add(ScriptDexer.MIN_API.toString())
        if (androidJar != null) {
            add("--lib")
            add(androidJar.path)
        }
        add("--output")
        add(output.path)
        add(input.path)
    }

    companion object {
        const val MAIN_CLASS = "com.android.tools.r8.D8"
        private const val TIMEOUT_SECONDS = 120L

        /** The newest stable build-tools' d8 and the newest platform's android.jar; null without build-tools. */
        fun fromSdk(sdk: File): D8? {
            val d8 = newest(File(sdk, "build-tools")) { File(it, "lib/d8.jar") } ?: return null
            return D8(d8, newest(File(sdk, "platforms")) { File(it, "android.jar") })
        }

        /** The highest version among [dir]'s folders holding [file], previews (`38.0.0-rc1`) left out. */
        internal fun newest(dir: File, file: (File) -> File): File? = dir.listFiles().orEmpty()
            .filter { it.isDirectory && !isPreview(it.name) && file(it).isFile }
            .maxByOrNull { versionOf(it.name) }
            ?.let(file)

        internal fun isPreview(name: String): Boolean = Regex("-(rc|alpha|beta)", RegexOption.IGNORE_CASE).containsMatchIn(name)

        private fun versionOf(name: String): VersionKey = VersionKey(Regex("\\d+").findAll(name).map { it.value.toInt() }.toList())

        private fun currentJava(): File =
            File(System.getProperty("java.home"), if (isWindows()) "bin/java.exe" else "bin/java")

        private fun isWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows")
    }

    private class VersionKey(val parts: List<Int>) : Comparable<VersionKey> {
        override fun compareTo(other: VersionKey): Int {
            for (i in 0 until maxOf(parts.size, other.parts.size)) {
                val c = parts.getOrElse(i) { 0 }.compareTo(other.parts.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}

/** `%ANDROID_HOME%`, `%ANDROID_SDK_ROOT%`, then Android Studio's default `%LOCALAPPDATA%\Android\Sdk`. */
fun androidSdkDir(env: (String) -> String? = System::getenv): File? =
    listOfNotNull(
        env("ANDROID_HOME"),
        env("ANDROID_SDK_ROOT"),
        env("LOCALAPPDATA")?.let { "$it${File.separator}Android${File.separator}Sdk" },
    ).filter { it.isNotBlank() }.map(::File).firstOrNull { it.isDirectory }

/**
 * `ScriptDexer <game.bin> <output dir> [<android sdk>]`: writes the pack's scripts as dex under the output folder.
 * The player's build runs it on its test pack; the APK export calls [ScriptDexer] directly.
 */
fun main(args: Array<String>) {
    require(args.size in 2..3) { "usage: ScriptDexer <game.bin> <output dir> [<android sdk>]" }
    val sdk = args.getOrNull(2)?.let(::File) ?: androidSdkDir() ?: error("no Android SDK: pass its folder or set ANDROID_HOME")
    val d8 = D8.fromSdk(sdk) ?: error("no build-tools with lib/d8.jar in $sdk")
    val written = ScriptDexer(d8::dex).dexPack(File(args[0]), File(args[1]))
    LoggerService().logEngine("Dexed ${written.size} scripts into ${args[1]}", LoggerService.LogLevel.INFO)
}
