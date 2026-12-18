package com.pafoid.skate.engine.net.session

/**
 * A player in the session. [id] is [HOST_ID] for the host; [ready] and [data] are written by the player and relayed by
 * the host.
 */
data class NetPlayer(
    val id: Int,
    val name: String,
    val isLocal: Boolean,
    val isHost: Boolean,
    val pingMs: Int,
    val ready: Boolean,
    val data: Map<String, Any?>,
)
