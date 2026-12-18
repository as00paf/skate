package com.pafoid.skate.engine.net.online

import java.io.File

/**
 * The game's online services across runs. `PlatformRuntime` starts them with each run from [OnlineConfig] and
 * `PlatformSystem` pumps their callbacks; the same instance is kept while the settings and folder stay the same,
 * so a later Play run does not register the install again.
 */
object Online {
    private var current: OnlineLeaderboards? = null
    private var key: Pair<OnlineSettings, File?>? = null

    /** Local only and in memory until a run starts. */
    val leaderboards: GameLeaderboards
        @Synchronized get() = current ?: OnlineLeaderboards.create(OnlineSettings(), null).also { current = it }

    @Synchronized
    fun start(
        settings: OnlineSettings = OnlineConfig.settings,
        directory: File? = OnlineConfig.dataDirectory,
        defaultName: () -> String = { PlayerNames.random() },
        log: (String) -> Unit = {},
        create: (OnlineSettings, File?, () -> String, (String) -> Unit) -> OnlineLeaderboards =
            OnlineLeaderboards::create,
    ): OnlineLeaderboards {
        val wanted = settings to directory
        current?.takeIf { key == wanted }?.let { return it }
        current?.shutdown()
        return create(settings, directory, defaultName, log).also {
            current = it
            key = wanted
            it.start()
        }
    }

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
