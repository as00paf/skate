package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.net.PredictionModelRef
import java.lang.reflect.Field

object PredictionModelRefs {

    fun isPredictionModelRef(field: Field): Boolean = field.isAnnotationPresent(PredictionModelRef::class.java)

    fun isUnknown(id: String?, registered: Collection<String>): Boolean = !id.isNullOrEmpty() && id !in registered
}
