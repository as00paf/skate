package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.Json

/** Take it as a default parameter instead of building a new one. */
val engineJson: Json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/** For input that adds fields freely (third-party files, catalogs, reports); otherwise the default [Json]. */
val lenientJson: Json = Json { ignoreUnknownKeys = true }

/** Human-readable output with the default [Json] settings otherwise. */
val prettyJson: Json = Json { prettyPrint = true }
