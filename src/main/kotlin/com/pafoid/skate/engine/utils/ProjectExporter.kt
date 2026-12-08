package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ui.GAME_SETTINGS_FILE_NAME
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import java.io.File
import com.pafoid.skate.engine.ui.gameSettingsFileIn

/** What an export produces; [gameJar] is the game jar it ships (`gradlew gameJar` builds one per platform, AST-30). */
enum class ExportTarget(val gameJar: String?) {
    /**
     * `game.bin`, `manifest.json` and `<name>.exe` with its bundled Java runtime (AST-31, see [JPackageLauncher]).
     * Without a JDK `jpackage`, the standalone game jar and `run-game.bat` instead (needs Java on the player's machine).
     */
    WINDOWS(GameJarLocator.PREFERRED_NAME),

    /** The Linux game jar and `run-game.sh` (needs Java 17+ on the player's machine; no exe can be built off Linux). */
    LINUX(GameJarLocator.LINUX_NAME),

    /** The macOS game jar (Intel and Apple silicon) and `run-game.sh`, which starts Java on the main thread GLFW needs. */
    MACOS(GameJarLocator.MACOS_NAME),

    /** Only `game.bin` and `manifest.json`, e.g. to refresh the data of an existing build. */
    PACK_ONLY(null),
}

/**
 * How the exported game starts (AST-29). Same jar for both: [DEBUG] starts it with `-Dskate.debug=true` (a console
 * exe plus `run-debug.bat`, which keeps the console open on a crash; or the debug `run-game.bat`) and keeps
 * `atlas_report.txt` in the build.
 */
enum class BuildMode { RELEASE, DEBUG }

/**
 * What starts a [ExportTarget.WINDOWS] build (AST-43): [EXE] is `<name>.exe` with a bundled Java runtime (AST-31),
 * falling back to [JAR] without a JDK `jpackage`; [JAR] is the game jar, which needs Java 17+ on the player's machine.
 */
enum class GameLauncher { EXE, JAR }

/**
 * Export settings. [excludedScenes] are absolute scene paths left out of the pack (the default scene is always
 * included). [outputDir] defaults to `<project>/builds`. [embedPack] puts the pack, its settings and credits inside
 * the game jar (AST-43): with the [GameLauncher.JAR] launcher the build is one `<name>.jar`.
 */
data class ExportOptions(
    val target: ExportTarget = ExportTarget.WINDOWS,
    val excludedScenes: Set<String> = emptySet(),
    val compress: Boolean = true,
    val onlyReferenced: Boolean = true,
    val outputDir: String? = null,
    val mode: BuildMode = BuildMode.RELEASE,
    val launcher: GameLauncher = GameLauncher.EXE,
    val embedPack: Boolean = false,
)

/** Export steps in order; [DONE] is reported once everything succeeded. */
enum class ExportStep { COLLECTING, PACKING, VERIFYING, COPYING_JAR, WRITING_LAUNCHER, DONE }

/** [fraction] is the completed part (0..1) of [step]; [detail] names the file being processed, if any. */
data class ExportProgress(val step: ExportStep, val fraction: Float = 0f, val detail: String = "") {
    /** Completed part of the whole export, 0..1. */
    val overall: Float
        get() = if (step == ExportStep.DONE) 1f
        else (step.ordinal + fraction.coerceIn(0f, 1f)) / ExportStep.DONE.ordinal
}

enum class ExportFailure {
    /** The output folder is the project folder or an existing file. */
    INVALID_OUTPUT,

    /** `gradlew gameJar` has not been run. */
    GAME_JAR_MISSING,

    /** `game.bin` (loose or inside the game jar) does not match its manifest after writing. */
    VERIFY_FAILED,

    /** Reading the project or writing the build failed. */
    IO_ERROR,

    /** The editor could not save the project before exporting it. */
    SAVE_FAILED,

    /** `jpackage` could not build the game's `.exe` (AST-31). */
    LAUNCHER_FAILED,
}

/**
 * Why an export failed, as a string key of the editor's `assets` area (`src/main/resources/editor/strings/assets.properties`)
 * so the export wizard can show it in the editor language. [ExportResult.detailArgs] fill its `%s` placeholders.
 */
enum class ExportDetail(val key: String) {
    /** Args: output folder. */
    OUTPUT_IS_PROJECT("lbl.export.detail.output_is_project"),

    /** Args: output folder. */
    OUTPUT_IS_FILE("lbl.export.detail.output_is_file"),

    /** Args: the folders and files searched, `; `-separated. */
    GAME_JAR_NOT_BUILT("lbl.export.detail.game_jar_not_built"),

    /** Args: mismatching entries, `; `-separated. */
    PACK_MISMATCH("lbl.export.detail.pack_mismatch"),

    /** Args: the system's error message. */
    IO_FAILURE("lbl.export.detail.io_failure"),

    /** No args: the editor has no open project. */
    NO_PROJECT("lbl.export.no_project"),

    /** Args: the end of jpackage's output. */
    LAUNCHER_FAILED("lbl.export.detail.launcher_failed"),
}

/**
 * Something a successful export did not do as asked (AST-29), as a string key of the editor's `assets` area. None of
 * them stops the export; [ExportNotice.args] fill the key's `%s` placeholders.
 */
enum class ExportWarning(val key: String) {
    /** No args: the project has no icon, the engine icon is used. */
    ICON_NOT_SET("lbl.export.warning.icon_not_set"),

    /** Args: the icon path. */
    ICON_NOT_FOUND("lbl.export.warning.icon_not_found"),

    /** No args: the engine icon itself is missing (broken install); the game has no window icon. */
    ICON_DEFAULT_MISSING("lbl.export.warning.icon_default_missing"),

    /** Args: the splash path. The engine splash is used. */
    SPLASH_NOT_FOUND("lbl.export.warning.splash_not_found"),

    /** No args: the engine splash is missing; the game starts without one. */
    SPLASH_DEFAULT_MISSING("lbl.export.warning.splash_default_missing"),

    /** No args: Jolt is chosen; the game falls back to Bullet if its native library fails to load. */
    PHYSICS_JOLT_FALLBACK("lbl.export.warning.physics_jolt_fallback"),

    /** Args: the game jar. It is older than the editor build. */
    GAME_JAR_STALE("lbl.export.warning.game_jar_stale"),

    /** Args: the folders searched, `; `-separated. No JDK `jpackage`: the build has `run-game.bat` and needs Java (AST-31). */
    LAUNCHER_NO_JPACKAGE("lbl.export.warning.launcher_no_jpackage"),

    /** Args: the icon file. It is not an image the exe icon can be made from; the exe keeps the default icon. */
    EXE_ICON_UNREADABLE("lbl.export.warning.exe_icon_unreadable"),
}

data class ExportNotice(val warning: ExportWarning, val args: List<String> = emptyList())

/** [detail] and [detailArgs] explain a [failure] (see [ExportDetail]); args are raw paths or system messages. */
data class ExportResult(
    val outputDir: File,
    val failure: ExportFailure? = null,
    val detail: ExportDetail? = null,
    val detailArgs: List<String> = emptyList(),
    val assetCount: Int = 0,
    val packedBytes: Long = 0,
    val warnings: List<ExportNotice> = emptyList(),
    /**
     * What starts the game: `<name>.exe`, `run-game.bat`, or `<name>.jar` when the pack is inside it; null for
     * [ExportTarget.PACK_ONLY] and failures.
     */
    val launcher: File? = null,
) {
    val success: Boolean get() = failure == null
}

/**
 * Exports a project to its output folder (`<project>/builds` by default): `game.bin` (referenced assets only,
 * compressed), `manifest.json` (checksums), `game.settings.json` (graphics backend, AST-12) and, for
 * [ExportTarget.WINDOWS], the game's launcher ([launcherBuilder]: `<name>.exe` with a bundled Java runtime, AST-31). The
 * pack also carries the game string tables from [gameStringsDir] (see [AssetsPacker]).
 * [gameJarSearch] locates the jar produced by `gradlew gameJar` (see [GameJarLocator]).
 */
class ProjectExporter(
    private val logger: LoggerService,
    gameStringsDir: File = File(Assets.Strings.GAME_STRINGS),
    private val launcherBuilder: LauncherBuilder = JPackageLauncher(logger),
    /** Finds the game jar with the given file name ([ExportTarget.gameJar]). */
    private val gameJarSearch: (jarName: String) -> GameJarSearch = { GameJarLocator().locate(it) },
) {
    private val assetsPacker = AssetsPacker(logger, gameStringsDir)

    /** Runs the export on the calling thread, reporting each step to [onProgress]. */
    fun export(project: Project, options: ExportOptions = ExportOptions(), onProgress: (ExportProgress) -> Unit = {}): ExportResult {
        val outputDir = outputDir(project, options)
        val fail = { failure: ExportFailure, detail: ExportDetail, args: List<String> ->
            logger.logEngine("Export failed ($failure, $detail): ${args.joinToString()}", LogLevel.ERROR)
            ExportResult(outputDir, failure, detail, args)
        }
        validateOutput(project, outputDir)?.let { return fail(ExportFailure.INVALID_OUTPUT, it, listOf(outputDir.path)) }
        val notices = mutableListOf<ExportNotice>()
        val jar = options.target.gameJar?.let { jarName ->
            val search = gameJarSearch(jarName)
            if (search.stale) {
                logger.logEngine("Game jar ${search.jar} is older than the editor build; run `gradlew gameJar`", LogLevel.WARN)
                notices += ExportNotice(ExportWarning.GAME_JAR_STALE, listOf(search.jar?.path.orEmpty()))
            }
            search.jar?.takeIf { it.isFile }
                ?: return fail(ExportFailure.GAME_JAR_MISSING, ExportDetail.GAME_JAR_NOT_BUILT, listOf(searchedList(search)))
        }

        val embed = options.embedPack && jar != null
        val packDir = if (embed) File(outputDir, EMBED_WORK_DIR) else outputDir
        return try {
            if (embed) JPackageLauncher.forceDelete(packDir)
            val art = assetsPacker.art(project)
            notices.addAll(0, warnings(project, art, staleJar = null))
            notices.forEach { logger.logEngine("Export warning ${it.warning}: ${it.args.joinToString()}", LogLevel.WARN) }
            val debug = options.mode == BuildMode.DEBUG
            assetsPacker.pack(project, options.compress, options.onlyReferenced, outputDir, options.excludedScenes, writeReport = debug, writeDir = packDir) { step, f, detail ->
                onProgress(ExportProgress(step, f, detail))
            }
            onProgress(ExportProgress(ExportStep.VERIFYING))
            val problems = verifyPack(packDir)
            if (problems.isNotEmpty()) return fail(ExportFailure.VERIFY_FAILED, ExportDetail.PACK_MISMATCH, listOf(problems.joinToString("; ")))
            writeGameSettings(project, packDir)
            writeCredits(project, packDir)

            val gameJar = if (embed) {
                onProgress(ExportProgress(ExportStep.COPYING_JAR))
                val built = embedPack(jar!!, packDir, debug)
                val embeddedProblems = verifyEmbedded(built)
                if (embeddedProblems.isNotEmpty()) return fail(ExportFailure.VERIFY_FAILED, ExportDetail.PACK_MISMATCH, listOf(embeddedProblems.joinToString("; ")))
                built
            } else jar

            val launcherFile = gameJar?.let {
                val iconFile = assetsPacker.artFile(project, art.iconPath)
                val launch = LaunchPlan(project, it, iconFile, options.mode, outputDir, embed)
                if (options.target == ExportTarget.LINUX || options.target == ExportTarget.MACOS) unixLauncher(launch, options.target == ExportTarget.MACOS, onProgress)
                else if (options.launcher == GameLauncher.JAR) jarLauncher(launch, onProgress)
                else when (val built = writeLauncher(launch, onProgress)) {
                    is LauncherResult.Built -> built.exe.also {
                        if (iconFile != null && !built.iconApplied) notices += notice(ExportWarning.EXE_ICON_UNREADABLE, iconFile.path)
                    }
                    is LauncherResult.Unavailable -> jarLauncher(launch, onProgress).also {
                        notices += notice(ExportWarning.LAUNCHER_NO_JPACKAGE, built.searched.joinToString("; ") { f -> f.parent })
                    }
                    is LauncherResult.Failed -> return fail(ExportFailure.LAUNCHER_FAILED, ExportDetail.LAUNCHER_FAILED, listOf(built.log))
                }
            }
            if (embed) removeLoosePack(outputDir, packDir, debug)
            if (launcherFile?.name != UNIX_LAUNCHER) removeStaleSingleJar(project, outputDir, launcherFile)
            val manifest = assetsPacker.lastManifest
            onProgress(ExportProgress(ExportStep.DONE, 1f))
            ExportResult(outputDir, assetCount = manifest?.entries?.size ?: 0, packedBytes = manifest?.binSize?.toLong() ?: 0, warnings = notices, launcher = launcherFile)
        } catch (e: Exception) {
            fail(ExportFailure.IO_ERROR, ExportDetail.IO_FAILURE, listOf(e.message ?: e.javaClass.simpleName))
        } finally {
            if (embed) runCatching { JPackageLauncher.forceDelete(packDir) }
        }
    }

    /** What a launcher is built from: the game [jar] (the pack inside it when [embedded]) and the build's choices. */
    private class LaunchPlan(val project: Project, val jar: File, val icon: File?, val mode: BuildMode, val outputDir: File, val embedded: Boolean)

    /** Builds `<name>.exe` (AST-31); a Debug build also gets `run-debug.bat`. The caller handles [LauncherResult.Unavailable]. */
    private fun writeLauncher(plan: LaunchPlan, onProgress: (ExportProgress) -> Unit): LauncherResult {
        onProgress(ExportProgress(ExportStep.COPYING_JAR))
        val request = LauncherRequest(plan.project.name, plan.project.version, plan.jar, plan.icon, plan.mode, plan.outputDir, plan.embedded)
        onProgress(ExportProgress(ExportStep.WRITING_LAUNCHER))
        val result = launcherBuilder.build(request) { onProgress(ExportProgress(ExportStep.WRITING_LAUNCHER, it)) }
        if (result is LauncherResult.Built && plan.mode == BuildMode.DEBUG) File(plan.outputDir, DEBUG_LAUNCHER).writeText(debugLauncher(result.exe.name))
        return result
    }

    /**
     * The jar launcher: with the pack inside the jar, `<name>.jar` alone (plus `run-debug.bat` in Debug); else the
     * AST-29 layout, `skate-game.jar` and `run-game.bat` next to the pack. An exe from an earlier export is removed
     * either way, so the folder never starts an old jar with the new pack.
     */
    private fun jarLauncher(plan: LaunchPlan, onProgress: (ExportProgress) -> Unit): File {
        onProgress(ExportProgress(ExportStep.WRITING_LAUNCHER))
        JPackageLauncher.removeLauncher(plan.outputDir)
        File(plan.outputDir, UNIX_LAUNCHER).delete()
        if (!plan.embedded) {
            plan.jar.copyTo(File(plan.outputDir, GAME_JAR), overwrite = true)
            return File(plan.outputDir, LAUNCHER).apply { writeText(launcher(plan.mode)) }
        }
        val single = File(plan.outputDir, singleJarName(plan.project))
        plan.jar.copyTo(single, overwrite = true)
        if (plan.mode == BuildMode.DEBUG) File(plan.outputDir, DEBUG_LAUNCHER).writeText(debugJarLauncher(single.name))
        return single
    }

    /**
     * Linux and macOS (AST-30): the game jar (`skate-game.jar` next to the pack, or `<name>.jar` holding it) and
     * `run-game.sh`. Windows launchers of an earlier export in the folder are removed.
     */
    private fun unixLauncher(plan: LaunchPlan, macos: Boolean, onProgress: (ExportProgress) -> Unit): File {
        onProgress(ExportProgress(ExportStep.WRITING_LAUNCHER))
        JPackageLauncher.removeLauncher(plan.outputDir)
        File(plan.outputDir, LAUNCHER).delete()
        File(plan.outputDir, DEBUG_LAUNCHER).delete()
        val jarName = if (plan.embedded) singleJarName(plan.project) else GAME_JAR
        plan.jar.copyTo(File(plan.outputDir, jarName), overwrite = true)
        if (plan.embedded) File(plan.outputDir, GAME_JAR).delete()
        return File(plan.outputDir, UNIX_LAUNCHER).apply {
            writeText(unixLauncher(jarName, plan.mode, macos, plan.embedded))
            setExecutable(true, false)
        }
    }

    /** `skate-game.jar` plus the pack, its manifest, settings and credits from [packDir] (AST-43), in [packDir]. */
    private fun embedPack(gameJar: File, packDir: File, debug: Boolean): File {
        val bin = File(packDir, AssetsPacker.BIN_FILE)
        val additions = buildList {
            add(JarAddition.storedFile(EmbeddedPack.BIN, bin))
            add(JarAddition.deflated(EmbeddedPack.MANIFEST, File(packDir, AssetsPacker.MANIFEST_FILE).readBytes()))
            File(packDir, GAME_SETTINGS_FILE_NAME).takeIf { it.isFile }?.let { add(JarAddition.deflated(EmbeddedPack.SETTINGS, it.readBytes())) }
            File(packDir, CREDITS_FILE).takeIf { it.isFile }?.let { add(JarAddition.deflated(EmbeddedPack.CREDITS, it.readBytes())) }
            add(JarAddition.deflated(EmbeddedPack.INDEX) { offsets ->
                EmbeddedPack.encode(EmbeddedPack.Index(binOffset = offsets.getValue(EmbeddedPack.BIN), binLength = bin.length(), debug = debug))
            })
        }
        val out = File(packDir, GAME_JAR)
        JarAppender.append(gameJar, out, additions)
        return out
    }

    /** Reopens [jar] as the game does and checks its pack against the manifest. */
    private fun verifyEmbedded(jar: File): List<String> {
        val manifest = assetsPacker.lastManifest ?: return listOf("no manifest")
        val index = EmbeddedPack.index(jar) ?: return listOf("${jar.name} has no ${EmbeddedPack.INDEX}")
        return EmbeddedPack.open(jar, index).use { source ->
            val bin = source.read(0, Math.toIntExact(source.size))
            val headerSize = java.nio.ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
            PackBuilder.verify(bin.copyOfRange(headerSize, bin.size), manifest)
        }
    }

    /** A `<name>.jar` from an earlier single-jar export, unless this export wrote it (or it is the plain game jar). */
    private fun removeStaleSingleJar(project: Project, outputDir: File, launcherFile: File?) {
        val single = File(outputDir, singleJarName(project))
        if (launcherFile == null || launcherFile == single || single.name == GAME_JAR) return
        JPackageLauncher.forceDelete(single)
    }

    /**
     * After an export with the pack inside the jar: the loose pack files of an earlier export are removed, so the game
     * cannot pick up a stale `game.settings.json` or `game.bin`. A Debug build keeps its `atlas_report.txt`.
     */
    private fun removeLoosePack(outputDir: File, packDir: File, debug: Boolean) {
        listOf(AssetsPacker.BIN_FILE, AssetsPacker.MANIFEST_FILE, GAME_SETTINGS_FILE_NAME, CREDITS_FILE, AssetsPacker.REPORT_FILE)
            .forEach { JPackageLauncher.forceDelete(File(outputDir, it)) }
        if (debug) File(packDir, AssetsPacker.REPORT_FILE).takeIf { it.isFile }?.copyTo(File(outputDir, AssetsPacker.REPORT_FILE), overwrite = true)
    }

    private fun notice(warning: ExportWarning, arg: String) = ExportNotice(warning, listOf(arg)).also {
        logger.logEngine("Export warning $warning: $arg", LogLevel.WARN)
    }

    /** Files and on-disk size the export of [options] would pack, for the wizard's summary (run it off the main thread). */
    fun estimate(project: Project, options: ExportOptions = ExportOptions()): PackEstimate =
        assetsPacker.estimate(project, options.onlyReferenced, outputDir(project, options), options.excludedScenes)

    /** The icon and splash the export would ship, with their fallback warnings (AST-29). */
    fun art(project: Project): ExportArt = assetsPacker.art(project)

    /** Scenes an export can include or leave out. */
    fun sceneFiles(project: Project, options: ExportOptions = ExportOptions()): List<File> =
        assetsPacker.sceneFiles(project, outputDir(project, options))

    /**
     * Writes the project's graphics backend, quality, window and runtime settings into `game.settings.json` next to
     * `game.bin` (AST-12, REN-30, GUI-15), merging into any existing player choices (locale, etc.) rather than overwriting them.
     * The editor's game language and pause menu options (the project's own `game.settings.json`) become the game's
     * defaults, so the exported game starts as editor Play does (GUI-20).
     */
    private fun writeGameSettings(project: Project, outputDir: File) {
        val editor = GameSettingsStore(gameSettingsFileIn(project.getProjectDirectory()), logger).settings
        GameSettingsStore(gameSettingsFileIn(outputDir), logger).update {
            it.copy(
                graphicsBackend = project.graphicsBackend,
                graphicsQuality = project.graphicsQuality.name,
                msaaSamples = project.msaaSamples,
                textureQuality = project.textureQuality.name,
                supportedLanguages = project.supportedLanguages,
            ).withEditorChoices(editor, project.supportedLanguages, project.startupLanguage)
        }
    }

    /**
     * `CREDITS.txt` next to the game (AST-16 §6.2, AST-17 §7): one block per attribution ledger entry with a packed
     * file, e.g. "© OpenStreetMap contributors, ODbL 1.0" for a generated city. Not written (and an old one removed)
     * when nothing packed needs credit.
     */
    private fun writeCredits(project: Project, outputDir: File) {
        val file = File(outputDir, CREDITS_FILE)
        val projectDir = File(project.projectPath).parentFile
        val entries = runCatching { AttributionLedger.load(projectDir).entriesFor(assetsPacker.lastPackedIds) }
            .onFailure { logger.logEngine("Could not read the attribution ledger: ${it.message}", LogLevel.WARN) }
            .getOrDefault(emptyList())
        if (entries.isEmpty()) {
            file.delete()
            return
        }
        file.writeText(credits(project.name, entries))
    }

    private fun verifyPack(outputDir: File): List<String> {
        val manifest = assetsPacker.lastManifest ?: return listOf("no manifest")
        val bin = File(outputDir, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = java.nio.ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
        return PackBuilder.verify(bin.copyOfRange(headerSize, bin.size), manifest)
    }

    companion object {
        const val GAME_JAR = "skate-game.jar"
        const val LAUNCHER = "run-game.bat"
        /** Linux and macOS launcher (AST-30). */
        const val UNIX_LAUNCHER = "run-game.sh"
        /** Debug builds with an exe: runs it and keeps the console open when the game exits with an error. */
        const val DEBUG_LAUNCHER = "run-debug.bat"
        const val DEBUG_PROPERTY = "skate.debug"
        const val CREDITS_FILE = "CREDITS.txt"
        /** Where a pack bound for the game jar is built; removed after the export (AST-43). */
        const val EMBED_WORK_DIR = ".skate-jar"

        /** `<name>.jar`: the single-file build (AST-43), named like the exe. */
        fun singleJarName(project: Project): String = JPackageLauncher.exeName(project.name) + ".jar"

        /** `run-debug.bat` for a single-jar Debug build: the pack index already turns debug on; pauses on a non-zero exit. */
        fun debugJarLauncher(jar: String): String = "@ECHO OFF\r\ncd /d \"%~dp0\"\r\njava -jar \"$jar\"\r\nif errorlevel 1 pause\r\n"

        /**
         * The warnings an export of [project] gives (EDT-91 shows them before exporting): [art]'s icon/splash
         * fallbacks, Jolt's fallback, and a stale game jar ([staleJar], when known).
         */
        fun warnings(project: Project, art: ExportArt, staleJar: File?): List<ExportNotice> = buildList {
            addAll(art.notices)
            if (project.physicsBackend == PhysicsBackend.JOLT) add(ExportNotice(ExportWarning.PHYSICS_JOLT_FALLBACK))
            staleJar?.let { add(ExportNotice(ExportWarning.GAME_JAR_STALE, listOf(it.path))) }
        }

        /** The credits text for [entries] (sorted by title, one block each; OSM data gets its ODbL line). */
        fun credits(gameName: String, entries: List<LedgerEntry>): String = buildString {
            append("$gameName uses the following third-party content.\r\n\r\n")
            entries.sortedBy { it.title.lowercase() }.forEach { e ->
                append(e.title).append("\r\n")
                if (e.license.spdx == "ODbL-1.0") append("  Map data © OpenStreetMap contributors, ODbL 1.0\r\n")
                if (e.authors.isNotEmpty()) append("  By: ").append(e.authors.joinToString { a -> a.url?.let { "${a.name} ($it)" } ?: a.name }).append("\r\n")
                append("  License: ").append(e.license.spdx)
                if (e.license.url.isNotBlank()) append(" (").append(e.license.url).append(")")
                append("\r\n")
                if (e.sourceUrl.isNotBlank()) append("  Source: ").append(e.sourceUrl).append("\r\n")
                append("\r\n")
            }
        }

        /**
         * `run-game.bat` for [mode] (AST-29). Debug starts the same jar with `-Dskate.debug=true` and pauses on a
         * non-zero exit so the console stays readable.
         */
        fun launcher(mode: BuildMode): String = when (mode) {
            BuildMode.RELEASE -> "@ECHO OFF\r\ncd /d \"%~dp0\"\r\njava -jar $GAME_JAR\r\n"
            BuildMode.DEBUG -> "@ECHO OFF\r\ncd /d \"%~dp0\"\r\njava -D$DEBUG_PROPERTY=true -jar $GAME_JAR\r\nif errorlevel 1 pause\r\n"
        }

        /**
         * `run-game.sh` (AST-30): starts [jar] from the script's folder; macOS adds `-XstartOnFirstThread` (GLFW must
         * run on the main thread there). Debug asks for Enter after a crash so the terminal stays readable; with the
         * pack in the jar ([embedded]) its index already turns debug on.
         */
        fun unixLauncher(jar: String, mode: BuildMode, macos: Boolean, embedded: Boolean): String = buildString {
            append("#!/bin/sh\n")
            append("cd \"$(dirname \"$0\")\" || exit 1\n")
            val flags = buildList {
                if (macos) add("-XstartOnFirstThread")
                if (mode == BuildMode.DEBUG && !embedded) add("-D$DEBUG_PROPERTY=true")
            }.joinToString("") { "$it " }
            if (mode == BuildMode.RELEASE) append("exec java ${flags}-jar \"$jar\"\n")
            else append("java ${flags}-jar \"$jar\"\nstatus=$?\nif [ \"\$status\" -ne 0 ]; then printf 'The game exited with code %s. Press Enter to close.' \"\$status\"; read -r _; fi\nexit \"\$status\"\n")
        }

        /** `run-debug.bat` for the debug [exe] (a console build): pauses on a non-zero exit so the console stays readable. */
        fun debugLauncher(exe: String): String = "@ECHO OFF\r\ncd /d \"%~dp0\"\r\n\"$exe\"\r\nif errorlevel 1 pause\r\n"

        /** [ExportOptions.outputDir], else `<project>/builds` (Linux and macOS builds in its `linux` and `macos` folders). */
        fun outputDir(project: Project, options: ExportOptions): File =
            options.outputDir?.takeIf { it.isNotBlank() }?.let(::File) ?: AssetsPacker.defaultOutputDir(project).let { builds ->
                if (options.target == ExportTarget.LINUX || options.target == ExportTarget.MACOS) File(builds, options.target.name.lowercase()) else builds
            }

        /** Why [outputDir] cannot receive a build of [project], or null when it can. */
        fun validateOutput(project: Project, outputDir: File): ExportDetail? {
            val projectDir = File(project.projectPath).parentFile.canonicalFile
            return when {
                outputDir.canonicalFile == projectDir -> ExportDetail.OUTPUT_IS_PROJECT
                outputDir.isFile -> ExportDetail.OUTPUT_IS_FILE
                else -> null
            }
        }

        /** [GameJarSearch.searched] as one line for messages (`;`-separated, or "-" when nothing was searched). */
        fun searchedList(search: GameJarSearch): String = search.searched.joinToString("; ") { it.path }.ifEmpty { "-" }
    }
}
