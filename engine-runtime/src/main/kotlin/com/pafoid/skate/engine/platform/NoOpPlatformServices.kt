package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.net.PeerNetwork
import java.io.File

/**
 * Fallback used when no platform is present. Achievements, stats and the leaderboard live in memory for the
 * session so game logic behaves the same with and without Steam; lobbies and peer networking are unavailable.
 * Callbacks are deferred to [update] to match the real backends.
 */
class NoOpPlatformServices(override val localUserName: String = System.getProperty("user.name") ?: "Player") : PlatformServices {
    private val deferred = ArrayDeque<() -> Unit>()

    override val name = "None"
    override val isPlatformAvailable = false

    override val achievements = object : Achievements {
        private val unlocked = HashSet<String>()
        override fun unlock(id: String) = unlocked.add(id).let { true }
        override fun isUnlocked(id: String) = id in unlocked
        override fun clear(id: String) = unlocked.remove(id)
    }

    override val stats = object : Stats {
        private val ints = HashMap<String, Int>()
        private val floats = HashMap<String, Float>()
        override fun getInt(name: String, default: Int) = ints[name] ?: default
        override fun setInt(name: String, value: Int) = true.also { ints[name] = value }
        override fun getFloat(name: String, default: Float) = floats[name] ?: default
        override fun setFloat(name: String, value: Float) = true.also { floats[name] = value }
        override fun store() = true
    }

    /** Every score is kept and every row is the local user's; [LeaderboardRange.AROUND_USER] centres on its best. */
    override val leaderboards = object : Leaderboards {
        private val boards = HashMap<String, MutableList<Pair<Int, List<Int>>>>()

        private fun sorted(board: LeaderboardSpec): List<Pair<Int, List<Int>>> {
            val rows = boards[board.name].orEmpty()
            return if (board.order == LeaderboardOrder.DESCENDING) {
                rows.sortedByDescending { it.first }
            } else {
                rows.sortedBy { it.first }
            }
        }

        override fun upload(
            board: LeaderboardSpec,
            score: Int,
            details: List<Int>,
            onDone: (LeaderboardUpload) -> Unit,
        ) {
            val row = score to details
            val best = sorted(board).firstOrNull()?.first
            val changed = best == null || if (board.order == LeaderboardOrder.DESCENDING) score > best else score < best
            boards.getOrPut(board.name) { mutableListOf() } += row
            val rank = sorted(board).indexOfFirst { it === row } + 1
            deferred += { onDone(LeaderboardUpload(true, changed, rank)) }
        }

        override fun fetch(
            board: LeaderboardSpec,
            range: LeaderboardRange,
            rows: IntRange,
            onResult: (List<LeaderboardEntry>?) -> Unit,
        ) {
            val all = sorted(board).mapIndexed { i, (s, d) -> LeaderboardEntry(i + 1, 0L, s, localUserName, d, true) }
            // The user's best is rank 1, so offsets around it are ranks 1 + offset.
            val ranks = if (range == LeaderboardRange.GLOBAL) rows else (rows.first + 1)..(rows.last + 1)
            val result = all.filter { it.rank in ranks }
            deferred += { onResult(result) }
        }
    }

    override val richPresence = object : RichPresence {
        val values = HashMap<String, String>()
        override fun set(key: String, value: String) = true.also { values[key] = value }
        override fun clear() = values.clear()
    }

    override val lobbies = object : Lobbies {
        override val current: LobbyInfo? = null
        override fun create(
            maxMembers: Int,
            visibility: LobbyVisibility,
            data: Map<String, String>,
            onResult: (LobbyInfo?) -> Unit,
        ) {
            deferred += { onResult(null) }
        }
        override fun join(lobbyId: Long, onResult: (LobbyInfo?) -> Unit) { deferred += { onResult(null) } }
        override fun leave() {}
        override fun setData(key: String, value: String) = false
        override fun getData(key: String): String? = null
        override fun list(filters: Map<String, String>, onResult: (List<LobbyInfo>) -> Unit) {
            deferred += { onResult(emptyList()) }
        }
        override fun openInviteDialog() = false
        override var onJoinRequest: ((lobbyId: Long) -> Unit)? = null
    }

    /** No platform peers: multiplayer falls back to direct UDP (see `LobbySession`). */
    override val peerNetwork: PeerNetwork? = null

    override fun update() {
        while (deferred.isNotEmpty()) deferred.removeFirst()()
    }

    override fun shutdown() { deferred.clear() }
}

/**
 * Creates the best available [PlatformServices]: the registered [PlatformServicesProvider] (Steam on desktop) when the
 * project turns Steam on ([SteamSettings]) and it initializes, otherwise [NoOpPlatformServices]. Before starting it,
 * it writes `steam_appid.txt` ([writeAppIdFile]) so development runs find the project's app ID.
 */
object PlatformServicesFactory {
    /** [steamEnabled] false (or `-Dskate.steam=false`) forces the fallback whatever the project says. */
    fun create(
        settings: SteamSettings = PlatformSettings.steam,
        steamEnabled: Boolean = System.getProperty("skate.steam") != "false",
        /** Starts the platform backend; null when this platform registers none ([PlatformServicesProviders]). */
        steam: (() -> PlatformServices?)? = PlatformServicesProviders.default?.let { provider -> provider::create },
        /** Writes `steam_appid.txt`; returns a warning when it could not. */
        writeAppIdFile: (appId: Long) -> String? = { SteamAppIdFile.ensureOrWarning(File(".").absoluteFile, it) },
        onFallback: (reason: String) -> Unit = {},
        onWarning: (message: String) -> Unit = {},
    ): PlatformServices {
        val off = when {
            !steamEnabled -> "Steam disabled"
            !settings.enabled -> "Steam off in the project settings"
            !isValidSteamAppId(settings.appId) -> "Steam app ID not set"
            else -> null
        }
        if (off != null) {
            onFallback(off)
            return NoOpPlatformServices()
        }
        val start = steam ?: return NoOpPlatformServices().also { onFallback("Steam not supported on this platform") }
        return try {
            writeAppIdFile(settings.appId)?.let(onWarning)
            start() ?: NoOpPlatformServices().also { onFallback("Steam not available") }
        } catch (t: Throwable) { // includes NoClassDefFoundError / UnsatisfiedLinkError when natives are missing
            onFallback("Steam failed: ${t.javaClass.simpleName}: ${t.message}")
            NoOpPlatformServices()
        }
    }
}
