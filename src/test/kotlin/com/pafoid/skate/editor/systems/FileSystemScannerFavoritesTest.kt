package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class FileSystemScannerFavoritesTest {
    @TempDir
    lateinit var dir: File

    private fun scanner(): FileSystemScanner {
        val projects = mockk<ProjectManager>(relaxed = true)
        every { projects.getProjectDirectory() } returns dir
        return FileSystemScanner(projects, mockk<LoggerService>(relaxed = true), Serializer())
    }

    @Test
    fun ToggledFavorite_IsSavedInTheEditorFolder_AndReloaded() {
        scanner().toggleFavorite("a.png")

        assertTrue(favoritesFile(dir).isFile)
        assertEquals(setOf("a.png"), scanner().favorites)
    }

    @Test
    fun LegacyRootFile_IsReadThenReplacedOnTheNextSave() {
        val legacy = File(dir, ".favorites.json").apply { writeText(Serializer().encode(listOf("old.png"))) }
        val scanner = scanner()
        assertEquals(setOf("old.png"), scanner.favorites)

        scanner.toggleFavorite("new.png")

        assertFalse(legacy.exists())
        assertEquals(setOf("old.png", "new.png"), scanner().favorites)
    }
}
