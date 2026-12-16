package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms

/**
 * The tone curve and exposure every lit scene shader gets (`tone.glsl`). Resolved when a frame begins, from the
 * project defaults and the scene's overrides, because the post pass that resolves the other settings runs after the
 * scene is drawn. Render thread only.
 */
object ToneUniforms {
    var curve: ToneCurve = ToneCurve.ACES_FITTED
        private set
    var exposure: Float = 1f
        private set
    private var exposureEv = 0f

    /** No allocation: runs every frame. */
    fun resolve(scene: Scene?, config: PostProcessConfig = PostProcessConfig.shared) {
        val overrides = scene?.components?.firstOrNull { it is PostProcessComponent } as PostProcessComponent?
        set(
            ToneCurve.of(PostProcessResolver.authoredBoolean(config.projectDefaults, overrides,
                PostProcessParam.SCENE_FILMIC_CURVE)),
            PostProcessResolver.authoredFloat(config.projectDefaults, overrides, PostProcessParam.SCENE_EXPOSURE),
        )
    }

    fun set(curve: ToneCurve, exposure: Float) {
        this.curve = curve
        this.exposure = exposure
        exposureEv = ToneCurve.exposureEv(exposure)
    }

    fun upload(shader: Shader) {
        shader.uploadInt(Uniforms.TONE_CURVE, curve.shaderId)
        shader.uploadFloat(Uniforms.EXPOSURE_EV, exposureEv)
    }
}
