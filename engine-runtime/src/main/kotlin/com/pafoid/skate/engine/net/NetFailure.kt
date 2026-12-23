package com.pafoid.skate.engine.net

/**
 * Why a join, a hosted game or a connection ended. [wireName] is stable: scripts compare it, and a host sends it with
 * its refusals. The text beside it ([NetFailure.reason]) may change.
 */
enum class NetCause(val wireName: String) {
    /** No address of the host answered: almost always a port the host did not forward. */
    HOST_UNREACHABLE("hostUnreachable"),

    /** No game has the join code, or it expired. */
    CODE_NOT_FOUND("codeNotFound"),

    /** Host and player run different versions of the game. */
    VERSION_MISMATCH("versionMismatch"),

    SERVER_FULL("serverFull"),

    /** The host turned `acceptingPlayers` off. */
    NOT_ACCEPTING("notAccepting"),

    /** The host dropped the player, whose scene did not load in time. */
    SCENE_TIMEOUT("sceneTimeout"),

    /** The host refused the player for another reason. */
    REFUSED("refused"),

    /** The online service did not answer or failed: try again later. */
    SERVICE_UNAVAILABLE("serviceUnavailable"),

    /** The online service refused this game or install. */
    SERVICE_REFUSED("serviceRefused"),

    /** Too many requests to the online service: try again in a minute. */
    RATE_LIMITED("rateLimited"),

    /** The platform (Steam) could not create or join the lobby. */
    LOBBY_FAILED("lobbyFailed"),

    /** The host ended the game. */
    HOST_LEFT("hostLeft"),

    /** The host stopped answering during the game. */
    CONNECTION_LOST("connectionLost"),
    ;

    companion object {
        fun of(wireName: String): NetCause? = entries.firstOrNull { it.wireName == wireName }
    }
}

/** A [cause] for code and its [reason] as text for the player. */
data class NetFailure(val cause: NetCause, val reason: String)

/** The [NetCause] of a failed join code request. */
val JoinCodeFailure.cause: NetCause
    get() = when (this) {
        JoinCodeFailure.INVALID, JoinCodeFailure.NOT_FOUND -> NetCause.CODE_NOT_FOUND
        JoinCodeFailure.REFUSED -> NetCause.SERVICE_REFUSED
        JoinCodeFailure.RATE_LIMITED -> NetCause.RATE_LIMITED
        JoinCodeFailure.UNAVAILABLE -> NetCause.SERVICE_UNAVAILABLE
    }
