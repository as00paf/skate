package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.ecs.components.SceneComponent
import kotlinx.serialization.Serializable

/**
 * Only the params in [overrides] are read from [values]; the others come from the project defaults. Unticking an
 * override keeps its stored value, so ticking it again brings it back.
 */
@Serializable
class PostProcessComponent(
    var overrides: Set<PostProcessParam> = emptySet(),
    var values: PostProcessProfile = PostProcessProfile(),
) : SceneComponent() {

    fun overrides(param: PostProcessParam): Boolean = enabled && param in overrides

    /** Ticking seeds the scene value from [projectDefaults], so ticking alone changes nothing on screen. */
    fun setOverride(param: PostProcessParam, on: Boolean, projectDefaults: PostProcessProfile) {
        if (on == (param in overrides)) return
        if (on) {
            values = values.withValueOf(param, projectDefaults)
            overrides = overrides + param
        } else {
            overrides = overrides - param
        }
    }

    fun state(): PostProcessOverrides = PostProcessOverrides(overrides, values)

    fun restore(state: PostProcessOverrides) {
        overrides = state.overrides
        values = state.values
    }

    override fun reset() {
        overrides = emptySet()
        values = PostProcessProfile()
    }
}

data class PostProcessOverrides(
    val overrides: Set<PostProcessParam> = emptySet(),
    val values: PostProcessProfile = PostProcessProfile(),
)
