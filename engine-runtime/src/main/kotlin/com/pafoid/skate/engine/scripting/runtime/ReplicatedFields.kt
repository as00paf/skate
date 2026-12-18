package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.NetAuthority
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.session.NetSession
import java.util.concurrent.ConcurrentHashMap

/**
 * The replicated fields of the script data components project scripts register
 * (`hooks.component("Racer", fields, replicated = listOf("lap"))`), by type id. Kept beside [ScriptDataTypes] and
 * released with the type.
 */
object ReplicatedFields {
    private val fields = ConcurrentHashMap<String, List<String>>()

    /**
     * Records [replicated] for the type [type]; throws [IllegalArgumentException] when one is not among [declared].
     * An empty list records nothing.
     */
    fun register(type: String, declared: Collection<String>, replicated: List<String>) {
        val unknown = replicated.filter { it !in declared }
        require(unknown.isEmpty()) { "replicated fields $unknown are not fields of '${ScriptDataTypes.nameOf(type)}'" }
        if (replicated.isNotEmpty()) fields[ScriptDataTypes.typeIdOf(type)] = replicated.distinct()
    }

    fun unregister(type: String) {
        fields.remove(ScriptDataTypes.typeIdOf(type))
    }

    /** The replicated fields of [type] (a name or a type id); empty when none. */
    operator fun get(type: String): List<String> = fields[ScriptDataTypes.typeIdOf(type)].orEmpty()
}

/**
 * Sends the replicated fields ([ReplicatedFields]) of the entities of [root] that the session replicates, once per
 * [step]. Whoever has authority over an entity (the host; its owner with owner authority) sends a component's fields
 * when they changed: the host writes them to the session's shared state under `skate.fields/<netId>/<Type>`, so they
 * reach late joiners and survive loss, and an owner uploads them to the host (message `skate.fields`), which checks
 * the sender owns the entity. Every other peer writes the values it receives into its own copy of the component.
 */
class NetFieldSync(
    private val session: () -> NetSession?,
    private val root: () -> GameObject?,
    private val warn: (String) -> Unit = {},
) {
    private var attached: NetSession? = null
    private val sent = HashMap<String, Map<String, Any?>>()
    private val applied = HashMap<String, Map<*, *>>()
    private val written = HashSet<String>()

    fun step() {
        val s = session()
        if (s !== attached) attach(s)
        if (s == null || !s.isOnline) return
        val localId = s.players.local.id
        val present = HashSet<String>()
        replicated().forEach { (netId, go) -> sync(s, netId, go, localId, present) }
        if (s.isHost) {
            (written - present).forEach { s.shared.remove(it) }
            written.retainAll(present)
        }
    }

    /** One entity's components: sent when this peer has authority over it, received otherwise. */
    private fun sync(s: NetSession, netId: Int, go: GameObject, localId: Int, present: MutableSet<String>) {
        val ident = go.getComponent<NetworkIdentity>() ?: return
        val mine = if (ident.authority == NetAuthority.OWNER) ident.ownerClientId == localId else s.isHost
        for (comp in go.components.filterIsInstance<ScriptDataComponent>()) {
            val fields = ReplicatedFields[comp.typeId]
            if (fields.isEmpty()) continue
            val key = key(netId, comp.typeId)
            present += key
            if (mine) send(s, key, netId, comp, fields) else receive(s, key, comp, fields)
        }
    }

    private fun send(s: NetSession, key: String, netId: Int, comp: ScriptDataComponent, fields: List<String>) {
        val values = fields.associateWith { NetValues.plain(comp.values[it]) }
        if (sent[key] == values) return
        val ok = if (s.isHost) {
            s.shared[key] = values
            written += key
            s.shared[key] == values
        } else {
            s.messages.send(MESSAGE, mapOf("n" to netId, "t" to comp.typeId, "v" to values))
        }
        if (ok) sent[key] = values
    }

    private fun receive(s: NetSession, key: String, comp: ScriptDataComponent, fields: List<String>) {
        sent.remove(key)
        val incoming = s.shared[key] as? Map<*, *> ?: return
        if (applied[key] == incoming) return
        applied[key] = incoming
        for (field in fields) {
            if (!incoming.containsKey(field)) continue
            try {
                comp.values[field] = incoming[field]
            } catch (e: IllegalArgumentException) {
                warn("Replicated field ${ScriptDataTypes.nameOf(comp.typeId)}.$field: ${e.message}")
            }
        }
    }

    /** Host: an owner's upload, written to the shared state once the sender is checked to own the entity. */
    private fun upload(s: NetSession, from: Int, payload: Any?) {
        val p = payload as? Map<*, *>
        val netId = (p?.get("n") as? Number)?.toInt()
        val typeId = p?.get("t") as? String
        val values = p?.get("v") as? Map<*, *>
        val target = if (s.isHost) netId?.let { replicated()[it] } else null
        val ident = target?.getComponent<NetworkIdentity>()
        if (ident == null || typeId == null || values == null) return
        if (ident.authority != NetAuthority.OWNER || ident.ownerClientId != from) {
            warn("Replicated fields of object $netId from player $from refused: not its owner")
            return
        }
        val allowed = ReplicatedFields[typeId]
        val accepted = values.entries.filter { it.key in allowed }.associate { (k, v) -> k.toString() to v }
        val key = key(ident.netId, typeId)
        s.shared[key] = accepted
        written += key
    }

    private fun attach(s: NetSession?) {
        attached = s
        sent.clear()
        applied.clear()
        written.clear()
        s?.messages?.on(MESSAGE) { from, payload -> upload(s, from, payload) }
    }

    /** The replicated entities under [root] by net id. */
    private fun replicated(): Map<Int, GameObject> {
        val top = root() ?: return emptyMap()
        val out = HashMap<Int, GameObject>()
        for (go in top.getAllChildren()) {
            val id = go.getComponent<NetworkIdentity>()?.netId ?: continue
            if (id != 0) out[id] = go
        }
        return out
    }

    private companion object {
        const val MESSAGE = NetValues.RESERVED_PREFIX + "fields"

        fun key(netId: Int, typeId: String) =
            "${NetValues.RESERVED_PREFIX}fields/$netId/${ScriptDataTypes.nameOf(typeId)}"
    }
}
