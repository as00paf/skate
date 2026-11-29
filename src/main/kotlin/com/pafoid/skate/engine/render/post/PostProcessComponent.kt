package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.ecs.components.SceneComponent
import kotlinx.serialization.Serializable

/**
 * Per-scene post-processing override (REN-45 §3.4), per field: only the params in [overrides] are read from
 * [values]; the others come from the project defaults. A disabled component overrides nothing.
 *
 * Unticking an override keeps its stored value, so ticking it again brings that value back.
 */
@Serializable
class PostProcessComponent(
    var overrides: Set<PostProcessParam> = emptySet(),
    var values: PostProcessProfile = PostProcessProfile(),
) : SceneComponent() {

    /** True when this (enabled) component overrides [param]. */
    fun overrides(param: PostProcessParam): Boolean = enabled && param in overrides

    /**
     * Ticks or unticks the override of [param]. Ticking seeds the scene value from [projectDefaults], so ticking
     * alone changes nothing on screen.
     */
    fun setOverride(param: PostProcessParam, on: Boolean, projectDefaults: PostProcessProfile) {
        if (on == (param in overrides)) return
        if (on) {
            values = values.withValueOf(param, projectDefaults)
            overrides = overrides + param
        } else {
            overrides = overrides - param
        }
    }

    /** The saved state (for undo snapshots). */
    fun state(): PostProcessOverrides = PostProcessOverrides(overrides, values)

    /** Restores a saved [state]. */
    fun restore(state: PostProcessOverrides) {
        overrides = state.overrides
        values = state.values
    }

    override fun reset() {
        overrides = emptySet()
        values = PostProcessProfile()
    }
}

/** Immutable snapshot of a [PostProcessComponent]'s saved state. */
data class PostProcessOverrides(
    val overrides: Set<PostProcessParam> = emptySet(),
    val values: PostProcessProfile = PostProcessProfile(),
)
