package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.data.SourceApi
import org.joml.Vector3f

/** The last values the engine gave one source: what a replay records of it. */
class SourceParams {
    var gain = 1f
    var pitch = 1f
    var looping = false
    var relative = false
    val position = Vector3f()
}

/**
 * Passes every call to [api] and remembers each source's gain, pitch, position, looping and relative flags, so a
 * replay can record what each voice sounded like without reading them back from OpenAL.
 */
class SourceMirror(private val api: SourceApi) : SourceApi by api {
    private val params = HashMap<Int, SourceParams>()

    /** Null for a source this mirror did not create or that was deleted. */
    fun paramsOf(id: Int): SourceParams? = params[id]

    override fun genSource(): Int = api.genSource().also { params[it] = SourceParams() }

    override fun deleteSource(id: Int) {
        params.remove(id)
        api.deleteSource(id)
    }

    override fun sourceInt(id: Int, param: Int, value: Int) {
        params[id]?.let {
            when (param) {
                Al.LOOPING -> it.looping = value == Al.TRUE
                Al.SOURCE_RELATIVE -> it.relative = value == Al.TRUE
            }
        }
        api.sourceInt(id, param, value)
    }

    override fun sourceFloat(id: Int, param: Int, value: Float) {
        params[id]?.let {
            when (param) {
                Al.GAIN -> it.gain = value
                Al.PITCH -> it.pitch = value
            }
        }
        api.sourceFloat(id, param, value)
    }

    override fun source3f(id: Int, param: Int, x: Float, y: Float, z: Float) {
        if (param == Al.POSITION) params[id]?.position?.set(x, y, z)
        api.source3f(id, param, x, y, z)
    }
}
