package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings

/**
 * Project defaults, then the scene's per-field overrides (the authored profile), then the quality cap. Allocates
 * nothing.
 */
object PostProcessResolver {
    private val PARAMS: Array<PostProcessParam> = PostProcessParam.entries.toTypedArray()

    fun authored(defaults: PostProcessProfile, scene: PostProcessComponent?): PostProcessProfile {
        if (scene == null || !scene.enabled || scene.overrides.isEmpty()) return defaults
        var profile = defaults
        for (param in scene.overrides) profile = profile.withValueOf(param, scene.values)
        return profile
    }

    fun authoredBoolean(defaults: PostProcessProfile, scene: PostProcessComponent?, param: PostProcessParam): Boolean =
        (if (scene != null && scene.overrides(param)) scene.values else defaults).getBoolean(param)

    fun authoredFloat(defaults: PostProcessProfile, scene: PostProcessComponent?, param: PostProcessParam): Float =
        (if (scene != null && scene.overrides(param)) scene.values else defaults).getFloat(param)

    fun resolve(defaults: PostProcessProfile, scene: PostProcessComponent?, quality: PostProcessQuality, out: PostProcessSettings) {
        defaults.writeTo(out)
        if (scene != null && scene.enabled && scene.overrides.isNotEmpty()) {
            for (i in PARAMS.indices) {
                val param = PARAMS[i]
                if (param in scene.overrides) scene.values.writeParam(param, out)
            }
        }
        PostProcessQualityCap.apply(quality, out)
    }

    /** False when an edit of [param] goes to the project. */
    fun editsScene(scene: PostProcessComponent?, param: PostProcessParam): Boolean = scene?.overrides(param) == true

    /** The render graph's stage toggles edit the scene when it overrides [param], else the project defaults. */
    fun setAuthored(config: PostProcessConfig, scene: PostProcessComponent?, param: PostProcessParam, value: Boolean) {
        if (scene != null && editsScene(scene, param)) {
            scene.values = scene.values.with(param, value)
        } else {
            config.projectDefaults = config.projectDefaults.with(param, value)
        }
    }
}
