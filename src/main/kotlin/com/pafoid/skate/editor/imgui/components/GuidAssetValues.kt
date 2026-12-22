package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import java.lang.reflect.Field

object GuidAssetValues {
    fun holdsGuid(field: Field): Boolean = AssetRefs.kindOf(field) != null && field.name in AssetPaths.GUID_KEYS

    fun shown(paths: AssetPaths, value: String): String = paths.pathOf(value) ?: value

    fun shown(paths: AssetPaths?, field: Field, value: String): String =
        if (paths != null && holdsGuid(field)) shown(paths, value) else value

    fun stored(paths: AssetPaths?, field: Field, text: String): String =
        if (paths != null && holdsGuid(field)) paths.guidReference(text) else text

    fun pickerPath(paths: AssetPaths, field: Field, value: String): String {
        if (!holdsGuid(field)) return value
        return shown(paths, value).let { if (EngineDefaults.isReference(it)) it else paths.absolute(it) }
    }
}
