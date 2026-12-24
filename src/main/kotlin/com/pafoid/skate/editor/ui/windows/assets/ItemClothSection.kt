package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.help.HelpTopics
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.ClothRows
import com.pafoid.skate.editor.imgui.components.SetupCard
import com.pafoid.skate.editor.imgui.components.inspectorRow
import com.pafoid.skate.editor.imgui.components.sectionHeader
import com.pafoid.skate.editor.imgui.components.wrappedHint
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.ClothReport
import com.pafoid.skate.editor.operations.ClothReports
import com.pafoid.skate.editor.operations.GarmentMesh
import com.pafoid.skate.editor.ui.actions.ClothActions
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import imgui.ImGui
import java.io.File

private const val CLOTH = "item.file.cloth"
private const val CHECK = "cloth.check"

internal class ItemClothSection(private val engine: Engine) {
    private class Check(val equip: EquipDef) {
        var report: ClothReport? = null
    }

    private var check: Check? = null
    private var wasCloth = false

    fun draw(itemId: String, equip: EquipDef, set: (EquipDef) -> Unit) {
        val strings = engine.stringManager
        sectionHeader(strings.getString(CLOTH))
        Tooltips.showIfPresent(strings, CLOTH + Tooltips.SUFFIX)
        if (!equip.skinned) {
            wrappedHint(strings.getString("$CLOTH.needs_skinned"))
            return
        }
        val profile = equip.cloth
        inspectorRow(strings, "item.cloth", "$CLOTH.simulated") {
            if (ImGui.checkbox("##cloth", profile != null)) {
                set(equip.copy(cloth = if (profile == null) ClothPreset.JACKET.profile() else null))
            }
        }
        if (profile == null) return
        wasCloth = true
        wrappedHint(strings.getString("cloth.presets.hint"))
        ClothRows.presets(strings, ClothPreset.entries) { set(equip.copy(cloth = it.profile())) }
        ImGui.pushID(CLOTH)
        ClothRows.profile(engine, profile, garment = true)
        ImGui.popID()
        check(itemId, equip)
        wrappedHint(strings.getString("$CLOTH.apply_hint"))
    }

    fun applied(item: ItemDef) {
        if (wasCloth || item.equip?.cloth != null) ClothActions.rebuildWearers(engine, item.id)
    }

    private fun check(itemId: String, equip: EquipDef) {
        val strings = engine.stringManager
        val current = check?.takeIf { it.equip == equip }
        val running = current != null && current.report == null
        ImGui.beginDisabled(running)
        if (strings.tipped(MImGui.fitButton(strings.label(CHECK)), CHECK)) start(itemId, equip.deepCopy())
        ImGui.endDisabled()
        if (running) wrappedHint(strings.getString("$CHECK.running"))
        current?.report?.let { ClothRows.report(strings, it) }
        SetupCard.docsLink(strings, HelpTopics.CLOTH)
    }

    private fun start(itemId: String, equip: EquipDef) {
        val started = Check(equip).also { check = it }
        val model = File(engine.assetsManager.paths.localPath(equip.model))
        engine.jobSystem.runIO {
            val garment = GarmentMesh.readOrNull(model)
            val report = ClothReports.alone(itemId, equip, garment)
            engine.jobSystem.runOnMain { started.report = report }
        }
    }
}
