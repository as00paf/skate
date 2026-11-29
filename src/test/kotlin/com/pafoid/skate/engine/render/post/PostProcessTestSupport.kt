package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostProcessPass
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings

/**
 * GPU tests configure the stack as a [PostProcessSettings] (REN-45): these become the project defaults, with no
 * quality cap (ULTRA), since the pass re-resolves its settings every frame.
 */
fun PostProcessPass.useSettings(settings: PostProcessSettings) {
    config.projectDefaults = PostProcessProfile.from(settings)
    config.quality = PostProcessQuality.ULTRA
}

/** Sets the quality whose SSR step count is [steps] (0, 16 or 32). */
fun PostProcessPass.useSsrSteps(steps: Int) {
    config.quality = PostProcessQuality.entries.first { PostProcessQualityCap.ssrSteps(it) == steps }
}
