package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.utils.ExportDetail
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ExportDetailTextTest {
    @Test
    fun English_ResolvesTheDetailKey_WithoutArgs() {
        val text = ExportDetailText.english(ExportDetail.ANDROID_BUNDLE_DEBUG_KEYSTORE)
        assertNotNull(text)
        assertTrue(text.contains("debug keystore"), text)
    }

    @Test
    fun English_FillsTheArgs() {
        assertEquals("System error: disk full", ExportDetailText.english(ExportDetail.IO_FAILURE, listOf("disk full")))
    }

    @Test
    fun English_CoversEveryDetail() {
        val missing = ExportDetail.entries.filter { ExportDetailText.english(it) == null }
        assertEquals(emptyList<ExportDetail>(), missing)
    }
}
