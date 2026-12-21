package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.physics3d.FoliageColliders

internal object PackCaches {
    fun clear() {
        FoliageAssets.clear()
        FoliageColliders.clear()
        SkeletonConfigs.clear()
    }
}
