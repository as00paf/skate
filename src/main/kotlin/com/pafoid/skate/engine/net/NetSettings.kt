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

/** Transport choice for [LobbySession] (NET-10). */
enum class NetTransportMode {
    /** The platform's lobbies and peer networking (Steam) when available, otherwise direct UDP. */
    AUTO,

    /** Always direct UDP by address and port, even when a platform is available (LAN, dedicated servers). */
    DIRECT,
}
