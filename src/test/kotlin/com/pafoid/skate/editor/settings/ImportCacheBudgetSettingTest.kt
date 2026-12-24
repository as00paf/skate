package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.savedEditorSettings
import com.pafoid.skate.engine.assets.cooked.ImportCache
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ImportCacheBudgetSettingTest {
    @TempDir
    lateinit var dir: File

    private val file get() = File(dir, "editor.config")

    private fun manager() =
        EditorSettingsManager(Serializer(), EventSystem(), mockk(relaxed = true), mockk(relaxed = true), file)

    @Test
    fun Budget_DefaultsToTheCachesOwn_AlsoWithoutASettingsFile() {
        assertEquals(ImportCache.DEFAULT_MAX_BYTES, EditorSettings().importCacheMaxBytes)
        assertEquals(ImportCache.DEFAULT_MAX_BYTES, savedEditorSettings(Serializer(), file).importCacheMaxBytes)
        file.writeText("not json")
        assertEquals(ImportCache.DEFAULT_MAX_BYTES, savedEditorSettings(Serializer(), file).importCacheMaxBytes)
    }

    @Test
    fun Budget_IsSaved_ClampedAndReadByTheCommandLine() {
        manager().update { it.copy(importCacheMaxGb = 5f) }
        assertEquals(5L shl 30, savedEditorSettings(Serializer(), file).importCacheMaxBytes)
        manager().update { it.copy(importCacheMaxGb = -1f) }
        assertEquals(EditorSettings.MIN_IMPORT_CACHE_GB, savedEditorSettings(Serializer(), file).importCacheMaxGb)
    }
}
