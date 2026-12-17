package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.InMemoryNetwork
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.platform.NoOpPlatformServices

/** Sessions over one [InMemoryNetwork] stepped together on a fake 60 Hz clock; no sockets. */
internal class SessionWorld(val config: NetConfig = NetConfig()) {
    val net = InMemoryNetwork()
    val sessions = ArrayList<Peer>()

    inner class Peer(name: String, joinCodes: JoinCodeService?) {
        val events = ArrayList<Pair<String, Map<String, Any?>>>()
        val loaded = ArrayList<String>()
        val logs = ArrayList<String>()
        var loads = true
        val session = NetSession(
            NoOpPlatformServices(name),
            sceneLoader = { loaded += it; loads },
            config = { config },
            joinCodes = joinCodes,
            transports = NetTransports(direct = { net.createTransport() }),
            log = { logs += it },
        )

        init { session.addListener { n, d -> events += n to d } }

        fun named(event: String) = events.filter { it.first == event }.map { it.second }
    }

    fun peer(name: String, joinCodes: JoinCodeService? = null) = Peer(name, joinCodes).also { sessions += it }

    fun step(n: Int = 1) = repeat(n) {
        net.nowMs += STEP_MS
        sessions.forEach { it.session.fixedStep(net.nowMs); it.session.frame(STEP_MS / 1000f) }
    }

    fun stepUntil(maxSteps: Int = 600, done: () -> Boolean) {
        var n = 0
        while (!done()) {
            check(n++ < maxSteps) { "condition not met after $maxSteps steps" }
            step()
        }
    }
}

internal const val STEP_MS = 16L
