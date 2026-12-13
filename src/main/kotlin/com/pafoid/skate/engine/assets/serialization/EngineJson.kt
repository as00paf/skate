package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.Json

/** Take it as a default parameter instead of building a new one. */
val engineJson: Json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}
