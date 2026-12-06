package com.pafoid.skate.game

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.assets.pack.EmbeddedPack
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import java.io.File

/**
 * Locates and reads the exported game's packed data (`game.bin`, AST-07). The game can be started from anywhere
 * (`run-game.bat`, a double-clicked jar, `java -jar` from another folder, `gradlew runGame`), so the pack is looked
 * up in this order:
 * 1. `-Dskate.bin=<path>` when set. It is then the only candidate, so a wrong path fails loudly instead of silently
 *    loading another pack.
 * 2. The running jar itself, when the export packed the data inside it (AST-43, [EmbeddedPack]).
 * 3. The folder of the running game jar (exports put `game.bin` next to `skate-game.jar`). When running from a
 *    classes directory (IDE/Gradle in development) there is no jar folder and this step is skipped.
 * 4. The working directory.
 */
object GameBin {
    /** System property that overrides the pack location: `-Dskate.bin=<path>`. */
    const val PATH_PROPERTY = "skate.bin"

    /**
     * Folder for the player's `game.settings.json` when the pack is inside the jar: `-Dskate.home=<dir>` (the exe
     * passes its own folder, AST-43), else the jar's folder.
     */
    const val HOME_PROPERTY = "skate.home"

    /**
     * A located pack: the file it was found in (a `game.bin`, or the game jar for an embedded pack), the folder that
     * holds the player's `game.settings.json` ([dir]) and a [source] that reads only the ranges asked for (AST-40).
     * [settingsDefaults] is the export's `game.settings.json` carried in the jar (null for a loose pack, whose
     * defaults are the file in [dir]); [debug] is a Debug export's flag. [bytes] reads the whole pack, for tools and
     * tests that want it all.
     */
    class Pack(
        val file: File,
        val source: FileChannelPackSource,
        val dir: File = file.absoluteFile.parentFile,
        val settingsDefaults: String? = null,
        val debug: Boolean = false,
    ) : java.io.Closeable {
        val bytes: ByteArray by lazy { source.read(0, Math.toIntExact(source.size)) }
        override fun close() = source.close()
    }

    /** Where the pack is looked for, in order, without duplicates. */
    fun candidates(
        override: String? = System.getProperty(PATH_PROPERTY),
        codeSource: File? = runningCodeSource(),
        workingDir: File = File("").absoluteFile,
    ): List<File> {
        override?.takeIf { it.isNotBlank() }?.let { return listOf(File(it).absoluteFile) }
        val jarDir = codeSource?.takeIf { it.isFile }?.absoluteFile?.parentFile
        return listOfNotNull(jarDir, workingDir).map { File(it, AssetsPacker.BIN_FILE).absoluteFile }.distinct()
    }

    /** The first existing candidate, or null. */
    fun resolve(candidates: List<File> = candidates()): File? = candidates.firstOrNull { it.isFile }

    /**
     * Reads the pack inside [embeddedIn] (the running jar; null when `-Dskate.bin` is set) when it carries one, else
     * the first existing candidate, or logs every searched path as a game error and returns null.
     */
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

    /** The pack inside [jar], or null when the jar carries none; throws when its index is broken. */
    fun readEmbedded(jar: File, home: String? = null): Pack? {
        val index = EmbeddedPack.index(jar) ?: return null
        val dir = home?.takeIf { it.isNotBlank() }?.let { File(it).absoluteFile } ?: jar.absoluteFile.parentFile
        val settings = EmbeddedPack.entry(jar, EmbeddedPack.SETTINGS)?.toString(Charsets.UTF_8)
        return Pack(jar, EmbeddedPack.open(jar, index), dir, settings, index.debug)
    }

    /** The jar (or classes directory) this game was loaded from, or null when the JVM does not say. */
    fun runningCodeSource(): File? =
        runCatching { File(GameBin::class.java.protectionDomain.codeSource.location.toURI()) }.getOrNull()
}
