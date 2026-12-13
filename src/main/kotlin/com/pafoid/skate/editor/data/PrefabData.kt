package com.pafoid.skate.editor.data

import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabType

data class PrefabData(
    val type: PrefabType,
    val material: MaterialType? = null,
) {
    companion object {
        const val PAYLOAD = "PREFAB"
    }
}
