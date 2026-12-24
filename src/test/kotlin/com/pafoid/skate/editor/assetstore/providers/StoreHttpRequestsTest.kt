package com.pafoid.skate.editor.assetstore.providers

import com.pafoid.skate.editor.assetstore.FakeStoreHttp
import com.pafoid.skate.editor.assetstore.StoreHttpException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class StoreHttpRequestsTest {
    @Test
    fun StoreHttpRequests_GetOkReturnsSuccessAndThrowsWithTheCallersMessage() {
        val http = FakeStoreHttp().route("https://x/ok", "{}")
        assertEquals("{}", http.getOk("https://x/ok") { "unused" }.text)
        val e = assertThrows<StoreHttpException> { http.getOk("https://x/missing") { "Test HTTP ${it.status}" } }
        assertEquals(404, e.status)
        assertEquals("Test HTTP 404", e.message)
    }
}
