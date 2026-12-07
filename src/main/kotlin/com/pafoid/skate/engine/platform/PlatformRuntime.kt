package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.ecs.systems.System

/**
 * Platform services for one run (NET-13): the exported game from launch to exit, or one editor Play session.
 *
 * [start] creates the services from the open project's [SteamSettings] ([PlatformSettings.steam] by default),
 * registers a [PlatformSystem] that pumps their callbacks each frame, and publishes them as [Platform.services] for
 * game code. [stop] unregisters the system, shuts the services down and puts the no-op services back.
 *
 * The system is added and removed through [addSystem] / [removeSystem] (the engine's `SystemManager`), so the engine
 * shuts the services down itself if the run ends without [stop] (the game window closing).
 */
class PlatformRuntime(
    private val addSystem: (System) -> Unit,
    private val removeSystem: (System) -> Unit,
    /** Why Steam did not start (off in the project, no app ID, not running); the callers log it. */
    onFallback: (reason: String) -> Unit = {},
    private val create: (SteamSettings) -> PlatformServices = { PlatformServicesFactory.create(it, onFallback = onFallback) },
) {
    private var system: PlatformSystem? = null

    /** The running services, or null between runs. */
    val services: PlatformServices? get() = system?.services

    val isRunning: Boolean get() = system != null

    /** Starts a run; a run already going is stopped first, so services never leak. Returns the new services. */
    fun start(settings: SteamSettings = PlatformSettings.steam): PlatformServices {
        stop()
        val services = create(settings)
        val pump = PlatformSystem(services)
        system = pump
        addSystem(pump)
        Platform.services = services
        return services
    }

    /** Ends the run; nothing happens between runs. */
    fun stop() {
        val pump = system ?: return
        system = null
        removeSystem(pump)
        if (Platform.services === pump.services) Platform.services = NoOpPlatformServices()
        pump.services.shutdown()
    }
}

/** The platform services game code talks to: Steam during a run that started it, the no-op fallback otherwise. */
object Platform {
    @Volatile
    var services: PlatformServices = NoOpPlatformServices()
}
