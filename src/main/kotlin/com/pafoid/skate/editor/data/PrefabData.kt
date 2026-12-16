package com.pafoid.skate.editor.data

import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType

data class PrefabData(
    val type: PrefabType,
    val material: MaterialType? = null,
) {
    companion object {
        const val PAYLOAD = "PREFAB"
    }
}
