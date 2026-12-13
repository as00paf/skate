package com.pafoid.skate.engine.assets.loaders

/** Decoded on a worker with every material texture, so the main thread only uploads. Build or discard it exactly once. */
interface DecodedModel {
    val path: String
}
