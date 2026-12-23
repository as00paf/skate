package com.pafoid.skate.engine.net.online

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.net.URI

@Serializable
enum class BoardOrder {
    /** Lower is better: times. */
    @SerialName("ascending")
    ASCENDING,

    /** Higher is better: points. */
    @SerialName("descending")
    DESCENDING,
}

@Serializable
enum class BoardDisplay {
    @SerialName("number")
    NUMBER,

    /** The score is a time in milliseconds. */
    @SerialName("timeMs")
    TIME_MS,
}

/**
 * One leaderboard the game declares. The service accepts only declared boards, with scores in
 * [minScore]..[maxScore]; `skate online sync-boards` sends these declarations to it.
 */
@Serializable
data class OnlineBoard(
    val id: String = "",
    val order: BoardOrder = BoardOrder.DESCENDING,
    val minScore: Long = 0,
    val maxScore: Long = Int.MAX_VALUE.toLong(),
    val display: BoardDisplay = BoardDisplay.NUMBER,
) {
    fun accepts(score: Long): Boolean = score in minScore..maxScore

    /** True when [a] ranks before [b]; ties keep the earlier score first, so callers compare times separately. */
    fun better(a: Long, b: Long): Boolean = if (order == BoardOrder.ASCENDING) a < b else a > b
}

/** Where `ctx.leaderboards` keeps scores. */
@Serializable
enum class LeaderboardBackend {
    /** The Skate online service (the local board when it is not configured or not reachable). */
    @SerialName("service")
    SERVICE,

    /**
     * Steam's leaderboards when Steam runs (a board per declared id, created on first use), so Steam players have
     * their own boards; builds without Steam (DRM-free, Android) keep using the service.
     */
    @SerialName("steam")
    STEAM,
}

enum class OnlineSettingsIssue {
    SERVICE_URL_INVALID,
    GAME_ID_INVALID,
    BOARD_ID_INVALID,
    BOARD_ID_DUPLICATE,
    BOARD_BOUNDS_INVALID,
}

/**
 * The project's Online settings: the Skate online service's public URL (not a secret), the game's id on it, and its
 * leaderboards. A blank [serviceUrl] keeps every leaderboard local. [leaderboardBackend] [LeaderboardBackend.STEAM]
 * keeps the scores of Steam runs on Steam's boards instead.
 */
@Serializable
data class OnlineSettings(
    val serviceUrl: String = "",
    val gameId: String = "",
    val leaderboards: List<OnlineBoard> = emptyList(),
    val leaderboardBackend: LeaderboardBackend = LeaderboardBackend.SERVICE,
) {
    val usesService: Boolean get() = serviceUrl.isNotBlank() && gameId.isNotBlank() && issues().none { it in BLOCKING }

    /** The service and game an install token belongs to; the service refuses it for any other game. */
    val serviceKey: String get() = "${serviceUrl.trim().trimEnd('/')}/games/$gameId"

    fun board(id: String): OnlineBoard? = leaderboards.firstOrNull { it.id == id }

    /** Problems in a stable order; empty when the settings are usable. */
    fun issues(): List<OnlineSettingsIssue> = buildList {
        if (serviceUrl.isNotBlank() && !isValidServiceUrl(serviceUrl)) add(OnlineSettingsIssue.SERVICE_URL_INVALID)
        val gameIdInvalid = if (gameId.isEmpty()) serviceUrl.isNotBlank() else !isValidOnlineId(gameId)
        if (gameIdInvalid) add(OnlineSettingsIssue.GAME_ID_INVALID)
        if (leaderboards.any { !isValidOnlineId(it.id) }) add(OnlineSettingsIssue.BOARD_ID_INVALID)
        if (leaderboards.map { it.id }.let { it.size != it.toSet().size }) add(OnlineSettingsIssue.BOARD_ID_DUPLICATE)
        if (leaderboards.any { it.minScore > it.maxScore }) add(OnlineSettingsIssue.BOARD_BOUNDS_INVALID)
    }
}

private val BLOCKING = setOf(OnlineSettingsIssue.SERVICE_URL_INVALID, OnlineSettingsIssue.GAME_ID_INVALID)

private val ONLINE_ID = Regex("[A-Za-z0-9._-]{1,64}")

/** Game and board ids as the service accepts them: letters, digits and `. _ -`, at most 64. */
fun isValidOnlineId(id: String): Boolean = ONLINE_ID.matches(id)

fun isValidServiceUrl(url: String): Boolean {
    val u = runCatching { URI(url.trim()) }.getOrNull() ?: return false
    return (u.scheme == "https" || u.scheme == "http") && !u.host.isNullOrEmpty() && u.query == null
}

/**
 * The open project's Online settings and the folder of the player's online files (identity, local boards):
 * set when a project opens, like `NetSettings`. A null [dataDirectory] keeps nothing on disk.
 */
object OnlineConfig {
    @Volatile
    var settings: OnlineSettings = OnlineSettings()

    @Volatile
    var dataDirectory: File? = null
}
