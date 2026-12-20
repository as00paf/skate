package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.WalletComponent
import imgui.ImGui

private const val WALLET = "component.WalletComponent"

/**
 * WalletComponent inspector: one row per currency the game defines (plus any id the wallet holds that the game no
 * longer defines), each an undoable change of the `balances` field.
 */
fun WalletComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val defined = engine.currency.all
    val ids = defined.map { it.id } + balances.keys.filter { id -> defined.none { it.id == id } }
    if (ids.isEmpty()) {
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled(strings.getString("wallet.inspector.empty"))
        ImGui.popTextWrapPos()
    }
    var edited: Map<String, Long>? = null
    ids.forEach { id ->
        ImGui.pushID(id)
        val value = intArrayOf(balance(id).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt())
        MImGui.row(id, "currency.$id") {
            if (ImGui.dragInt("##balance", value)) {
                val definition = defined.firstOrNull { it.id == id }
                val clamped = definition?.let { value[0].toLong().coerceIn(it.min, it.max) } ?: value[0].toLong()
                edited = balances.toMutableMap().also { it[id] = clamped }
            }
        }
        Tooltips.showIfPresent(strings, "$WALLET.balance.tooltip")
        ImGui.popID()
    }
    edited?.let { map ->
        val field = WalletComponent::class.java.getDeclaredField("balances")
        engine.eventSystem.publish(ComponentFieldAction.Set(this, field, map.toMutableMap()))
    }
}
