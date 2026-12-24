package com.pafoid.skate.engine.utils

import java.io.File

/** [folder] holds one platform's build (`build-ffmpeg.sh` output), or is null when none of [searched] had it. */
data class FfmpegSearch(val folder: File?, val searched: List<File>)

/**
 * The minimal LGPL FFmpeg that video export runs as a separate program, built per desktop platform by
 * `tools/ffmpeg/build-ffmpeg.sh` into `<folder>/<platform>/`. A game ships it as `tools/ffmpeg(.exe)` with its
 * licence and notice, and only when the project's [com.pafoid.skate.engine.project.Project.includeVideoExport] is on.
 */
object FfmpegBundle {
    const val TOOLS_DIR = "tools"
    const val FOLDER = "ffmpeg"
    const val SYSTEM_PROPERTY = "skate.ffmpegDir"
    const val LICENSE_FILE = "FFMPEG-COPYING.LGPLv2.1"
    const val NOTICE_FILE = "FFMPEG-NOTICE.txt"

    /** The build's platform folder for a desktop [target]; null for targets that never ship FFmpeg. */
    fun platform(target: ExportTarget): String? = when (target) {
        ExportTarget.WINDOWS -> "win64"
        ExportTarget.LINUX -> "linux64"
        ExportTarget.MACOS -> "macos"
        ExportTarget.ANDROID, ExportTarget.PACK_ONLY -> null
    }

    /** The platform folder for the machine this runs on; null when there is no build for it. */
    fun hostPlatform(os: String = System.getProperty("os.name").orEmpty()): String? = when {
        os.startsWith("windows", ignoreCase = true) -> "win64"
        os.startsWith("linux", ignoreCase = true) -> "linux64"
        os.startsWith("mac", ignoreCase = true) -> "macos"
        else -> null
    }

    fun executable(platform: String): String = if (platform == "win64") "ffmpeg.exe" else "ffmpeg"

    /** Every file a game ships for [platform], relative to the game's folder. */
    fun shippedFiles(platform: String): List<String> =
        listOf(executable(platform), LICENSE_FILE, NOTICE_FILE).map { "$TOOLS_DIR/$it" }

    /** True when [folder] holds the program and both notices for [platform]. */
    fun isComplete(folder: File, platform: String): Boolean =
        listOf(executable(platform), LICENSE_FILE, NOTICE_FILE).all { File(folder, it).isFile }

    /**
     * Searches `ffmpeg/<platform>` beside the game jars (the distribution's `lib`, or the root `build/libs` in a dev
     * run, as [GameJarLocator] finds them), then `<platform>` in the [SYSTEM_PROPERTY] folder.
     */
    fun locate(
        platform: String,
        editorCodeSource: File? = GameJarLocator.codeSourceOf(FfmpegBundle::class.java),
        systemProperty: String? = System.getProperty(SYSTEM_PROPERTY),
    ): FfmpegSearch {
        val searched = buildList {
            editorCodeSource?.let { add(File(GameJarLocator.besideEditor(it), "$FOLDER/$platform")) }
            systemProperty?.trim()?.takeIf { it.isNotEmpty() }?.let { add(File(it, platform)) }
        }.map { it.absoluteFile.normalize() }.distinct()
        return FfmpegSearch(searched.firstOrNull { isComplete(it, platform) }, searched)
    }

    /**
     * The program to run on [platform]: the one a game ships, in `tools` beside its jar (or beside the `app` folder a
     * Windows launcher keeps the jar in), else the build [locate] finds. Null when there is none.
     */
    fun program(
        platform: String,
        codeSource: File? = GameJarLocator.codeSourceOf(FfmpegBundle::class.java),
        systemProperty: String? = System.getProperty(SYSTEM_PROPERTY),
    ): File? {
        val jarFolder = codeSource?.takeIf { it.isFile }?.absoluteFile?.parentFile
        val gameFolder = if (jarFolder?.name == JPackageLauncher.APP_DIR) jarFolder.parentFile else jarFolder
        val shipped = gameFolder?.let { File(it, "$TOOLS_DIR/${executable(platform)}") }
        return shipped?.takeIf { it.isFile }
            ?: locate(platform, codeSource, systemProperty).folder?.let { File(it, executable(platform)) }
    }

    /** Copies [source]'s build into `<outputDir>/tools` and returns the files written. */
    fun copy(source: File, outputDir: File, platform: String): List<File> {
        val tools = File(outputDir, TOOLS_DIR).apply { mkdirs() }
        return listOf(executable(platform), LICENSE_FILE, NOTICE_FILE).map { name ->
            File(source, name).copyTo(File(tools, name), overwrite = true).also {
                if (name == executable(platform)) it.setExecutable(true, false)
            }
        }
    }

    /** Deletes what an earlier export with video export on left in [outputDir], so a game without it ships none. */
    fun removeShipped(outputDir: File) {
        val tools = File(outputDir, TOOLS_DIR)
        listOf("ffmpeg", "ffmpeg.exe", LICENSE_FILE, NOTICE_FILE).forEach { File(tools, it).delete() }
        if (tools.isDirectory && tools.list().isNullOrEmpty()) tools.delete()
    }
}
