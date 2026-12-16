package com.pafoid.skate.engine.gameplay.skate.items
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import java.io.File

/** Project `Assets/Items/` files override bundled ones with the same id. */
object SkateItems {
    const val SET_ID = "skate"
    const val HAT = "skate.hat"
    const val GLASSES = "skate.glasses"
    const val JACKET = "skate.jacket"

    /** Engine defaults: a hat and glasses on placeholder meshes, a skinned jacket. */
    val BUNDLED: List<String> = listOf(Assets.Items.HAT, Assets.Items.GLASSES, Assets.Items.JACKET)

    fun load(db: ItemDatabase, projectRoot: File?) {
        db.loadAll(BUNDLED)
        projectRoot?.let { db.loadFolder(ProjectLayout.typeDir(it, AssetFolder.ITEMS)) }
    }
}
