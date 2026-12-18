package com.pafoid.skate.engine.net.session

/**
 * A session's platform (Steam) lobbies: the list of public games, joining a listed or invited game, and invites.
 * Without platform lobbies (no Steam, or the direct transport) the list is empty and lobby joins are refused.
 */
class NetGames internal constructor(private val core: SessionCore, private val starter: SessionStarter) {
    init {
        core.platform.lobbies.onJoinRequest = { id -> core.post { onJoinRequest(id) } }
    }

    /**
     * Lists public games of this game version whose `tags` (the host's option) include every entry of [tags].
     * [onResult] runs on the main thread.
     */
    fun find(tags: Map<String, String> = emptyMap(), onResult: (List<NetGameInfo>) -> Unit) =
        core.lobbies.find(tags, onResult)

    /** Joins a game from [find]. [options] as for [NetSession.join]. */
    fun join(game: NetGameInfo, options: Map<String, Any?> = emptyMap()): Boolean = joinLobby(game.id, options)

    /** Joins the platform lobby [lobbyId], for example from [INVITE_ACCEPTED] or a `+connect_lobby` launch. */
    fun joinLobby(lobbyId: Long, options: Map<String, Any?> = emptyMap()): Boolean {
        val refusal = core.busy() ?: if (!core.lobbies.available) "joining a lobby needs Steam" else null
        if (core.refused("joinLobby", refusal)) return false
        starter.begin(options)
        starter.joinLobby(lobbyId)
        return true
    }

    /** Opens the platform's invite-friends dialog for the game in progress. False offline or without one. */
    fun invite(): Boolean {
        val online = core.status == NetStatus.HOSTING || core.status == NetStatus.CONNECTED
        return online && core.lobby?.usesPlatform == true && core.platform.lobbies.openInviteDialog()
    }

    /** Offline, an accepted invite joins at once; in a game, the game decides (leave, then [joinLobby]). */
    private fun onJoinRequest(lobbyId: Long) {
        val joined = core.busy() == null && joinLobby(lobbyId)
        core.link.emit(INVITE_ACCEPTED, mapOf("id" to lobbyId, "joined" to joined))
    }
}
