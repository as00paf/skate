package com.pafoid.skate.engine.net

import com.pafoid.skate.engine.platform.Lobbies
import com.pafoid.skate.engine.platform.LobbyInfo
import com.pafoid.skate.engine.platform.LobbyVisibility
import com.pafoid.skate.engine.platform.NoOpPlatformServices
import com.pafoid.skate.engine.platform.PlatformServices

/** In-memory stand-in for Steam P2P and lobbies: no sockets, no natives. */
class FakePeerHub {
    val peers = HashMap<Long, FakePeer>()
    val lobbyData = HashMap<Long, MutableMap<String, String>>()
    val lobbyMembers = HashMap<Long, MutableSet<Long>>()
    var nextLobbyId = 9000L
    var failCreate = false

    var dropFilter: (from: Long, to: Long, data: ByteArray) -> Boolean = { _, _, _ -> false }
    val sentSizes = ArrayList<Int>()

    fun peer(id: Long, maxDatagram: Int = 1200) = FakePeer(this, id, maxDatagram).also { peers[id] = it }
}

class FakePeer(private val hub: FakePeerHub, override val localPeerId: Long, override val maxDatagramSize: Int) : PeerNetwork {
    val inbox = ArrayDeque<PeerPacket>()
    val closed = ArrayList<Long>()

    override fun send(peer: Long, data: ByteArray): Boolean {
        require(data.size <= maxDatagramSize) { "datagram ${data.size} > $maxDatagramSize" }
        hub.sentSizes += data.size
        if (hub.dropFilter(localPeerId, peer, data)) return true
        hub.peers[peer]?.inbox?.addLast(PeerPacket(localPeerId, data.copyOf()))
        return true
    }

    override fun receive(): List<PeerPacket> = inbox.toList().also { inbox.clear() }

    override fun closePeer(peer: Long) { closed += peer }
}

/** A user on the fake platform: real-looking lobbies whose callbacks are deferred to [update], like Steam. */
class FakePlatform(private val hub: FakePeerHub, val peer: FakePeer) : PlatformServices by NoOpPlatformServices("fake") {
    private val deferred = ArrayDeque<() -> Unit>()
    private var lobbyId: Long? = null
    var leaves = 0

    /** Max members and visibility of the last [Lobbies.create] call. */
    var lastCreate: Pair<Int, LobbyVisibility>? = null

    override val name = "Fake"
    override val isPlatformAvailable = true
    override val peerNetwork: PeerNetwork = peer

    /** Lobby ids [Lobbies.openInviteDialog] was opened for. */
    val inviteDialogs = ArrayList<Long>()

    private fun info(id: Long, data: Map<String, String> = emptyMap()) =
        LobbyInfo(id, hub.lobbyMembers[id]?.size ?: 0, 0, data)

    override val lobbies = object : Lobbies {
        override val current: LobbyInfo? get() = lobbyId?.let { info(it) }

        override var onJoinRequest: ((lobbyId: Long) -> Unit)? = null

        override fun create(
            maxMembers: Int,
            visibility: LobbyVisibility,
            data: Map<String, String>,
            onResult: (LobbyInfo?) -> Unit,
        ) {
            lastCreate = maxMembers to visibility
            deferred += {
                if (hub.failCreate) onResult(null) else {
                    val id = hub.nextLobbyId++
                    hub.lobbyData[id] = HashMap(data); hub.lobbyMembers[id] = mutableSetOf(peer.localPeerId)
                    lobbyId = id
                    onResult(info(id))
                }
            }
        }

        override fun join(lobbyId: Long, onResult: (LobbyInfo?) -> Unit) {
            deferred += {
                val members = hub.lobbyMembers[lobbyId]
                if (members == null) onResult(null) else {
                    members += peer.localPeerId
                    this@FakePlatform.lobbyId = lobbyId
                    onResult(info(lobbyId))
                }
            }
        }

        override fun leave() {
            lobbyId?.let { hub.lobbyMembers[it]?.remove(peer.localPeerId) }
            lobbyId = null
            leaves++
        }

        override fun setData(key: String, value: String) = lobbyId?.let { hub.lobbyData[it]?.put(key, value); true } ?: false
        override fun getData(key: String) = lobbyId?.let { hub.lobbyData[it]?.get(key) }
        override fun list(filters: Map<String, String>, onResult: (List<LobbyInfo>) -> Unit) {
            deferred += {
                // Like Steam, a lobby whose last member left is gone.
                val found = hub.lobbyData.filter { (id, d) ->
                    hub.lobbyMembers[id].orEmpty().isNotEmpty() && filters.all { (k, v) -> d[k] == v }
                }
                onResult(found.map { (id, d) -> info(id, d.toMap()) })
            }
        }

        override fun openInviteDialog(): Boolean = lobbyId?.let { inviteDialogs += it } != null
    }

    /** The user accepts an invite to [lobbyId] in the platform's UI; delivered at the next [update]. */
    fun acceptInvite(lobbyId: Long) {
        deferred += { lobbies.onJoinRequest?.invoke(lobbyId) }
    }

    override fun update() {
        while (deferred.isNotEmpty()) deferred.removeFirst()()
    }
}
