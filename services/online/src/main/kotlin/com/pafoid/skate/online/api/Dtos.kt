package com.pafoid.skate.online.api

import kotlinx.serialization.Serializable

// Request and response bodies of /v1 (docs/online-service.md, "Routes"). The engine's client keeps its own copies; the
// golden bodies in src/test/resources/api keep both sides in step.

@Serializable
data class InstallRequest(val gameId: String, val name: String)

@Serializable
data class InstallResponse(val installId: String, val token: String, val name: String)

@Serializable
data class NameRequest(val name: String)

@Serializable
data class NameResponse(val name: String)

@Serializable
data class BoardBody(val id: String, val order: String, val minScore: Long, val maxScore: Long, val display: String)

@Serializable
data class BoardsResponse(val boards: List<BoardBody>)

@Serializable
data class ScoreRequest(val score: Long, val details: List<Int> = emptyList())

@Serializable
data class ScoreResponse(val rank: Int, val best: Long, val improved: Boolean)

@Serializable
data class EntryBody(val rank: Int, val name: String, val score: Long, val details: List<Int>, val isMe: Boolean)

@Serializable
data class EntriesResponse(val entries: List<EntryBody>)

@Serializable
data class CodeRegisterRequest(
    val port: Int,
    val protocol: Int,
    val lanAddresses: List<String> = emptyList(),
    val code: String? = null,
)

@Serializable
data class CodeRegisterResponse(val code: String, val publicAddress: String, val ttlS: Int)

@Serializable
data class CodeLookupResponse(
    val publicAddress: String,
    val port: Int,
    val protocol: Int,
    val lanAddresses: List<String>,
    val yourAddress: String,
)

@Serializable
data class AddressResponse(val yourAddress: String)

@Serializable
data class BoardUpsertRequest(val order: String, val minScore: Long, val maxScore: Long, val display: String = "number")

/** How many scores `DELETE /admin/games/{g}/boards/{b}/scores` deleted. */
@Serializable
data class ClearScoresResponse(val cleared: Int)

/** Bans or unbans an install, an IP, or both. */
@Serializable
data class BanRequest(val installId: String? = null, val ip: String? = null, val banned: Boolean = true)

@Serializable
data class ErrorResponse(val error: String)
