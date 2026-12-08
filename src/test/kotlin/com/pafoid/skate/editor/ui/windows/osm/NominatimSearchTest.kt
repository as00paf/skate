package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.OsmHttp
import com.pafoid.skate.editor.assetstore.HttpResult
import com.pafoid.skate.editor.assetstore.StoreHttpException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** EDT-71: the place search on Nominatim, with a fake HTTP (no sockets) and a fake clock. */
class NominatimSearchTest {
    private val response = """
        [
          {"lat":"48.8530","lon":"2.3690","display_name":"Place de la Bastille, Paris, France","boundingbox":["48.8520","48.8540","2.3680","2.3700"]},
          {"lat":"bad","lon":"2.0","display_name":"skipped"},
          {"lat":"45.0","lon":"5.0","name":"No box"}
        ]
    """.trimIndent()

    @Test
    fun parse_ReadsNamePositionAndBox() {
        val hits = NominatimSearch.parse(response)
        assertEquals(2, hits.size)
        val bastille = hits[0]
        assertEquals("Place de la Bastille, Paris, France", bastille.name)
        assertEquals(48.853, bastille.point.lat, 1e-9)
        assertEquals(48.852, bastille.box!!.south, 1e-9); assertEquals(48.854, bastille.box!!.north, 1e-9)
        assertEquals(2.368, bastille.box!!.west, 1e-9); assertEquals(2.370, bastille.box!!.east, 1e-9)
        assertEquals("No box", hits[1].name)
        assertNull(hits[1].box)
        assertEquals(emptyList<PlaceHit>(), NominatimSearch.parse("not json"))
    }

    @Test
    fun search_SendsTheUserAgent_EncodesTheQuery_AndWaitsASecondBetweenSearches() {
        val urls = ArrayList<String>()
        val headers = ArrayList<Map<String, String>>()
        var now = 10_000L
        val http = OsmHttp { url, h, _ -> urls += url; headers += h; HttpResult(200, response.toByteArray()) }
        val search = NominatimSearch(http, clock = { now })

        assertEquals(2, search.search("Place de la Bastille", "fr").size)
        assertTrue(urls.single().contains("q=Place+de+la+Bastille"), urls.single())
        assertTrue(urls.single().contains("format=jsonv2") && urls.single().contains("limit=5"))
        assertEquals(OsmHttp.USER_AGENT, headers.single()["User-Agent"])
        assertEquals("fr", headers.single()["Accept-Language"])

        assertTrue(!search.canSearch())
        assertThrows<StoreHttpException> { search.search("again") }
        assertEquals(1, urls.size, "no request sent too soon")
        now += NominatimSearch.MIN_INTERVAL_MS
        search.search("again")
        assertEquals(2, urls.size)
        assertEquals(emptyList<PlaceHit>(), search.search("   "), "blank: nothing sent")
    }

    @Test
    fun search_HttpErrors_Throw() {
        val search = NominatimSearch({ _, _, _ -> HttpResult(503, ByteArray(0)) })
        assertThrows<StoreHttpException> { search.search("x") }
    }
}
