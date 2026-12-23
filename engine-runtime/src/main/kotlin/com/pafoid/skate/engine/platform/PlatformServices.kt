package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.net.PeerNetwork

/**
 * Platform (store) services. Game code only talks to this interface; the Steam implementation is optional and
 * [NoOpPlatformServices] is used when Steam is absent. Calls must be made from the main thread; callbacks are
 * invoked from [update] on that same thread.
 */
interface PlatformServices {
    val name: String

    /** True when backed by a real platform (false for the local no-op fallback). */
    val isPlatformAvailable: Boolean

    /**
     * The name other players may see: the platform account's display name, or [NEUTRAL_PLAYER_NAME] without a platform.
     * Never the operating system's user name.
     */
    val localUserName: String

    val achievements: Achievements
    val stats: Stats
    val leaderboards: Leaderboards
    val richPresence: RichPresence
    val lobbies: Lobbies

    /** Peer-to-peer datagrams between platform users, or null when the platform has none. */
    val peerNetwork: PeerNetwork?

    /** Pumps platform callbacks; call once per frame. */
    fun update()

    fun shutdown()
}

/** The player name when nobody chose one. */
const val NEUTRAL_PLAYER_NAME = "Player"

interface Achievements {
    fun unlock(id: String): Boolean
    fun isUnlocked(id: String): Boolean
    fun clear(id: String): Boolean
}

interface Stats {
    fun getInt(name: String, default: Int = 0): Int
    fun setInt(name: String, value: Int): Boolean
    fun getFloat(name: String, default: Float = 0f): Float
    fun setFloat(name: String, value: Float): Boolean

    /** Persists changed stats/achievements. */
    fun store(): Boolean
}

/**
 * One downloaded leaderboard row. [name] is the player's platform name (empty when unknown), [details] the ints
 * uploaded with the score, [isMe] true for the local user.
 */
data class LeaderboardEntry(
    val rank: Int,
    val userId: Long,
    val score: Int,
    val name: String = "",
    val details: List<Int> = emptyList(),
    val isMe: Boolean = false,
)

enum class LeaderboardOrder { ASCENDING, DESCENDING }

/** How the platform shows scores; only used when the board is created on first use. */
enum class LeaderboardDisplay { NUMERIC, TIME_MILLISECONDS }

/** Which rows [Leaderboards.fetch] downloads: global ranks, or ranks relative to the local user's. */
enum class LeaderboardRange { GLOBAL, AROUND_USER }

/** A board by [name], created on first use with [order] and [display] (both are ignored once it exists). */
data class LeaderboardSpec(
    val name: String,
    val order: LeaderboardOrder = LeaderboardOrder.DESCENDING,
    val display: LeaderboardDisplay = LeaderboardDisplay.NUMERIC,
)

/**
 * What an upload did: [ok] false when the platform refused it or could not be reached; [changed] true when the board
 * kept the score (the player's new best); [rank] the player's global rank afterwards, 0 when unknown.
 */
data class LeaderboardUpload(val ok: Boolean, val changed: Boolean = false, val rank: Int = 0)

/** The platform's own leaderboards (Steam). The platform keeps each player's best score. */
interface Leaderboards {
    /** Uploads [score] with up to 64 [details] ints; keeps the player's best. */
    fun upload(
        board: LeaderboardSpec,
        score: Int,
        details: List<Int> = emptyList(),
        onDone: (LeaderboardUpload) -> Unit = {},
    )

    /**
     * The [rows]: global ranks (1-based) for [LeaderboardRange.GLOBAL], offsets from the local user's row (`-4..4`)
     * for [LeaderboardRange.AROUND_USER], which is empty when the user has no score. [onResult] receives null when
     * the board could not be found or reached.
     */
    fun fetch(
        board: LeaderboardSpec,
        range: LeaderboardRange,
        rows: IntRange,
        onResult: (List<LeaderboardEntry>?) -> Unit,
    )

    /** [onDone] receives true if the score was submitted. */
    fun submitScore(
        board: String,
        score: Int,
        order: LeaderboardOrder = LeaderboardOrder.DESCENDING,
        onDone: (Boolean) -> Unit = {},
    ) = upload(LeaderboardSpec(board, order), score) { onDone(it.ok) }

    /** Delivers up to [count] best entries (rank order); an empty list on failure. */
    fun fetchTop(
        board: String,
        count: Int,
        order: LeaderboardOrder = LeaderboardOrder.DESCENDING,
        onResult: (List<LeaderboardEntry>) -> Unit,
    ) = fetch(LeaderboardSpec(board, order), LeaderboardRange.GLOBAL, 1..count) { onResult(it.orEmpty()) }
}

interface RichPresence {
    fun set(key: String, value: String): Boolean
    fun clear()
}

enum class LobbyVisibility { PRIVATE, FRIENDS_ONLY, PUBLIC }

/** [maxMembers] is 0 if unknown. [data] is the lobby's data when [Lobbies.list] returned it, empty otherwise. */
data class LobbyInfo(
    val id: Long,
    val memberCount: Int,
    val maxMembers: Int,
    val data: Map<String, String> = emptyMap(),
)

interface Lobbies {
    val current: LobbyInfo?

    /** [onResult] receives the new lobby, or null on failure. [data] is set on the lobby before [onResult] runs. */
    fun create(
        maxMembers: Int,
        visibility: LobbyVisibility,
        data: Map<String, String> = emptyMap(),
        onResult: (LobbyInfo?) -> Unit,
    )

    /** [onResult] receives the joined lobby, or null on failure. */
    fun join(lobbyId: Long, onResult: (LobbyInfo?) -> Unit)

    fun leave()
    fun setData(key: String, value: String): Boolean
    fun getData(key: String): String?

    /** Finds this game's lobbies worldwide whose data equals every entry of [filters], with their data. */
    fun list(filters: Map<String, String> = emptyMap(), onResult: (List<LobbyInfo>) -> Unit)

    /** Opens the platform's invite-friends dialog for the current lobby; false without a lobby or a dialog. */
    fun openInviteDialog(): Boolean

    /**
     * Called (from [PlatformServices.update]) with a lobby id when the local user accepts an invite or joins a friend
     * through the platform's UI while the game runs. Null for none.
     */
    var onJoinRequest: ((lobbyId: Long) -> Unit)?
}

/** Launch arguments the platform passes to the game. */
object PlatformLaunch {
    /** The lobby of `+connect_lobby <id>`, which Steam adds when an invite starts the game; null without one. */
    fun connectLobby(args: List<String>): Long? {
        val i = args.indexOf("+connect_lobby")
        return if (i < 0) null else args.getOrNull(i + 1)?.toLongOrNull()?.takeIf { it != 0L }
    }
}
