package com.pafoid.skate.engine.assets.data.models

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class `3dModel`(
    var path: String = "",
    @Transient var mesh: List<MeshPart> = emptyList(),
    /** Read from [path]; not saved. */
    @Transient var skeleton: Skeleton? = null,
) {
    @Transient var importSettings: ModelImportSettings = ModelImportSettings()
}
