package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings

/**
 * Resolves what the post-processing stack runs (REN-45 §4): project defaults, then the scene's per-field overrides
 * (the **authored** profile), then the quality cap. Pure; [resolve] and the single-param reads allocate nothing.
 */
object PostProcessResolver {
    private val PARAMS: Array<PostProcessParam> = PostProcessParam.entries.toTypedArray()

    /** The authored value of every param: [defaults] with [scene]'s overridden fields on top. */
    fun authored(defaults: PostProcessProfile, scene: PostProcessComponent?): PostProcessProfile {
        if (scene == null || !scene.enabled || scene.overrides.isEmpty()) return defaults
        var profile = defaults
        for (param in scene.overrides) profile = profile.withValueOf(param, scene.values)
        return profile
    }

    /** The authored value of one toggle [param] (no allocation). */
    fun authoredBoolean(defaults: PostProcessProfile, scene: PostProcessComponent?, param: PostProcessParam): Boolean =
        (if (scene != null && scene.overrides(param)) scene.values else defaults).getBoolean(param)

    /** The authored value of one float [param] (no allocation). */
    fun authoredFloat(defaults: PostProcessProfile, scene: PostProcessComponent?, param: PostProcessParam): Float =
        (if (scene != null && scene.overrides(param)) scene.values else defaults).getFloat(param)

    /** Writes the authored profile, capped by [quality], into [out]. Runs every frame: allocates nothing. */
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

    /** True when an edit of [param] goes to [scene] (it overrides the param), false when it goes to the project. */
    fun editsScene(scene: PostProcessComponent?, param: PostProcessParam): Boolean = scene?.overrides(param) == true

    /**
     * Sets toggle [param] where its value comes from: [scene]'s values when the scene overrides it, else
     * [config]'s project defaults (the render graph stage toggles, §4.1).
     */
    fun setAuthored(config: PostProcessConfig, scene: PostProcessComponent?, param: PostProcessParam, value: Boolean) {
        if (scene != null && editsScene(scene, param)) {
            scene.values = scene.values.with(param, value)
        } else {
            config.projectDefaults = config.projectDefaults.with(param, value)
        }
    }
}
