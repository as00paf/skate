package com.pafoid.skate.editor.assetstore.providers

import com.pafoid.skate.editor.assetstore.FakeStoreHttp
import com.pafoid.skate.editor.assetstore.StoreHttpException
import com.pafoid.skate.editor.assetstore.providers.catalog.CatalogPack
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ProviderJsonTest {
    private val doc = storeJson.parseToJsonElement(
        """{"s":"x","n":42,"big":12345678901,"o":{"k":"v"},"tags":["a",1,{"no":true},null,"b"],"bad":{"x":1}}"""
    ).jsonObject

    @Test
    fun ProviderJson_AccessorsReadPrimitivesAndReturnNullOnMissingOrWrongShape() {
        assertEquals("x", doc.string("s"))
        assertEquals(42, doc.int("n"))
        assertEquals(12345678901L, doc.long("big"))
        assertEquals("v", doc.obj("o")?.string("k"))
        assertNull(doc.string("missing"))
        assertNull(doc.string("bad"))
        assertNull(doc.obj("s"))
        assertNull(doc.array("o"))
    }

    @Test
    fun ProviderJson_StringsSkipsNonPrimitiveAndNullElements() {
        assertEquals(listOf("a", "1", "b"), doc.strings("tags"))
        assertEquals(emptyList<String>(), doc.strings("missing"))
    }

    @Test
    fun ProviderJson_GetOkReturnsSuccessAndThrowsWithTheCallersMessage() {
        val http = FakeStoreHttp().route("https://x/ok", "{}")
        assertEquals("{}", http.getOk("https://x/ok") { "unused" }.text)
        val e = assertThrows<StoreHttpException> { http.getOk("https://x/missing") { "Test HTTP ${it.status}" } }
        assertEquals(404, e.status)
        assertEquals("Test HTTP 404", e.message)
    }

    @Test
    fun ProviderJson_StoreJsonIgnoresUnknownKeys() {
        val pack = storeJson.decodeFromString(
            CatalogPack.serializer(),
            """{"id":"p","title":"P","pageUrl":"https://x","extra":1}""",
        )
        assertEquals("p", pack.id)
    }
}
