package com.pafoid.skate.engine.utils

import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap

/**
 * Temporary folders deleted with all they hold when the program ends. `File.deleteOnExit` is not enough for a folder:
 * it leaves one that still holds a subfolder. A killed program leaves them.
 */
object TemporaryFolders {
    private val folders: MutableSet<File> = ConcurrentHashMap.newKeySet()

    init {
        Runtime.getRuntime().addShutdownHook(Thread { folders.forEach(File::deleteRecursively) })
    }

    fun create(prefix: String): File = Files.createTempDirectory(prefix).toFile().also(folders::add)
}
