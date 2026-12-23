package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.JoinCode
import com.pafoid.skate.engine.net.JoinMessages
import com.pafoid.skate.engine.net.LOBBY_KEY_PROTOCOL
import com.pafoid.skate.engine.net.NetCause
import com.pafoid.skate.engine.net.NetFailure
import com.pafoid.skate.engine.net.usesPlatformLobbies
import com.pafoid.skate.engine.platform.LobbyInfo
import kotlin.random.Random

/** A game [NetSession.findGames] found: a public platform lobby. [tags] are the host's `tags` option. */
data class NetGameInfo(
    val id: Long,
    val hostName: String,
    val players: Int,
    val maxPlayers: Int,
    val tags: Map<String, String>,
)

/**
 * The platform (Steam) lobby side of a session: join codes, the game list and invites. A hosted lobby's
 * data says how it was hosted ([KEY_VISIBILITY]), who hosts it ([KEY_HOST_NAME]), its tags ([TAG_PREFIX]) and, for
 * `code`, its join code ([KEY_CODE]). A code is found with a data filter; [find] lists only `public` lobbies, so code
 * lobbies stay out of game lists even though Steam hosts them as public lobbies.
 */
internal class SessionLobbies(private val core: SessionCore, private val random: Random = Random.Default) {
    private var attempt = 0
    private var hostedCode: String? = null

    /** True when this session hosts and joins through platform lobbies instead of direct UDP. */
    val available: Boolean get() = usesPlatformLobbies(core.platform, core.config())

    fun newAttempt() {
        attempt++
        hostedCode = null
    }

    /** Lobby data for a new hosted game; with `code` visibility it holds a fresh code, published by [hosted]. */
    fun hostData(visibility: String, tags: Map<String, String>): Map<String, String> {
        val data = LinkedHashMap<String, String>()
        data[KEY_VISIBILITY] = visibility
        data[KEY_HOST_NAME] = core.localName
        tags.forEach { (k, v) -> data[TAG_PREFIX + k] = v }
        if (visibility == VISIBILITY_CODE) {
            val code = newCode()
            hostedCode = code
            data[KEY_CODE] = code
        }
        return data
    }

    /** The host's lobby exists: its code (if any) is now joinable. */
    fun hosted() {
        val code = hostedCode ?: return
        core.code = code
        core.link.emit(CODE, mapOf("code" to code))
    }

    /** Finds the lobby of [code] (already normalized) and joins it with [join]. */
    fun resolve(code: String, join: (Long) -> Unit) {
        val token = attempt
        core.platform.lobbies.list(mapOf(KEY_CODE to code)) { found ->
            if (token == attempt) onResolved(code, found, join)
        }
    }

    private fun onResolved(code: String, found: List<LobbyInfo>, join: (Long) -> Unit) {
        val lobby = found.firstOrNull()
            ?: return core.fail(NetFailure(NetCause.CODE_NOT_FOUND, JoinMessages.codeNotFound(code)))
        val local = core.config().protocolVersion
        val protocol = lobby.data[LOBBY_KEY_PROTOCOL]?.toIntOrNull()
        if (protocol != null && protocol != local) {
            val reason = JoinMessages.protocolMismatch(protocol, local)
            return core.fail(NetFailure(NetCause.VERSION_MISMATCH, reason))
        }
        join(lobby.id)
    }

    /** Public games of this game version whose tags include every entry of [tags]; empty without platform lobbies. */
    fun find(tags: Map<String, String>, onResult: (List<NetGameInfo>) -> Unit) {
        if (!available) return onResult(emptyList())
        val filters = LinkedHashMap<String, String>()
        filters[KEY_VISIBILITY] = VISIBILITY_PUBLIC
        filters[LOBBY_KEY_PROTOCOL] = core.config().protocolVersion.toString()
        tags.forEach { (k, v) -> filters[TAG_PREFIX + k] = v }
        core.platform.lobbies.list(filters) { found -> onResult(found.map(::gameInfo)) }
    }

    private fun gameInfo(lobby: LobbyInfo) = NetGameInfo(
        id = lobby.id,
        hostName = lobby.data[KEY_HOST_NAME].orEmpty(),
        players = lobby.memberCount,
        maxPlayers = lobby.maxMembers,
        tags = lobby.data.filterKeys { it.startsWith(TAG_PREFIX) }.mapKeys { it.key.removePrefix(TAG_PREFIX) },
    )

    private fun newCode(): String =
        String(CharArray(JoinCode.LENGTH) { JoinCode.ALPHABET[random.nextInt(JoinCode.ALPHABET.length)] })

    companion object {
        const val KEY_VISIBILITY = "skate_visibility"
        const val KEY_CODE = "skate_code"
        const val KEY_HOST_NAME = "skate_host_name"
        const val TAG_PREFIX = "skate_tag_"
    }
}
