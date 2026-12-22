package com.pafoid.skate.engine.audio.replay

import com.pafoid.skate.engine.audio.ReverbParams
import com.pafoid.skate.engine.ecs.GameObject
import org.joml.Vector3f

/**
 * One voice as it was heard. A new [id] is a play; an id that is gone is a stop; the other fields are its parameters,
 * all final (bus volumes, attenuation and Doppler already applied), so playback sets them as they are.
 */
class ReplayVoice {
    /** The play instance: the same clip played again gets a new id. */
    var id = 0

    /** The local path of the clip. */
    var clip = ""

    /** Index of the source entity in `ReplayEntities`, -1 for an engine sound (surface, water, swim, destruction). */
    var entity = -1
    var looping = false

    /** Positioned relative to the listener (2D: music, UI) rather than in the world. */
    var relative = false
    val position = Vector3f()
    var gain = 1f
    var pitch = 1f

    /** Direct low-pass (1 = none). */
    var lowPass = 1f

    /** Reverb send (0 = none). */
    var send = 0f

    /** Seconds into the clip: where the voice was, the music's stream position for a music voice. */
    var offset = 0.0

    fun set(other: ReplayVoice): ReplayVoice {
        id = other.id
        clip = other.clip
        entity = other.entity
        looping = other.looping
        relative = other.relative
        position.set(other.position)
        gain = other.gain
        pitch = other.pitch
        lowPass = other.lowPass
        send = other.send
        offset = other.offset
        return this
    }
}

/**
 * What the game sounded like at one moment: the listener, the active reverb and every voice playing. A fixed number
 * of voice slots, reused frame after frame.
 */
class AudioReplayFrame(val maxVoices: Int) {
    /** Replay seconds this frame describes. */
    var time = 0.0

    val listenerPosition = Vector3f()
    val listenerForward = Vector3f(0f, 0f, -1f)
    val listenerUp = Vector3f(0f, 1f, 0f)
    var reverb: ReverbParams? = null

    private val slots = Array(maxVoices) { ReplayVoice() }

    var count = 0
        private set

    fun voice(i: Int): ReplayVoice = slots[i]

    /** The next free voice slot, or null when all [maxVoices] are used (the voice is not recorded). */
    fun add(): ReplayVoice? = if (count < maxVoices) slots[count++] else null

    fun find(id: Int): ReplayVoice? {
        for (i in 0 until count) if (slots[i].id == id) return slots[i]
        return null
    }

    fun clear() {
        count = 0
        reverb = null
    }
}

/** What records the audio: `AudioSystem` in the game. */
fun interface AudioReplaySource {
    /** Fills [frame] (already cleared) with the live listener, reverb and voices; [entityIndex] indexes an entity. */
    fun captureAudio(frame: AudioReplayFrame, entityIndex: (GameObject) -> Int)
}
