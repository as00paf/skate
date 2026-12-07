package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.ecs.systems.System

/**
 * Platform services across runs (NET-13, NET-14): the exported game from launch to exit, or each editor Play session.
 *
 * - [start] begins a run: it registers a [PlatformSystem] that pumps the services' callbacks each frame and
 *   publishes the services as [Platform.services] for game code. Services already backed by a real platform (Steam)
 *   are **reused**: Steamworks does not reliably initialize twice in one process, so Steam stays up between editor
 *   Plays. Otherwise (no services yet, or the no-op fallback because Steam was off or not running) they are created
 *   from the project's [SteamSettings] ([PlatformSettings.steam] by default), so a later Play retries Steam.
 * - [stop] ends the run: the pump is unregistered, the services keep running.
 * - [shutdown] releases the services (editor exit). The exported game never calls it: the engine destroys the
 *   registered [PlatformSystem] when the window closes, which shuts the services down.
 *
 * The system goes through [addSystem] / [removeSystem] (the engine's `SystemManager`).
 */
class PlatformRuntime(
    private val addSystem: (System) -> Unit,
    private val removeSystem: (System) -> Unit,
    /** Why Steam did not start (off in the project, no app ID, not running); the callers log it. */
    onFallback: (reason: String) -> Unit = {},
    /** Problems that may keep Steam from starting (a read-only working folder) or settings that need a restart. */
    private val onWarning: (message: String) -> Unit = {},
    private val create: (SteamSettings) -> PlatformServices = {
        PlatformServicesFactory.create(it, onFallback = onFallback, onWarning = onWarning)
    },
) {
    private var system: PlatformSystem? = null
    private var current: PlatformServices? = null
    private var createdWith: SteamSettings? = null

    /** The services of the current or last run, until [shutdown]. */
    val services: PlatformServices? get() = current

    /** True during a run (between [start] and [stop]). */
    val isRunning: Boolean get() = system != null

    /** Begins a run, reusing running platform services (see the class comment). Returns the run's services. */
    fun start(settings: SteamSettings = PlatformSettings.steam): PlatformServices {
        stop()
        val running = current
        val services = if (running != null && running.isPlatformAvailable) {
            if (createdWith?.let { sameSteam(it, settings) } == false) {
                onWarning("Steam settings changed while Steam is running; restart the editor to apply them")
            }
            running
        } else {
            running?.shutdown()
            create(settings).also { current = it; createdWith = settings }
        }
        val pump = PlatformSystem(services)
        system = pump
        addSystem(pump)
        Platform.services = services
        return services
    }

    /** Ends the run; the services keep running for the next one. Nothing happens between runs. */
    fun stop() {
        val pump = system ?: return
        system = null
        removeSystem(pump)
    }

    /** Ends any run and shuts the services down (editor exit); the no-op services are put back. */
    fun shutdown() {
        stop()
        val services = current ?: return
        current = null
        createdWith = null
        if (Platform.services === services) Platform.services = NoOpPlatformServices()
        services.shutdown()
    }

    /** Settings that would start Steam differently (on/off, app ID); achievement names do not matter here. */
    private fun sameSteam(a: SteamSettings, b: SteamSettings): Boolean = a.startsSteam == b.startsSteam && a.appId == b.appId
}

/** The platform services game code talks to: Steam during a run that started it, the no-op fallback otherwise. */
object Platform {
    @Volatile
    var services: PlatformServices = NoOpPlatformServices()
}
