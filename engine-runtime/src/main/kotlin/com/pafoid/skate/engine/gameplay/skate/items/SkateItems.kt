package com.pafoid.skate.engine.gameplay.skate.items
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.gameplay.items.ItemSets

/** The skate item set; [ItemSets] loads it, and project `Assets/Items/` files override it by id. */
object SkateItems {
    const val SET_ID = "skate"
    const val HAT = "skate.hat"
    const val GLASSES = "skate.glasses"
    const val JACKET = "skate.jacket"

    /** Engine defaults: a hat and glasses on placeholder meshes, a skinned jacket. */
    val BUNDLED: List<String> = listOf(Assets.Items.HAT, Assets.Items.GLASSES, Assets.Items.JACKET)
}
