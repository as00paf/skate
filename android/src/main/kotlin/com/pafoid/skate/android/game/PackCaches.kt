package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.physics3d.FoliageColliders

/**
 * Engine-wide statics a game fills from its pack, emptied when the game ends: the process outlives the activity, and
 * the next launch must find nothing of the last game in memory (docs/android.md, "Release").
 */
internal object PackCaches {
    fun clear() {
        FoliageAssets.clear()
        FoliageColliders.clear()
        SkeletonConfigs.clear()
    }
}
