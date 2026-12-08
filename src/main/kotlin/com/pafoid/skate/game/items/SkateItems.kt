package com.pafoid.skate.game.items

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import java.io.File

/**
 * The skate demo's item set (GPL-24 §7): bundled `*.item.json` files, then the open project's `Assets/Items/`
 * folder, whose files override bundled ones with the same id.
 */
object SkateItems {
    /** Id of this set in [com.pafoid.skate.engine.gameplay.items.ItemSets] (ECS-20). */
    const val SET_ID = "skate"
    const val HAT = "skate.hat"
    const val GLASSES = "skate.glasses"
    const val JACKET = "skate.jacket"

    /** Bundled item files (engine defaults): a hat and glasses on placeholder meshes (GPL-24e), a skinned jacket (GPL-28). */
    val BUNDLED: List<String> = listOf(Assets.Items.HAT, Assets.Items.GLASSES, Assets.Items.JACKET)

    fun load(db: ItemDatabase, projectRoot: File?) {
        db.loadAll(BUNDLED)
        projectRoot?.let { db.loadFolder(ProjectLayout.typeDir(it, AssetFolder.ITEMS)) }
    }
}
