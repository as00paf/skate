package com.pafoid.skate.engine.net

/**
 * The open project's [NetConfig] (NET-08): servers, clients and the loopback demo created without an explicit config
 * use it. The editor sets it when a project opens and on every Project Settings edit; the exported game when it
 * opens its project.
 */
object NetSettings {
    @Volatile
    var config: NetConfig = NetConfig()
}
