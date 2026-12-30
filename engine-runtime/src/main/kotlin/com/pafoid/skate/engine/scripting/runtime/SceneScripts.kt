package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import java.io.File
import java.util.concurrent.Executor

/**
 * Runs the source scripts of a running [scene] outside the engine's loop: the headless `scene.run` plays a copy of a
 * scene that no system manager drives. Scripts compile on the caller's thread, so the first [update] already runs
 * every script. A script that fails to compile or throws is disabled as in Play and its error lands in [errors];
 * nothing is thrown to the caller. [services] are what the scripts see of the engine: `scene.run` passes the session
 * input system's reader, so an input timeline reaches `ctx.input`; inert by default.
 */
class SceneScripts(
    private val scene: Scene,
    projectRoot: () -> File? = { null },
    readBytes: (String) -> ByteArray? = { path -> File(path).takeIf { it.isFile }?.readBytes() },
    logger: LoggerService? = null,
    hosts: ScriptHostRegistry? = null,
    services: ScriptServices = ScriptServices(),
) : AutoCloseable {
    private val events = EventSystem()
    private val found = ArrayList<ScriptError>()

    /** Compile errors and exceptions, in the order they happened. */
    val errors: List<ScriptError> get() = found

    private val system =
        ScriptingSystem(logger, events, services, projectRoot = projectRoot, compileExecutor = SAME_THREAD, readBytes = readBytes, hosts = hosts)

    init {
        events.subscribe<ScriptErrorEvent> { found += it.error }
        system.init(scene)
    }

    /** [ScriptingSystem.waitForOnline]: `scene.run` waits for the answers of `ctx.leaderboards` calls each frame. */
    var waitForOnline: Boolean
        get() = system.waitForOnline
        set(value) {
            system.waitForOnline = value
        }

    /** One frame and one fixed step of every script; they only run while [scene] is running (`Scene.start`). */
    fun update(dt: Float) {
        system.beforeFixedStep(dt)
        system.update(dt)
    }

    /** Calls `onDestroy` on the live scripts. */
    override fun close() = system.destroy()

    private companion object {
        val SAME_THREAD = Executor(Runnable::run)
    }
}
