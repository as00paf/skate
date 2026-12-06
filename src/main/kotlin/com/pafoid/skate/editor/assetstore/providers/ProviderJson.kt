package com.pafoid.skate.editor.assetstore.providers

import com.pafoid.skate.editor.assetstore.HttpResult
import com.pafoid.skate.editor.assetstore.StoreHttp
import com.pafoid.skate.editor.assetstore.StoreHttpException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** The default parser handed to the store providers: their APIs and catalogs add fields freely. */
val storeJson: Json = Json { ignoreUnknownKeys = true }

/** GETs [url]; a non-2xx status throws [StoreHttpException] with [httpError]'s message. */
internal fun StoreHttp.getOk(url: String, httpError: (HttpResult) -> String): HttpResult {
    val result = get(url)
    if (!result.isSuccess) throw StoreHttpException(result.status, httpError(result))
    return result
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

/** The string elements of [key]'s array; other elements are skipped, a missing array is empty. */
internal fun JsonObject.strings(key: String): List<String> =
    array(key).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
