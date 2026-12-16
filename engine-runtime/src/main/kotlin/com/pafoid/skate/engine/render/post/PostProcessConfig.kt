package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import java.util.concurrent.CopyOnWriteArrayList

/**
 * [shared] is the editor's and game's instance; tests construct their own. The editor sets [projectDefaults] on load
 * and saves changes through [addDefaultsListener].
 */
class PostProcessConfig(
    projectDefaults: PostProcessProfile = PostProcessProfile(),
    @Volatile var quality: PostProcessQuality = PostProcessQuality.DEFAULT,
) {
    private val listeners = CopyOnWriteArrayList<(PostProcessProfile) -> Unit>()

    /** Listeners run when it changes to a different profile. */
    @Volatile
    var projectDefaults: PostProcessProfile = projectDefaults
        set(value) {
            if (value == field) return
            field = value
            listeners.forEach { it(value) }
        }

    /** A ceiling on [ssrSteps] whatever the quality (mobile players set 0). */
    @Volatile
    var maxSsrSteps: Int = Int.MAX_VALUE

    val ssrSteps: Int get() = minOf(PostProcessQualityCap.ssrSteps(quality), maxSsrSteps.coerceAtLeast(0))

    fun addDefaultsListener(listener: (PostProcessProfile) -> Unit) {
        listeners += listener
    }

    fun removeDefaultsListener(listener: (PostProcessProfile) -> Unit) {
        listeners -= listener
    }

    companion object {
        val shared = PostProcessConfig()
    }
}
