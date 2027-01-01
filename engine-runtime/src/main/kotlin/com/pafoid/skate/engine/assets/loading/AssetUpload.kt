package com.pafoid.skate.engine.assets.loading

/**
 * Makes a GPU asset in steps short enough to spread over frames: [make] yields between them. Main thread only. One
 * that was started is finished, never dropped: its half-made textures and buffers would leak.
 */
class AssetUpload<T : Any>(make: suspend SequenceScope<Unit>.() -> T) {
    private var made: T? = null
    private val steps = iterator { made = make() }

    /** True when there is no step left: [finish] then returns at once. Throws what making it threw. */
    fun step(): Boolean {
        if (steps.hasNext()) steps.next()
        return made != null
    }

    /** Takes every step left. Throws what making it threw. */
    fun finish(): T {
        while (steps.hasNext()) steps.next()
        return checkNotNull(made) { "The upload ended without a result" }
    }
}
