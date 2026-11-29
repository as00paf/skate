package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality

/**
 * Runtime inputs of the post-processing stack (REN-45 §3.3): the project defaults and the quality tier.
 * [shared] is the instance the editor and the game use; the pass takes one in its constructor so tests use their own.
 *
 * The saved copy of the defaults is the project's (`Project.postProcess`): the editor sets [projectDefaults] on load
 * and copies changes back through [addDefaultsListener].
 */
class PostProcessConfig(
    projectDefaults: PostProcessProfile = PostProcessProfile(),
    /** Quality tier: only switches expensive effects off and sets SSR steps ([PostProcessQualityCap]). */
    @Volatile var quality: PostProcessQuality = PostProcessQuality.DEFAULT,
) {
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(PostProcessProfile) -> Unit>()

    /** The project's post-processing values; listeners run when it changes to a different profile. */
    @Volatile
    var projectDefaults: PostProcessProfile = projectDefaults
        set(value) {
            if (value == field) return
            field = value
            listeners.forEach { it(value) }
        }

    /** Water SSR steps for the current [quality]. */
    val ssrSteps: Int get() = PostProcessQualityCap.ssrSteps(quality)

    /** Calls [listener] with the new defaults each time [projectDefaults] changes. */
    fun addDefaultsListener(listener: (PostProcessProfile) -> Unit) {
        listeners += listener
    }

    fun removeDefaultsListener(listener: (PostProcessProfile) -> Unit) {
        listeners -= listener
    }

    companion object {
        /** The editor's and game's config. */
        val shared = PostProcessConfig()
    }
}
