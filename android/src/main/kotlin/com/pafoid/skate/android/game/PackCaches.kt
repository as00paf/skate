package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.foliage.FoliageAssets
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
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
        // Keeps the pack's AssetsResolver as its reload key, and through the resolver's logger the whole game.
        // Paths with no project and no pack forget it.
        ProjectSurfaces.sync(AssetPaths())
    }
}
