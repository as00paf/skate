package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** The content of a primitive (a number reads as its text); null for a JSON null, an object or an array. */
fun JsonElement?.textOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

/**
 * Lenient reads of untyped JSON, like the accessors below: null for a missing key, a JSON null or a value of another
 * kind, never an exception. A read that must fail on a mistyped value uses kotlinx's `jsonPrimitive.int` instead.
 */
fun JsonObject.string(key: String): String? = this[key].textOrNull()

fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

fun JsonObject.float(key: String): Float? = (this[key] as? JsonPrimitive)?.floatOrNull

fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.array(key: String): JsonArray? = this[key] as? JsonArray

/** The primitive items of an array as text; empty when [key] is not an array. */
fun JsonObject.strings(key: String): List<String> = array(key).orEmpty().mapNotNull { it.textOrNull() }
