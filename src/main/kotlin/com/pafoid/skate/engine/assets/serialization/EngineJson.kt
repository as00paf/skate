package com.pafoid.skate.engine.assets.serialization

import kotlinx.serialization.json.Json

/** The engine's shared JSON settings for files on disk; take it as a default parameter instead of building a new one. */
val engineJson: Json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}
