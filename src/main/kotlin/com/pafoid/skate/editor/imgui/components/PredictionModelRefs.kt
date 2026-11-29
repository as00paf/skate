package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.net.PredictionModelRef
import java.lang.reflect.Field

/** Pure logic of prediction model reference fields (NET-09): which fields are refs, and which ids get flagged. */
object PredictionModelRefs {

    fun isPredictionModelRef(field: Field): Boolean = field.isAnnotationPresent(PredictionModelRef::class.java)

    /** True when [id] should be flagged: set, and not one of the [registered] ids. An empty id means "no model". */
    fun isUnknown(id: String?, registered: Collection<String>): Boolean = !id.isNullOrEmpty() && id !in registered
}
