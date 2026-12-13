package com.pafoid.skate.engine.render.post

import com.pafoid.skate.engine.render.renderer.passes.PostProcessPass
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.PostProcessSettings

/**
 * These become the project defaults, with no quality cap (ULTRA), since the pass re-resolves its settings every frame.
 */
fun PostProcessPass.useSettings(settings: PostProcessSettings) {
    config.projectDefaults = PostProcessProfile.from(settings)
    config.quality = PostProcessQuality.ULTRA
}

/** [steps] is 0, 16 or 32. */
fun PostProcessPass.useSsrSteps(steps: Int) {
    config.quality = PostProcessQuality.entries.first { PostProcessQualityCap.ssrSteps(it) == steps }
}
