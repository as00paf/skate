package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.OsmHttp
import com.pafoid.skate.editor.assetstore.CancelToken
import com.pafoid.skate.editor.assetstore.StoreHttpException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** A search hit: its display name, position and, when Nominatim gives one, its bounding box. */
data class PlaceHit(val name: String, val point: GeoPoint, val box: GeoBox?)

/**
 * The city dialog's place search (AST-17 §3, EDT-71) on Nominatim. Its usage policy is kept in code: the stable
 * User-Agent of [OsmHttp], a search only when the user asks (no type-ahead), and at most one request per
 * [MIN_INTERVAL_MS] ([canSearch]). Run [search] on a worker.
 */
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

        private val json = Json { ignoreUnknownKeys = true }

        /** The hits of a `format=jsonv2` response; entries without a valid position are skipped. */
        fun parse(text: String): List<PlaceHit> = runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull().orEmpty().mapNotNull { e ->
            val o = runCatching { e.jsonObject }.getOrNull() ?: return@mapNotNull null
            val lat = o["lat"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
            val lon = o["lon"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
            val point = GeoPoint(lat, lon).takeIf { it.isValid } ?: return@mapNotNull null
            // boundingbox = [south, north, west, east] as strings
            val bb = runCatching { o["boundingbox"]?.jsonArray?.map { it.jsonPrimitive.content.toDouble() } }.getOrNull()
            val box = bb?.takeIf { it.size == 4 }?.let { runCatching { GeoBox(it[0], it[2], it[1], it[3]) }.getOrNull() }
            PlaceHit(o["display_name"]?.jsonPrimitive?.contentOrNull ?: o["name"]?.jsonPrimitive?.contentOrNull ?: "$lat, $lon", point, box)
        }
    }
}
