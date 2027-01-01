package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.GAME_SETTINGS_FILE_NAME
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import java.io.File
import java.nio.ByteBuffer

internal class ExportServices(
    val logger: LoggerService,
    val packer: AssetsPacker,
    val launcherBuilder: LauncherBuilder,
    val ffmpegSearch: (platform: String) -> FfmpegSearch,
    val pause: (Long) -> Unit,
    val gameJarSearch: (jarName: String) -> GameJarSearch,
)

private class ExportFailedException(val failure: ExportFailure, val detail: ExportDetail, val arg: String) :
    RuntimeException("$failure, $detail: $arg")

/** One export of [project]: every step up to [ExportFolder.replace] writes to the staged folder only. */
@Suppress("TooManyFunctions")
internal class ExportRun(
    private val services: ExportServices,
    private val project: Project,
    private val options: ExportOptions,
    private val cancellation: ExportCancellation,
    private val onProgress: (ExportProgress) -> Unit,
) {
    private val logger = services.logger
    private val packer = services.packer
    private val outputDir = ProjectExporter.outputDir(project, options)
    private val embedded = options.embedPack && options.target.gameJar != null
    private val debug = options.mode == BuildMode.DEBUG
    private val notices = mutableListOf<ExportNotice>()
    private val steps = options.steps
    private var latest = ExportProgress(ExportStep.PREPARING, steps = steps)
    private val folder = ExportFolder(outputDir, services.pause, ::onWait) {
        previousExportFiles(outputDir, project.name, options)
    }
    private val staged = folder.staged
    private val packDir = if (embedded) folder.packDir else staged

    @Suppress("TooGenericExceptionCaught")
    fun run(): ExportResult = try {
        ProjectExporter.validateOutput(project, outputDir)?.let {
            throw ExportFailedException(ExportFailure.INVALID_OUTPUT, it, outputDir.path)
        }
        val jar = options.target.gameJar?.let(::findGameJar)
        try {
            build(jar)
        } finally {
            folder.close()
        }
    } catch (e: Exception) {
        stopped(e)
    }

    private fun stopped(e: Exception): ExportResult = when (e) {
        is ExportCancelledException -> cancelled(e)
        is ExportFailedException -> failed(e.failure, e.detail, e.arg)
        is ModuleCompileException -> {
            val errors = e.errors.joinToString("; ") { ModuleCompileException.describe(it) }
            failed(ExportFailure.MODULE_FAILED, ExportDetail.MODULE_ERRORS, errors)
        }
        is ExportInUseException -> failed(ExportFailure.IO_ERROR, ExportDetail.OUTPUT_IN_USE, e.file.path)
        is ExportFileHeldException -> failed(ExportFailure.IO_ERROR, ExportDetail.FILE_HELD, e.file.path, e.reason)
        else -> failed(ExportFailure.IO_ERROR, ExportDetail.IO_FAILURE, e.message ?: e.javaClass.simpleName)
    }

    /** A suppressed exception means that the previous export could not be put back. */
    private fun cancelled(e: ExportCancelledException): ExportResult {
        e.suppressed.firstOrNull()?.let {
            return failed(ExportFailure.IO_ERROR, ExportDetail.IO_FAILURE, it.message ?: it.javaClass.simpleName)
        }
        logger.logEngine("Export cancelled; the previous export in ${outputDir.path} is unchanged", LogLevel.INFO)
        return ExportResult(outputDir, ExportFailure.CANCELLED)
    }

    private fun failed(failure: ExportFailure, detail: ExportDetail, vararg args: String): ExportResult {
        logger.logEngine("Export failed ($failure, $detail): ${args.joinToString()}", LogLevel.ERROR)
        return ExportResult(outputDir, failure, detail, args.toList())
    }

    private fun report(step: ExportStep, fraction: Float = 0f, detail: String = "") =
        report(ExportProgress(step, fraction, detail, steps = steps))

    private fun report(progress: ExportProgress) {
        cancellation.check()
        latest = progress
        onProgress(progress)
        cancellation.check()
    }

    private fun onWait(file: File) = report(latest.copy(waitingFor = file.path))

    private fun findGameJar(jarName: String): File {
        val search = services.gameJarSearch(jarName)
        if (search.stale) {
            val warning = "Game jar ${search.jar} is older than the editor build; run `gradlew gameJar`"
            logger.logEngine(warning, LogLevel.WARN)
            notices += ExportNotice(ExportWarning.GAME_JAR_STALE, listOf(search.jar?.path.orEmpty()))
        }
        return search.jar?.takeIf { it.isFile } ?: throw ExportFailedException(
            ExportFailure.GAME_JAR_MISSING,
            ExportDetail.GAME_JAR_NOT_BUILT,
            ProjectExporter.searchedList(search),
        )
    }

    private fun build(jar: File?): ExportResult {
        report(ExportStep.PREPARING)
        folder.open()
        val art = packer.art(project)
        notices.addAll(0, ProjectExporter.warnings(project, art, staleJar = null))
        notices.forEach { logger.logEngine("Export warning ${it.warning}: ${it.args.joinToString()}", LogLevel.WARN) }
        writePack()
        val gameJar = if (embedded) jar?.let(::embedPack) else jar
        val launcher = gameJar?.let { writeLauncher(it, packer.artFile(project, art.iconPath)) }
        if (gameJar != null) shipFfmpeg()
        val serverFiles = gameJar?.takeIf { options.server }?.let(::writeServer).orEmpty()
        if (launcher?.extension == "exe") warn(ExportWarning.EXE_UNSIGNED)
        if (embedded && debug) File(packDir, AssetsPacker.REPORT_FILE).copyTo(File(staged, AssetsPacker.REPORT_FILE))
        report(ExportStep.REPLACING)
        folder.replace()
        onProgress(ExportProgress(ExportStep.DONE, 1f, steps = steps))
        val manifest = packer.lastManifest
        return ExportResult(
            outputDir,
            assetCount = manifest?.entries?.size ?: 0,
            packedBytes = manifest?.binSize?.toLong() ?: 0,
            warnings = notices,
            launcher = launcher?.let { File(outputDir, it.name) },
            serverFiles = serverFiles.map { File(outputDir, it.relativeTo(staged).path) },
        )
    }

    private fun warn(warning: ExportWarning, vararg args: String) {
        logger.logEngine("Export warning $warning: ${args.joinToString()}", LogLevel.WARN)
        notices += ExportNotice(warning, args.toList())
    }

    private fun writePack() {
        packer.pack(
            project,
            options.compress,
            options.onlyReferenced,
            outputDir,
            options.excludedScenes,
            writeReport = debug,
            writeDir = packDir,
        ) { step, fraction, detail -> report(step, fraction, detail) }
        report(ExportStep.VERIFYING)
        requireIntact(verifyPack())
        if (!embedded) folder.carryOver(GAME_SETTINGS_FILE_NAME)
        writeGameSettings()
        writeCredits()
    }

    private fun requireIntact(problems: List<String>) {
        if (problems.isEmpty()) return
        val entries = problems.joinToString("; ")
        throw ExportFailedException(ExportFailure.VERIFY_FAILED, ExportDetail.PACK_MISMATCH, entries)
    }

    private fun writeLauncher(jar: File, icon: File?): File = when {
        options.target == ExportTarget.LINUX || options.target == ExportTarget.MACOS -> unixLauncher(jar)
        options.launcher == GameLauncher.JAR -> jarLauncher(jar)
        else -> when (val built = exeLauncher(jar, icon)) {
            is LauncherResult.Built -> {
                if (icon != null && !built.iconApplied) warn(ExportWarning.EXE_ICON_UNREADABLE, icon.path)
                built.exe
            }
            is LauncherResult.Unavailable -> {
                warn(ExportWarning.LAUNCHER_NO_JPACKAGE, built.searched.joinToString("; ") { it.parent })
                jarLauncher(jar)
            }
            is LauncherResult.Failed ->
                throw ExportFailedException(ExportFailure.LAUNCHER_FAILED, ExportDetail.LAUNCHER_FAILED, built.log)
        }
    }

    private fun exeLauncher(jar: File, icon: File?): LauncherResult {
        val request = LauncherRequest(
            project.name,
            project.version,
            jar,
            icon,
            options.mode,
            staged,
            folder.launcherDir,
            embedded,
            cancellation,
            ::onWait,
        )
        report(ExportStep.BUILDING_EXE)
        val result = services.launcherBuilder.build(request) { report(ExportStep.BUILDING_EXE, it) }
        if (result is LauncherResult.Built && debug) {
            File(staged, ProjectExporter.DEBUG_LAUNCHER).writeText(ProjectExporter.debugLauncher(result.exe.name))
        }
        return result
    }

    private fun jarLauncher(jar: File): File {
        report(ExportStep.WRITING_LAUNCHER)
        if (!embedded) {
            jar.copyTo(File(staged, ProjectExporter.GAME_JAR), overwrite = true)
            return File(staged, ProjectExporter.LAUNCHER).apply { writeText(ProjectExporter.launcher(options.mode)) }
        }
        val single = File(staged, ProjectExporter.singleJarName(project))
        jar.copyTo(single, overwrite = true)
        if (debug) File(staged, ProjectExporter.DEBUG_LAUNCHER).writeText(ProjectExporter.debugJarLauncher(single.name))
        return single
    }

    private fun unixLauncher(jar: File): File {
        report(ExportStep.WRITING_LAUNCHER)
        val macos = options.target == ExportTarget.MACOS
        val jarName = if (embedded) ProjectExporter.singleJarName(project) else ProjectExporter.GAME_JAR
        jar.copyTo(File(staged, jarName), overwrite = true)
        return File(staged, ProjectExporter.UNIX_LAUNCHER).apply {
            writeText(ProjectExporter.unixLauncher(jarName, options.mode, macos, embedded))
            setExecutable(true, false)
        }
    }

    private fun embedPack(gameJar: File): File {
        report(ExportStep.COPYING_JAR)
        val bin = File(packDir, AssetsPacker.BIN_FILE)
        fun optional(name: String, entry: String): JarAddition? =
            File(packDir, name).takeIf { it.isFile }?.let { JarAddition.deflated(entry, it.readBytes()) }
        val additions = listOfNotNull(
            JarAddition.storedFile(EmbeddedPack.BIN, bin),
            JarAddition.deflated(EmbeddedPack.MANIFEST, File(packDir, AssetsPacker.MANIFEST_FILE).readBytes()),
            optional(GAME_SETTINGS_FILE_NAME, EmbeddedPack.SETTINGS),
            optional(ProjectExporter.CREDITS_FILE, EmbeddedPack.CREDITS),
            JarAddition.deflated(EmbeddedPack.INDEX) { offsets ->
                val binOffset = offsets.getValue(EmbeddedPack.BIN)
                EmbeddedPack.encode(EmbeddedPack.Index(binOffset = binOffset, binLength = bin.length(), debug = debug))
            },
        )
        val out = File(packDir, ProjectExporter.GAME_JAR)
        JarAppender.append(gameJar, out, additions)
        requireIntact(verifyEmbedded(out))
        return out
    }

    private fun verifyEmbedded(jar: File): List<String> {
        val index = EmbeddedPack.index(jar) ?: return listOf("${jar.name} has no ${EmbeddedPack.INDEX}")
        return EmbeddedPack.open(jar, index).use { source -> verify(source.read(0, Math.toIntExact(source.size))) }
    }

    private fun verifyPack(): List<String> = verify(File(packDir, AssetsPacker.BIN_FILE).readBytes())

    private fun verify(bin: ByteArray): List<String> {
        val manifest = packer.lastManifest ?: return listOf("no manifest")
        val headerSize = ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
        return PackBuilder.verify(bin.copyOfRange(headerSize, bin.size), manifest)
    }

    private fun shipFfmpeg() {
        val platform = FfmpegBundle.platform(options.target)?.takeIf { project.includeVideoExport } ?: return
        val search = services.ffmpegSearch(platform)
        val source = search.folder
        if (source == null) {
            warn(ExportWarning.VIDEO_EXPORT_FFMPEG_MISSING, search.searched.joinToString("; ") { it.path })
        } else {
            FfmpegBundle.copy(source, staged, platform)
        }
    }

    private fun writeServer(gameJar: File): List<File> {
        folder.carryOver("${ServerExport.DIR}/${ServerExport.PROPERTIES}")
        return ServerExport.write(staged, gameJar, project.network, project.defaultScene)
    }

    /**
     * Merges into existing player choices rather than overwriting them. The editor's game language and pause menu
     * options become the game's defaults, so the exported game starts as editor Play does.
     */
    private fun writeGameSettings() {
        val editor = GameSettingsStore(gameSettingsFileIn(project.getProjectDirectory()), logger).settings
        GameSettingsStore(gameSettingsFileIn(packDir), logger).update {
            it.copy(
                graphicsBackend = project.graphicsBackend,
                graphicsQuality = project.graphicsQuality.name,
                msaaSamples = project.msaaSamples,
                shadowQuality = project.shadowQuality.name,
                textureQuality = project.textureQuality.name,
                supportedLanguages = project.supportedLanguages,
            ).withEditorChoices(editor, project.supportedLanguages, project.startupLanguage)
        }
    }

    /** Not written, and an old one removed, when nothing packed needs credit. */
    private fun writeCredits() {
        val file = File(packDir, ProjectExporter.CREDITS_FILE)
        val projectDir = File(project.projectPath).parentFile
        val entries = runCatching { AttributionLedger.load(projectDir).entriesFor(packer.lastPackedIds) }
            .onFailure { logger.logEngine("Could not read the attribution ledger: ${it.message}", LogLevel.WARN) }
            .getOrDefault(emptyList())
        if (entries.isEmpty()) file.delete() else file.writeText(ProjectExporter.credits(project.name, entries))
    }
}
