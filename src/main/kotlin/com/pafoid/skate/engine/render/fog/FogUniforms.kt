package com.pafoid.skate.engine.render.fog

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f

/**
 * Uploads the `fog.glsl` uniforms from the scene's [EnvironmentComponent]; the one place fog settings reach shaders.
 * While the camera is under water ([underwater], set per frame by `SceneFrame.begin`), every shader gets the water's
 * fog instead (REN-29 §6.6, REN-39), so meshes, terrain, sky, particles and the water itself fog alike.
 */
object FogUniforms {
    private val DEFAULT_COLOR = Vector3f(0.8f, 0.8f, 0.8f)

    /** The water fog of this frame, or null above water. Render thread only; the renderer clears it after each frame. */
    var underwater: UnderwaterFog? = null

    /** Fog of the water the camera is in: display colour, density (1 / absorption distance) and surface height. */
    class UnderwaterFog {
        val color = Vector3f()
        var density = 0f
        var surfaceY = 0f
    }

    fun upload(shader: Shader, env: EnvironmentComponent?) {
        underwater?.let { u ->
            shader.uploadInt(Uniforms.FOG_MODE, FogMath.UNDERWATER_MODE)
            shader.uploadVec3f(Uniforms.FOG_COLOR, u.color)
            shader.uploadFloat(Uniforms.FOG_DENSITY, u.density)
            shader.uploadFloat(Uniforms.FOG_HEIGHT, u.surfaceY)
            shader.uploadFloat(Uniforms.FOG_HEIGHT_FALLOFF, 0f)
            return
        }
        val mode = FogMath.shaderMode(env)
        shader.uploadInt(Uniforms.FOG_MODE, mode)
        shader.uploadVec3f(Uniforms.FOG_COLOR, env?.fogColor ?: DEFAULT_COLOR)
        if (mode == 0 || env == null) return
        shader.uploadFloat(Uniforms.FOG_DENSITY, env.fogDensity)
        shader.uploadFloat(Uniforms.FOG_START, env.fogStart)
        shader.uploadFloat(Uniforms.FOG_END, env.fogEnd)
        shader.uploadFloat(Uniforms.FOG_HEIGHT, env.fogHeight)
        shader.uploadFloat(Uniforms.FOG_HEIGHT_FALLOFF, env.fogHeightFalloff)
    }
}
