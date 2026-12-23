package com.pafoid.skate.engine.net.online

import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.PlatformServices
import java.io.File

/**
 * The game's online services across runs. `PlatformRuntime` starts them with each run from [OnlineConfig] and
 * `PlatformSystem` pumps their callbacks; the same instance is kept while the settings, folder and platform stay the
 * same, so a later Play run does not register the install again.
 */
object Online {
    private var current: RunLeaderboards? = null
    private var key: Triple<OnlineSettings, File?, Boolean>? = null

    /** Local only and in memory until a run starts. */
    val leaderboards: GameLeaderboards
        @Synchronized get() = current ?: OnlineLeaderboards.create(OnlineSettings(), null).also { current = it }

    /**
     * Starts the leaderboards of [settings] on [platform] ([LeaderboardBackends.create]): Steam's boards when the
     * settings select them and Steam runs, the service otherwise.
     */
    fun start(
        settings: OnlineSettings = OnlineConfig.settings,
        directory: File? = OnlineConfig.dataDirectory,
        platform: PlatformServices = NoOpPlatformServices(),
        defaultName: () -> String = { PlayerNames.random() },
        log: (String) -> Unit = {},
    ): RunLeaderboards = startWith(settings, directory, platform) { s, d ->
        LeaderboardBackends.create(s, d, platform, defaultName, log)
    }

    /** [start] with the leaderboards that [create] makes (tests). */
    @Synchronized
    fun startWith(
        settings: OnlineSettings,
        directory: File?,
        platform: PlatformServices,
        create: (OnlineSettings, File?) -> RunLeaderboards,
    ): RunLeaderboards {
        val wanted = Triple(settings, directory, platform.isPlatformAvailable)
        current?.takeIf { key == wanted }?.let { return it }
        current?.shutdown()
        return create(settings, directory).also {
            current = it
            key = wanted
            it.start()
        }
    }

    /**
     * The install token of the run's service identity, created on first use; null when the run keeps its scores
     * locally or on Steam, or the service did not answer.
     */
    suspend fun installToken(): String? = (running() as? OnlineLeaderboards)?.installToken()

    /**
     * A new install token in place of [refused], which the service said it does not know; null when it gave none
     * ([OnlineLeaderboards.renewToken]).
     */
    suspend fun renewToken(refused: String): String? = (running() as? OnlineLeaderboards)?.renewToken(refused)

    @Synchronized
    private fun running(): RunLeaderboards? = current

    fun pump() {
        current?.pump()
    }

    @Synchronized
    fun shutdown() {
        current?.shutdown()
        current = null
        key = null
    }
}

/** Picks the leaderboard backend of a run from the project's [LeaderboardBackend]. */
object LeaderboardBackends {
    /**
     * [SteamLeaderboards] when [settings] select Steam and [platform] is a running platform, otherwise
     * [OnlineLeaderboards] (the service, or the local board without one). [log] says why Steam was not used.
     */
    fun create(
        settings: OnlineSettings,
        directory: File?,
        platform: PlatformServices,
        defaultName: () -> String = { PlayerNames.random() },
        log: (String) -> Unit = {},
    ): RunLeaderboards {
        if (settings.leaderboardBackend == LeaderboardBackend.STEAM) {
            if (platform.isPlatformAvailable) {
                val local = LocalLeaderboards(directory, log)
                return SteamLeaderboards(settings, platform.leaderboards, local, defaultName(), log = log)
            }
            val fallback = if (settings.usesService) "the online service" else "the local board"
            log("Online: Steam leaderboards are selected but Steam is not running; using $fallback")
        }
        return OnlineLeaderboards.create(settings, directory, defaultName, log)
    }
}
