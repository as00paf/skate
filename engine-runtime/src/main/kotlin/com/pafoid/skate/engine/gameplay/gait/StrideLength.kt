package com.pafoid.skate.engine.gameplay.gait

/** Metres from one foot to the other, for who has no legs to read: about 1 m at a walk and 2 m at a run. */
object StrideLength {
    const val CRAWL = 0.55f
    const val RUN = 2f

    /** m/s. */
    const val RUN_SPEED = 8f

    fun at(speed: Float, crawl: Float = CRAWL, run: Float = RUN, runSpeed: Float = RUN_SPEED): Float =
        crawl + (run - crawl) * if (runSpeed <= 0f) 1f else (speed / runSpeed).coerceIn(0f, 1f)
}
