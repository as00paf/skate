package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.render.post.ToneCurve
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import org.joml.Vector3f

/**
 * The light of a model drawn on its own (thumbnails, previews): sets every light, fog and tone uniform of
 * `lighting.glsl`, so nothing of a scene drawn before with the same program shows.
 */
object StudioLighting {
    /** The direction light travels. */
    private val SUN_DIRECTION = Vector3f(-0.4f, -0.8f, -0.45f).normalize()
    private val SUN_COLOR = Vector3f(2.2f, 2.1f, 2.0f)
    private val AMBIENT = Vector3f(0.35f, 0.36f, 0.4f)

    fun upload(shader: Shader) {
        shader.uploadVec3f(Uniforms.SUN_DIRECTION, SUN_DIRECTION)
        shader.uploadVec3f(Uniforms.SUN_COLOR, SUN_COLOR)
        shader.uploadVec3f(Uniforms.AMBIENT_LIGHT, AMBIENT)
        shader.uploadInt(Uniforms.LIGHT_COUNT, 0)
        shader.uploadInt(Uniforms.OBJECT_LIGHT_COUNT, 0)
        shader.uploadInt(Uniforms.FOG_MODE, 0)
        shader.uploadInt(Uniforms.TONE_CURVE, ToneCurve.ACES_FITTED.shaderId)
        shader.uploadFloat(Uniforms.EXPOSURE_EV, 0f)
        shader.uploadInt(Uniforms.ENV_ENABLED, 0)
        LightingUniformsLoader.disableShadows(shader)
    }
}
