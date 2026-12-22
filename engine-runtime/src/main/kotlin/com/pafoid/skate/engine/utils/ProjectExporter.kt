package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GAME_SETTINGS_FILE_NAME
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File
import java.nio.ByteBuffer

/** [gameJar]: `gradlew gameJar` builds one per platform. */
enum class ExportTarget(val gameJar: String?) {
    /** `<name>.exe` with a bundled Java runtime; without a JDK `jpackage`, the game jar and `run-game.bat` (needs Java). */
    WINDOWS(GameJarLocator.PREFERRED_NAME),

    /** Needs Java 17+ on the player's machine; no exe can be built off Linux. */
    LINUX(GameJarLocator.LINUX_NAME),

    /** `run-game.sh` starts Java on the main thread, which GLFW needs on macOS. */
    MACOS(GameJarLocator.MACOS_NAME),

    /** The pack only; the editor assembles the APK from it and the player's template APK. */
    ANDROID(null),

    /** To refresh the data of an existing build. */
    PACK_ONLY(null),
}

/** Same jar for both: [DEBUG] starts it with `-Dskate.debug=true`, keeps the console open on a crash and keeps `atlas_report.txt`. */
enum class BuildMode { RELEASE, DEBUG }

/** [EXE] falls back to [JAR] without a JDK `jpackage`; [JAR] needs Java 17+ on the player's machine. */
enum class GameLauncher { EXE, JAR }

/**
 * [excludedScenes] are absolute paths; the default scene is always included. With [embedPack] and the
 * [GameLauncher.JAR] launcher the build is one `<name>.jar`.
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
    /** Also writes `server/`, the dedicated server ([ServerExport]); desktop targets only. */
    val server: Boolean = false,
)

/** [ASSEMBLING_APK] is the editor's, after the pack of an [ExportTarget.ANDROID] export. */
enum class ExportStep { COLLECTING, PACKING, VERIFYING, COPYING_JAR, WRITING_LAUNCHER, ASSEMBLING_APK, DONE }

/** [fraction] is 0..1 of [step]. */
data class ExportProgress(val step: ExportStep, val fraction: Float = 0f, val detail: String = "") {
    val overall: Float
        get() = if (step == ExportStep.DONE) 1f
        else (step.ordinal + fraction.coerceIn(0f, 1f)) / ExportStep.DONE.ordinal
}

enum class ExportFailure {
    INVALID_OUTPUT,

    GAME_JAR_MISSING,

    /** Loose or inside the game jar. */
    VERIFY_FAILED,

    IO_ERROR,

    SAVE_FAILED,

    /** `jpackage` could not build the `.exe`. */
    LAUNCHER_FAILED,

    /** `Code/` does not compile; the detail lists each error as `path:line:column: message`. */
    MODULE_FAILED,

    /** No Android SDK or template APK, or the APK could not be assembled, signed or installed. */
    ANDROID_FAILED,
}

/** Keys of the editor's `assets` string area, so the wizard shows them in the editor language; [ExportResult.detailArgs] fill `%s`. */
enum class ExportDetail(val key: String) {
    OUTPUT_IS_PROJECT("lbl.export.detail.output_is_project"),

    OUTPUT_IS_FILE("lbl.export.detail.output_is_file"),

    /** Args: the folders and files searched, `; `-separated. */
    GAME_JAR_NOT_BUILT("lbl.export.detail.game_jar_not_built"),

    /** Args: mismatching entries, `; `-separated. */
    PACK_MISMATCH("lbl.export.detail.pack_mismatch"),

    IO_FAILURE("lbl.export.detail.io_failure"),

    NO_PROJECT("lbl.export.no_project"),

    /** Args: the end of jpackage's output. */
    LAUNCHER_FAILED("lbl.export.detail.launcher_failed"),

    /** Args: the module's compile errors, `path:line:column: message`, `; `-separated. */
    MODULE_ERRORS("lbl.export.detail.module_errors"),

    /** Args: the folders searched, `; `-separated. */
    ANDROID_SDK_MISSING("lbl.export.detail.android_sdk_missing"),

    /** Args: the folders searched, `; `-separated. */
    ANDROID_TEMPLATE_MISSING("lbl.export.detail.android_template_missing"),

    /** No `skate-player.aab` for an App Bundle export. Args: the folders searched, `; `-separated. */
    ANDROID_BUNDLE_TEMPLATE_MISSING("lbl.export.detail.android_bundle_template_missing"),

    /** An App Bundle export would be signed with the debug keystore, which Google Play refuses. No args. */
    ANDROID_BUNDLE_DEBUG_KEYSTORE("lbl.export.detail.android_bundle_debug_keystore"),

    /** Args: the assembler's or a build tool's message. */
    ANDROID_FAILED("lbl.export.detail.android_failed"),
}

/** None of these stops the export. Keys of the editor's `assets` string area; [ExportNotice.args] fill `%s`. */
enum class ExportWarning(val key: String) {
    ICON_NOT_SET("lbl.export.warning.icon_not_set"),

    ICON_NOT_FOUND("lbl.export.warning.icon_not_found"),

    ICON_DEFAULT_MISSING("lbl.export.warning.icon_default_missing"),

    SPLASH_NOT_FOUND("lbl.export.warning.splash_not_found"),

    SPLASH_DEFAULT_MISSING("lbl.export.warning.splash_default_missing"),

    /** The game falls back to Bullet if Jolt's native library fails to load. */
    PHYSICS_JOLT_FALLBACK("lbl.export.warning.physics_jolt_fallback"),

    /** Args: the game jar, older than the editor build. */
    GAME_JAR_STALE("lbl.export.warning.game_jar_stale"),

    /** Args: the folders searched, `; `-separated. */
    LAUNCHER_NO_JPACKAGE("lbl.export.warning.launcher_no_jpackage"),

    /** Args: the icon file; the exe keeps the default icon. */
    EXE_ICON_UNREADABLE("lbl.export.warning.exe_icon_unreadable"),

    /** On every built exe until exports are signed: Smart App Control blocks unsigned exes. No args. */
    EXE_UNSIGNED("lbl.export.warning.exe_unsigned"),

    /** Args: the template APK, which has no named launcher icons; the APK keeps the template's icon. */
    ANDROID_ICON_NOT_APPLIED("lbl.export.warning.android_icon_not_applied"),

    /** Video export is on but no FFmpeg build was found, so the game ships none. Args: the folders searched. */
    VIDEO_EXPORT_FFMPEG_MISSING("lbl.export.warning.video_export_ffmpeg_missing"),
}

data class ExportNotice(val warning: ExportWarning, val args: List<String> = emptyList())

/** Args are raw paths or system messages. */
data class ExportResult(
    val outputDir: File,
    val failure: ExportFailure? = null,
    val detail: ExportDetail? = null,
    val detailArgs: List<String> = emptyList(),
    val assetCount: Int = 0,
    val packedBytes: Long = 0,
    val warnings: List<ExportNotice> = emptyList(),
    /** Null for [ExportTarget.PACK_ONLY] and failures. */
    val launcher: File? = null,
    /** The files of the dedicated server written beside the game, empty without [ExportOptions.server]. */
    val serverFiles: List<File> = emptyList(),
) {
    val success: Boolean get() = failure == null
}

/**
 * [gameJarSearch] locates the jar `gradlew gameJar` produced. [gameStringsDir] defaults to the engine's own tables
 * ([EngineRoot]), not the working directory: the installed `skate` runs in the project's folder.
 */
class ProjectExporter(
    private val logger: LoggerService,
    gameStringsDir: File = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS),
    private val launcherBuilder: LauncherBuilder = JPackageLauncher(logger),
    private val ffmpegSearch: (platform: String) -> FfmpegSearch = { FfmpegBundle.locate(it) },
    private val gameJarSearch: (jarName: String) -> GameJarSearch = { GameJarLocator().locate(it) },
) {
    private val assetsPacker = AssetsPacker(logger, gameStringsDir)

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
            if (gameJar != null) shipFfmpeg(project, options.target, outputDir)?.let { notices += it }
            val serverFiles = when {
                options.server && gameJar != null ->
                    ServerExport.write(outputDir, gameJar, project.network, project.defaultScene)
                else -> emptyList()
            }
            if (launcherFile?.extension == "exe") notices += notice(ExportWarning.EXE_UNSIGNED)
            if (embed) removeLoosePack(outputDir, packDir, debug)
            if (launcherFile?.name != UNIX_LAUNCHER) removeStaleSingleJar(project, outputDir, launcherFile)
            val manifest = assetsPacker.lastManifest
            onProgress(ExportProgress(ExportStep.DONE, 1f))
            ExportResult(
                outputDir,
                assetCount = manifest?.entries?.size ?: 0,
                packedBytes = manifest?.binSize?.toLong() ?: 0,
                warnings = notices,
                launcher = launcherFile,
                serverFiles = serverFiles,
            )
        } catch (e: ModuleCompileException) {
            fail(ExportFailure.MODULE_FAILED, ExportDetail.MODULE_ERRORS, listOf(e.errors.joinToString("; ") { ModuleCompileException.describe(it) }))
        } catch (e: Exception) {
            fail(ExportFailure.IO_ERROR, ExportDetail.IO_FAILURE, listOf(e.message ?: e.javaClass.simpleName))
        } finally {
            if (embed) runCatching { JPackageLauncher.forceDelete(packDir) }
        }
    }

    private class LaunchPlan(val project: Project, val jar: File, val icon: File?, val mode: BuildMode, val outputDir: File, val embedded: Boolean)

    /** The caller handles [LauncherResult.Unavailable]. */
    private fun writeLauncher(plan: LaunchPlan, onProgress: (ExportProgress) -> Unit): LauncherResult {
        onProgress(ExportProgress(ExportStep.COPYING_JAR))
        val request = LauncherRequest(plan.project.name, plan.project.version, plan.jar, plan.icon, plan.mode, plan.outputDir, plan.embedded)
        onProgress(ExportProgress(ExportStep.WRITING_LAUNCHER))
        val result = launcherBuilder.build(request) { onProgress(ExportProgress(ExportStep.WRITING_LAUNCHER, it)) }
        if (result is LauncherResult.Built && plan.mode == BuildMode.DEBUG) File(plan.outputDir, DEBUG_LAUNCHER).writeText(debugLauncher(result.exe.name))
        return result
    }

    /** An exe from an earlier export is removed either way, so the folder never starts an old jar with the new pack. */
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

    /** Windows launchers of an earlier export are removed. */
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

    /** Written in [packDir]. */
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

    private fun verifyEmbedded(jar: File): List<String> {
        val manifest = assetsPacker.lastManifest ?: return listOf("no manifest")
        val index = EmbeddedPack.index(jar) ?: return listOf("${jar.name} has no ${EmbeddedPack.INDEX}")
        return EmbeddedPack.open(jar, index).use { source ->
            val bin = source.read(0, Math.toIntExact(source.size))
            val headerSize = ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
            PackBuilder.verify(bin.copyOfRange(headerSize, bin.size), manifest)
        }
    }

    /** Unless this export wrote it, or it is the plain game jar. */
    private fun removeStaleSingleJar(project: Project, outputDir: File, launcherFile: File?) {
        val single = File(outputDir, singleJarName(project))
        if (launcherFile == null || launcherFile == single || single.name == GAME_JAR) return
        JPackageLauncher.forceDelete(single)
    }

    /** Removes loose pack files of an earlier export so the game cannot read a stale `game.settings.json` or `game.bin`. */
    private fun removeLoosePack(outputDir: File, packDir: File, debug: Boolean) {
        listOf(AssetsPacker.BIN_FILE, AssetsPacker.MANIFEST_FILE, GAME_SETTINGS_FILE_NAME, CREDITS_FILE, AssetsPacker.REPORT_FILE)
            .forEach { JPackageLauncher.forceDelete(File(outputDir, it)) }
        if (debug) File(packDir, AssetsPacker.REPORT_FILE).takeIf { it.isFile }?.copyTo(File(outputDir, AssetsPacker.REPORT_FILE), overwrite = true)
    }

    private fun shipFfmpeg(project: Project, target: ExportTarget, outputDir: File): ExportNotice? {
        FfmpegBundle.removeShipped(outputDir)
        val platform = FfmpegBundle.platform(target)?.takeIf { project.includeVideoExport } ?: return null
        val search = ffmpegSearch(platform)
        val folder = search.folder
        return if (folder == null) {
            notice(ExportWarning.VIDEO_EXPORT_FFMPEG_MISSING, search.searched.joinToString("; ") { it.path })
        } else {
            FfmpegBundle.copy(folder, outputDir, platform)
            null
        }
    }

    private fun notice(warning: ExportWarning, vararg args: String) = ExportNotice(warning, args.toList()).also {
        logger.logEngine("Export warning $warning: ${args.joinToString()}", LogLevel.WARN)
    }

    fun estimate(project: Project, options: ExportOptions = ExportOptions()): PackEstimate =
        assetsPacker.estimate(project, options.onlyReferenced, outputDir(project, options), options.excludedScenes)

    fun art(project: Project): ExportArt = assetsPacker.art(project)

    fun sceneFiles(project: Project, options: ExportOptions = ExportOptions()): List<File> =
        assetsPacker.sceneFiles(project, outputDir(project, options))

    /**
     * Merges into existing player choices rather than overwriting them. The editor's game language and pause menu options
     * become the game's defaults, so the exported game starts as editor Play does.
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

    /** Not written, and an old one removed, when nothing packed needs credit. */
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
        val headerSize = ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
        return PackBuilder.verify(bin.copyOfRange(headerSize, bin.size), manifest)
    }

    companion object {
        const val GAME_JAR = "skate-game.jar"
        const val LAUNCHER = "run-game.bat"
        const val UNIX_LAUNCHER = "run-game.sh"
        /** Keeps the console open when the game exits with an error. */
        const val DEBUG_LAUNCHER = "run-debug.bat"
        const val DEBUG_PROPERTY = "skate.debug"
        const val CREDITS_FILE = "CREDITS.txt"
        /** Removed after the export. */
        const val EMBED_WORK_DIR = ".skate-jar"

        fun singleJarName(project: Project): String = JPackageLauncher.exeName(project.name) + ".jar"

        /** The pack index already turns debug on. */
        fun debugJarLauncher(jar: String): String = "@ECHO OFF\r\ncd /d \"%~dp0\"\r\njava -jar \"$jar\"\r\nif errorlevel 1 pause\r\n"

        /** Shown before exporting. [staleJar] when known. */
        fun warnings(project: Project, art: ExportArt, staleJar: File?): List<ExportNotice> = buildList {
            addAll(art.notices)
            if (project.physicsBackend == PhysicsBackend.JOLT) add(ExportNotice(ExportWarning.PHYSICS_JOLT_FALLBACK))
            staleJar?.let { add(ExportNotice(ExportWarning.GAME_JAR_STALE, listOf(it.path))) }
        }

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

        /** Debug pauses on a non-zero exit so the console stays readable. */
        fun launcher(mode: BuildMode): String = when (mode) {
            BuildMode.RELEASE -> "@ECHO OFF\r\ncd /d \"%~dp0\"\r\njava -jar $GAME_JAR\r\n"
            BuildMode.DEBUG -> "@ECHO OFF\r\ncd /d \"%~dp0\"\r\njava -D$DEBUG_PROPERTY=true -jar $GAME_JAR\r\nif errorlevel 1 pause\r\n"
        }

        /** macOS adds `-XstartOnFirstThread`: GLFW must run on the main thread there. With the pack in the jar its index turns debug on. */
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

        /** Pauses on a non-zero exit so the console stays readable. */
        fun debugLauncher(exe: String): String = "@ECHO OFF\r\ncd /d \"%~dp0\"\r\n\"$exe\"\r\nif errorlevel 1 pause\r\n"

        private val PLATFORM_FOLDERS = setOf(ExportTarget.LINUX, ExportTarget.MACOS, ExportTarget.ANDROID)

        /** Linux, macOS and Android builds go to its `linux`, `macos` and `android` folders. */
        fun outputDir(project: Project, options: ExportOptions): File =
            options.outputDir?.takeIf { it.isNotBlank() }?.let(::File) ?: AssetsPacker.defaultOutputDir(project).let { builds ->
                if (options.target in PLATFORM_FOLDERS) File(builds, options.target.name.lowercase()) else builds
            }

        fun validateOutput(project: Project, outputDir: File): ExportDetail? {
            val projectDir = File(project.projectPath).parentFile.canonicalFile
            return when {
                outputDir.canonicalFile == projectDir -> ExportDetail.OUTPUT_IS_PROJECT
                outputDir.isFile -> ExportDetail.OUTPUT_IS_FILE
                else -> null
            }
        }

        fun searchedList(search: GameJarSearch): String = search.searched.joinToString("; ") { it.path }.ifEmpty { "-" }
    }
}
