package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.net.NetReader
import com.pafoid.skate.engine.net.NetValueCodec
import com.pafoid.skate.engine.net.NetWriter

/** Session event types on the replication event channel (the engine's 1..63 range). */
internal object SessionEvent {
    const val PLAYER_INFO = 8
    const val PLAYER_LEFT = 9
    const val PINGS = 10
    const val SET_READY = 11
    const val SET_DATA = 12
    const val SHARED_SET = 13
    const val MESSAGE = 14
    const val SCENE_LOAD = 15
    const val SCENE_LOADED = 16
    const val JOINED = 17
}

internal object SessionCodec {
    fun player(p: NetPlayer): ByteArray = bytes {
        writeVarInt(p.id); writeString(p.name); writeBool(p.ready); writeVarInt(p.pingMs)
        NetValueCodec.write(this, p.data)
    }

    fun readPlayer(r: NetReader, localId: Int): NetPlayer {
        val id = r.readVarInt()
        val name = r.readString()
        val ready = r.readBool()
        val ping = r.readVarInt()

        @Suppress("UNCHECKED_CAST") // the codec reads every map as Map<String, Any?>
        val data = NetValueCodec.read(r) as? Map<String, Any?> ?: emptyMap()
        return NetPlayer(id, name, id == localId, id == HOST_ID, ping, ready, data)
    }

    fun left(id: Int, reason: String): ByteArray = bytes { writeVarInt(id); writeString(reason) }

    fun pings(pings: Map<Int, Int>): ByteArray = bytes {
        writeVarInt(pings.size)
        pings.forEach { (id, ms) -> writeVarInt(id); writeVarInt(ms) }
    }

    fun readPings(r: NetReader): Map<Int, Int> =
        buildMap { repeat(r.readVarInt()) { put(r.readVarInt(), r.readVarInt()) } }

    fun keyValue(key: String, value: Any?): ByteArray = bytes { writeString(key); NetValueCodec.write(this, value) }

    fun shared(key: String, present: Boolean, value: Any?): ByteArray = bytes {
        writeString(key); writeBool(present); NetValueCodec.write(this, value)
    }

    fun message(from: Int, name: String, payload: Any?): ByteArray = bytes {
        writeVarInt(from); writeString(name); NetValueCodec.write(this, payload)
    }

    fun sceneLoad(name: String, epoch: Int): ByteArray = bytes { writeString(name); writeVarInt(epoch) }

    fun int(v: Int): ByteArray = bytes { writeVarInt(v) }
}

private inline fun bytes(block: NetWriter.() -> Unit): ByteArray = NetWriter(32).apply(block).toByteArray()

/** The host's player id ([com.pafoid.skate.engine.net.SERVER_OWNER]); clients get their replication client id. */
const val HOST_ID = 0

/** Headroom for the varints and lengths around a value in a session message. */
internal const val VALUE_HEADER = 16
