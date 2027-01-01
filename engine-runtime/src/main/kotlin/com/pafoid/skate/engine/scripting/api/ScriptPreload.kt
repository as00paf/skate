package com.pafoid.skate.engine.scripting.api

/** What one [ScriptScene.preload] has loaded so far. */
interface ScriptPreload {
    /** 0 to 1; never falls. */
    val progress: Float

    /** Everything is loaded, except [failures]. */
    val ready: Boolean

    /** The scene changed first: it never gets ready. What was loaded by then stays loaded. */
    val cancelled: Boolean

    /** What could not be loaded: its path and why. Spawning still works, with the engine's stand-ins. */
    val failures: List<String>
}
