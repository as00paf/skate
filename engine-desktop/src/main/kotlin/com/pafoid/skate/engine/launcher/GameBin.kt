package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.utils.AssetsPacker
import java.io.Closeable
import java.io.File

/**
 * The game can start from anywhere (`run-game.bat`, a double-clicked jar, `java -jar` from another folder), so the
 * pack is looked up in order: `-Dskate.bin` (then the only candidate, so a wrong path fails loudly), the running jar
 * itself, the running jar's folder (skipped from a classes directory), the working directory.
 */
object GameBin {
    const val PATH_PROPERTY = "skate.bin"

    /** Folder for the player's `game.settings.json` when the pack is inside the jar; else the jar's folder. */
    const val HOME_PROPERTY = "skate.home"

    /**
     * [source] reads only the ranges asked for. [settingsDefaults] is the export's `game.settings.json` carried in the
     * jar (null for a loose pack, whose defaults are the file in [dir]).
     */
    class Pack(
        val file: File,
        val source: FileChannelPackSource,
        val dir: File = file.absoluteFile.parentFile,
        val settingsDefaults: String? = null,
        val debug: Boolean = false,
    ) : Closeable {
        val bytes: ByteArray by lazy { source.read(0, Math.toIntExact(source.size)) }
        override fun close() = source.close()
    }

    /** In order, without duplicates. */
    fun candidates(
        override: String? = System.getProperty(PATH_PROPERTY),
        codeSource: File? = runningCodeSource(),
        workingDir: File = File("").absoluteFile,
    ): List<File> {
        override?.takeIf { it.isNotBlank() }?.let { return listOf(File(it).absoluteFile) }
        val jarDir = codeSource?.takeIf { it.isFile }?.absoluteFile?.parentFile
        return listOfNotNull(jarDir, workingDir).map { File(it, AssetsPacker.BIN_FILE).absoluteFile }.distinct()
    }

    fun resolve(candidates: List<File> = candidates()): File? = candidates.firstOrNull { it.isFile }

    /** [embeddedIn] is null when `-Dskate.bin` is set. Logs every searched path as a game error when nothing is found. */
    fun read(
        logger: LoggerService,
        candidates: List<File> = candidates(),
        embeddedIn: File? = if (System.getProperty(PATH_PROPERTY).isNullOrBlank()) runningCodeSource() else null,
        home: String? = System.getProperty(HOME_PROPERTY),
    ): Pack? {
        if (embeddedIn != null && embeddedIn.isFile) {
            val embedded = runCatching { readEmbedded(embeddedIn, home) }
                .onFailure { logger.logError("Could not read the game data inside ${embeddedIn.path}", it, source = "game") }
            if (embedded.isFailure) return null
            embedded.getOrNull()?.let { return it }
        }
        val file = resolve(candidates)
        if (file == null) {
            logger.logGame(
                "Game data (${AssetsPacker.BIN_FILE}) not found. Searched: ${candidates.joinToString { it.path }}. " +
                    "Keep it next to the game jar or pass -D$PATH_PROPERTY=<path>.",
                LoggerService.LogLevel.ERROR,
            )
            return null
        }
        return runCatching { Pack(file, FileChannelPackSource(file)) }
            .onFailure { logger.logError("Could not read game data ${file.path}", it, source = "game") }
            .getOrNull()
    }

    /** Throws when its index is broken. */
    fun readEmbedded(jar: File, home: String? = null): Pack? {
        val index = EmbeddedPack.index(jar) ?: return null
        val dir = home?.takeIf { it.isNotBlank() }?.let { File(it).absoluteFile } ?: jar.absoluteFile.parentFile
        val settings = EmbeddedPack.entry(jar, EmbeddedPack.SETTINGS)?.toString(Charsets.UTF_8)
        return Pack(jar, EmbeddedPack.open(jar, index), dir, settings, index.debug)
    }

    /** Null when the JVM does not say. */
    fun runningCodeSource(): File? =
        runCatching { File(GameBin::class.java.protectionDomain.codeSource.location.toURI()) }.getOrNull()
}
