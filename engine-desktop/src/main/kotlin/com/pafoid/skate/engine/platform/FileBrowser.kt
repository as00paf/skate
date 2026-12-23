package com.pafoid.skate.engine.platform

import java.io.File
import java.io.IOException
import java.net.URI

/** The desktop's file browser (Explorer, Finder, the Linux file manager). */
object FileBrowser {
    /** Opens the folder of the `file:` [uri], with the file selected where the browser can. */
    @Throws(IOException::class)
    fun reveal(uri: URI) {
        ProcessBuilder(command(File(uri), System.getProperty("os.name").orEmpty())).start()
    }

    internal fun command(file: File, os: String): List<String> = when {
        os.startsWith("windows", ignoreCase = true) -> listOf("explorer.exe", "/select,", file.path)
        os.startsWith("mac", ignoreCase = true) -> listOf("open", "-R", file.path)
        else -> listOf("xdg-open", file.absoluteFile.parent)
    }
}
