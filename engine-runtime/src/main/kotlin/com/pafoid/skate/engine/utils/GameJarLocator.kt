package com.pafoid.skate.engine.utils

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/**
 * [stale]: older than the editor build, so the exported game would not match the editor. An installed editor's jar with
 * an old date is not stale while it holds the engine classes installed beside the editor.
 */
data class GameJarSearch(val jar: File?, val searched: List<File>, val stale: Boolean = false)

/**
 * Searches, independently of the working directory: next to the editor (its jar's folder, or in a dev run the root
 * project's `build/libs`, from any module's class folder), then [configuredPath], then the [SYSTEM_PROPERTY]. In a
 * folder `skate-game.jar` wins, else the newest `*-game.jar`; Linux and macOS exports look for their own jar names.
 * The Android export's template APK ([ANDROID_TEMPLATE_NAME]) is found the same way, by its name.
 */
class GameJarLocator(
    private val editorCodeSource: File? = codeSourceOf(GameJarLocator::class.java),
    private val configuredPath: () -> String? = { null },
    private val systemProperty: () -> String? = { System.getProperty(SYSTEM_PROPERTY) },
    private val editorBuildTime: () -> Long? = { buildTimeOf(GameJarLocator::class.java) },
) {
    fun locate(name: String = PREFERRED_NAME): GameJarSearch {
        val candidates = buildList {
            editorCodeSource?.let { add(besideEditor(it)) }
            configuredPath()?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it)) }
            systemProperty()?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it)) }
        }.map { it.absoluteFile.normalize() }.distinct()

        val jar = candidates.firstNotNullOfOrNull { jarIn(it, name) }
        val built = editorBuildTime()
        val older = jar != null && built != null && jar.lastModified() + TOLERANCE_MS < built
        val stale = older && !holdsInstalledEngine(jar)
        return GameJarSearch(jar, candidates, stale)
    }

    private fun holdsInstalledEngine(gameJar: File): Boolean {
        val lib = editorCodeSource?.takeIf { it.isFile }?.absoluteFile?.parentFile ?: return false
        val engineJars = ENGINE_JARS.map { File(lib, it) }
        return try {
            val packed = checksums(gameJar)
            engineJars.all { jar -> jar.isFile && checksums(jar).all { (name, crc) -> packed[name] == crc } }
        } catch (_: IOException) {
            false
        }
    }

    private fun checksums(jar: File): Map<String, Long> = ZipFile(jar).use { zip ->
        zip.entries().asSequence()
            .filter { !it.isDirectory && it.name != MANIFEST && !it.name.startsWith(SERVICES) }
            .associate { it.name to it.crc }
    }

    companion object {
        const val SYSTEM_PROPERTY = "skate.gameJar"
        const val PREFERRED_NAME = "skate-game.jar"
        const val LINUX_NAME = "skate-game-linux.jar"
        const val MACOS_NAME = "skate-game-macos.jar"
        /**
         * The Android player's unsigned release APK (`:android:playerTemplate`), the template an Android export
         * (`ApkAssembler`) turns into a game's APK. It sits beside the game jars: the root `build/libs` in a dev run,
         * the distribution's `lib` folder in an installed editor or CLI.
         */
        const val ANDROID_TEMPLATE_NAME = "skate-player.apk"
        private val PLATFORM_NAMES = setOf(LINUX_NAME, MACOS_NAME)
        private const val SUFFIX = "-game.jar"
        private val ENGINE_JARS = listOf("engine-runtime.jar", "engine-desktop.jar")
        private const val MANIFEST = "META-INF/MANIFEST.MF"
        private const val SERVICES = "META-INF/services/"

        /** File systems and copies blur timestamps a little; only clearly older jars are stale. */
        private const val TOLERANCE_MS = 2_000L
        private val SETTINGS_FILES = listOf("settings.gradle", "settings.gradle.kts")

        fun besideEditor(codeSource: File): File {
            if (codeSource.isFile) {
                val folder = codeSource.absoluteFile.parentFile
                if (folder.name == "libs" && folder.parentFile?.name == "build") gradleRoot(folder)?.let { return File(it, "build/libs") }
                return folder
            }
            gradleRoot(codeSource)?.let { return File(it, "build/libs") }
            val build = generateSequence(codeSource.absoluteFile) { it.parentFile }.firstOrNull { it.name == "build" }
            return File(build ?: codeSource.absoluteFile, "libs")
        }

        /** The nearest folder at or above [start] holding `settings.gradle(.kts)`: the root of a Gradle build. */
        fun gradleRoot(start: File): File? =
            generateSequence(start.absoluteFile) { it.parentFile }
                .firstOrNull { dir -> SETTINGS_FILES.any { File(dir, it).isFile } }

        /** `main` class folders of the root project and its direct modules (`<root>/<module>/build/classes/<lang>/main`). */
        fun mainClassDirs(root: File): List<File> {
            val projects = listOf(root) + root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name }
            return projects.flatMap { project ->
                File(project, "build/classes").listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
                    .map { File(it, "main") }.filter { it.isDirectory }
            }
        }

        /** For another platform's jar [name], the jar of that name in or beside [candidate]. */
        fun jarIn(candidate: File, name: String = PREFERRED_NAME): File? {
            if (name != PREFERRED_NAME) {
                val folder = if (candidate.isFile) candidate.absoluteFile.parentFile else candidate
                return File(folder, name).takeIf { it.isFile }
            }
            if (candidate.isFile) return candidate.takeIf { it.extension.equals("jar", ignoreCase = true) }
            val jars = candidate.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) && f.name !in PLATFORM_NAMES }.orEmpty()
            return jars.firstOrNull { it.name == PREFERRED_NAME } ?: jars.maxByOrNull { it.lastModified() }
        }

        fun codeSourceOf(type: Class<*>): File? =
            runCatching { File(type.protectionDomain.codeSource.location.toURI()) }.getOrNull()

        /** In a dev run, the newest class file's time across every module's `main` class folder. */
        fun buildTimeOf(type: Class<*>): Long? = codeSourceOf(type)?.let { buildTimeOf(it) }

        fun buildTimeOf(source: File): Long? {
            if (source.isFile) return source.lastModified()
            val dirs = (listOf(source) + gradleRoot(source)?.let { mainClassDirs(it) }.orEmpty()).map { it.absoluteFile.normalize() }.distinct()
            return dirs.flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "class" }.toList() }
                .maxOfOrNull { it.lastModified() }
        }
    }
}
