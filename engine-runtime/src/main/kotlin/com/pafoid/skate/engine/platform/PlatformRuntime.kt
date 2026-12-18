package com.pafoid.skate.engine.platform

import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.online.PlayerNames
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.net.session.NetSessionFrameSystem
import com.pafoid.skate.engine.net.session.NetSessionSystem

/**
 * Platform services across runs: the exported game from launch to exit, or each editor Play session. Steam services
 * are reused by later runs because Steamworks does not reliably initialize twice in one process; the no-op fallback
 * is recreated on each [start], so a later Play retries Steam. The exported game never calls [shutdown]: destroying
 * the registered [PlatformSystem] when the window closes shuts the services down.
 */
@Suppress("LongParameterList") // Defaulted hooks: callers pass only the ones they need.
class PlatformRuntime(
    private val addSystem: (System) -> Unit,
    private val removeSystem: (System) -> Unit,
    /** Why Steam did not start (off in the project, no app ID, not running); the callers log it. */
    onFallback: (reason: String) -> Unit = {},
    /**
     * Problems that may keep Steam from starting (a read-only working folder) or settings that need a restart, and
     * online service messages (unreachable service, undeclared boards).
     */
    private val onWarning: (message: String) -> Unit = {},
    /** Starts the online services with each run; tests turn it off. */
    private val startOnline: Boolean = true,
    /**
     * The run's online session (`ctx.net`), created on each [start] over that run's services and left on [stop];
     * null runs without one.
     */
    private val net: ((PlatformServices) -> NetSession)? = null,
    private val create: (SteamSettings) -> PlatformServices = {
        PlatformServicesFactory.create(it, onFallback = onFallback, onWarning = onWarning)
    },
) {
    private var system: PlatformSystem? = null
    private var netSystems: List<System> = emptyList()
    private var current: PlatformServices? = null
    private var createdWith: SteamSettings? = null

    /** The services of the current or last run, until [shutdown]. */
    val services: PlatformServices? get() = current

    val isRunning: Boolean get() = system != null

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
        net?.let { startSession(it(services)) }
        if (startOnline) {
            // The Steam persona name is the default display name on Steam builds.
            val persona = { services.localUserName.takeIf { services.isPlatformAvailable } ?: PlayerNames.random() }
            Online.start(defaultName = persona, log = onWarning, platform = services)
        }
        return services
    }

    /** Ends the run; the services keep running for the next one. Nothing happens between runs. */
    fun stop() {
        val pump = system ?: return
        system = null
        removeSystem(pump)
        stopSession()
    }

    /** The session steps after physics and interpolates each frame, as engine systems that survive scene loads. */
    private fun startSession(session: NetSession) {
        netSystems = listOf(NetSessionSystem(session), NetSessionFrameSystem(session))
        netSystems.forEach(addSystem)
        Platform.session = session
    }

    private fun stopSession() {
        val session = Platform.session
        netSystems.forEach(removeSystem)
        netSystems = emptyList()
        Platform.session = null
        session?.leave()
    }

    /** Ends any run and shuts the services down (editor exit); the no-op services are put back. */
    fun shutdown() {
        stop()
        if (startOnline) Online.shutdown()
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

    /** The online session of the current run (`ctx.net`); null between runs and in runs without one. */
    @Volatile
    var session: NetSession? = null
}
