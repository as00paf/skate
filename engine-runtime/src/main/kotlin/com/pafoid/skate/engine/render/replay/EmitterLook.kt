package com.pafoid.skate.engine.render.replay

import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter

internal const val LOOK_FLOATS = 33

/** Everything of a [ParticleEmitter] that decides how its particles start, move and look, as [LOOK_FLOATS] floats. */
internal class EmitterLook {
    private val textures = ArrayList<String>()

    fun write(e: ParticleEmitter, out: FloatArray, at: Int) {
        var i = at
        fun put(v: Float) {
            out[i++] = v
        }
        put(e.shape.ordinal.toFloat())
        put(e.shapeRadius)
        put(e.coneAngle)
        for (c in 0..2) put(e.boxSize[c])
        put(e.lifetimeMin)
        put(e.lifetimeMax)
        put(e.speedMin)
        put(e.speedMax)
        put(e.endSpeedScale)
        for (c in 0..2) put(e.gravity[c])
        put(e.startSize)
        put(e.endSize)
        for (c in 0..3) put(e.startColor[c])
        for (c in 0..3) put(e.endColor[c])
        put(textureIndex(e.texturePath).toFloat())
        put(e.atlasColumns.toFloat())
        put(e.atlasRows.toFloat())
        put(if (e.animateFrames) 1f else 0f)
        put(if (e.additive) 1f else 0f)
        put(e.maxParticles.toFloat())
        put(e.softness)
        put(if (e.lit) 1f else 0f)
        put(e.litBrightness)
    }

    fun read(from: FloatArray, at: Int, e: ParticleEmitter) {
        var i = at
        fun next(): Float = from[i++]
        e.shape = EmissionShape.entries[next().toInt()]
        e.shapeRadius = next()
        e.coneAngle = next()
        e.boxSize.set(next(), next(), next())
        e.lifetimeMin = next()
        e.lifetimeMax = next()
        e.speedMin = next()
        e.speedMax = next()
        e.endSpeedScale = next()
        e.gravity.set(next(), next(), next())
        e.startSize = next()
        e.endSize = next()
        e.startColor.set(next(), next(), next(), next())
        e.endColor.set(next(), next(), next(), next())
        e.texturePath = textures[next().toInt()]
        e.atlasColumns = next().toInt()
        e.atlasRows = next().toInt()
        e.animateFrames = next() > 0f
        e.additive = next() > 0f
        e.maxParticles = next().toInt()
        e.softness = next()
        e.lit = next() > 0f
        e.litBrightness = next()
    }

    private fun textureIndex(path: String): Int {
        val known = textures.indexOf(path)
        if (known >= 0) return known
        textures += path
        return textures.size - 1
    }
}
