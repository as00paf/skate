package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.MaterialState
import com.pafoid.skate.engine.assets.data.models.Material
import java.util.IdentityHashMap

class MaterialEditSession {

    data class Edit(val material: Material, val before: MaterialState, val after: MaterialState, val target: String? = null)

    private class Pending(val before: MaterialState, var draft: MaterialState, val target: String?)

    private val pending = IdentityHashMap<Material, Pending>()

    fun current(material: Material): MaterialState = pending[material]?.draft ?: MaterialState.of(material)

    fun isEditing(material: Material): Boolean = material in pending

    /**
     * Applies [draft] (clamped) to [material] now; the first preview of a gesture remembers the prior values and the
     * [target] object name, so the edit is reported on the right object even if the selection changes meanwhile.
     */
    fun preview(material: Material, draft: MaterialState, target: String? = null) {
        val valid = draft.validated()
        val entry = pending.getOrPut(material) { Pending(MaterialState.of(material), valid, target) }
        entry.draft = valid
        valid.applyTo(material)
    }

    fun settle(anyItemActive: Boolean): List<Edit> {
        if (anyItemActive || pending.isEmpty()) return emptyList()
        val edits = pending.mapNotNull { (material, p) -> Edit(material, p.before, p.draft, p.target).takeIf { p.before != p.draft } }
        pending.clear()
        return edits
    }
}
