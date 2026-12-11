package com.pafoid.skate.engine.assets.loaders

/**
 * A model decoded on a worker (AST-47): its parts plus every material texture already decoded, so building it on the
 * main thread only creates VAOs and GPU textures. Hand it to a build or a discard, exactly once.
 */
interface DecodedModel {
    val path: String
}
