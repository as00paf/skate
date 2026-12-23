package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.OsmHttp
import com.pafoid.skate.editor.assetstore.CancelToken
import com.pafoid.skate.editor.assetstore.StoreHttpException
import com.pafoid.skate.engine.assets.serialization.lenientJson
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.strings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class PlaceHit(val name: String, val point: GeoPoint, val box: GeoBox?)

class NominatimSearch(
    private val http: OsmHttp,
    private val endpoint: String = DEFAULT_ENDPOINT,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    private var last = Long.MIN_VALUE / 2

    fun canSearch(): Boolean = clock() - last >= MIN_INTERVAL_MS

    /** Up to [LIMIT] places matching [query]; throws [StoreHttpException] on HTTP errors or when asked too soon. */
    fun search(query: String, language: String = "en", cancel: CancelToken = CancelToken()): List<PlaceHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        if (!canSearch()) throw StoreHttpException(429, "Wait a second between searches")
        last = clock()
        val url = "$endpoint?format=jsonv2&limit=$LIMIT&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8)
        val result = http.get(url, OsmHttp.headers("Accept" to "application/json", "Accept-Language" to language), cancel)
        if (!result.isSuccess) throw StoreHttpException(result.status, "Nominatim: HTTP ${result.status}")
        return parse(result.text)
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://nominatim.openstreetmap.org/search"
        const val MIN_INTERVAL_MS = 1000L
        const val LIMIT = 5

        fun parse(text: String): List<PlaceHit> = runCatching { lenientJson.parseToJsonElement(text).jsonArray }.getOrNull().orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val lat = o.string("lat")?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = o.string("lon")?.toDoubleOrNull() ?: return@mapNotNull null
            val point = GeoPoint(lat, lon).takeIf { it.isValid } ?: return@mapNotNull null
            val sides = o.strings("boundingbox").mapNotNull { it.toDoubleOrNull() }
            val box = sides.takeIf { it.size == 4 }?.let(::boxOf)
            PlaceHit(o.string("display_name") ?: o.string("name") ?: "$lat, $lon", point, box)
        }

        private fun boxOf(southNorthWestEast: List<Double>): GeoBox? = runCatching {
            GeoBox(
                south = southNorthWestEast[0],
                west = southNorthWestEast[2],
                north = southNorthWestEast[1],
                east = southNorthWestEast[3],
            )
        }.getOrNull()
    }
}
