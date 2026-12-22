package com.pafoid.skate.engine.platform

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class FileBrowserTest {
    private val file = File("My Videos", "clip one.avi")

    @Test
    fun Reveal_SelectsTheFile_WhereTheBrowserCan() {
        assertEquals(listOf("explorer.exe", "/select,", file.path), FileBrowser.command(file, "Windows 11"))
        assertEquals(listOf("open", "-R", file.path), FileBrowser.command(file, "Mac OS X"))
    }

    @Test
    fun Reveal_OpensTheFolder_OnLinux() {
        assertEquals(listOf("xdg-open", file.absoluteFile.parent), FileBrowser.command(file, "Linux"))
    }
}
