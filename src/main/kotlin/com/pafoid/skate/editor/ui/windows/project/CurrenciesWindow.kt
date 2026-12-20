package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.CurrencyAction
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.type.ImString

/**
 * The game's currencies (`Assets/Data/game.currencies`): add, reorder and edit them, and add, spend, set or reset the
 * player's balance for a debug run. Every edit is one undo step; CurrencyActionHandler does the work.
 */
class CurrenciesWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val currency: () -> CurrencyService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val texts = HashMap<String, ImString>()

    override val icon: String = Icons.STAR
    override val relatedWindows: List<String> = listOf("window.shops", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings, engine.eventSystem) else content(currency())
        }
        ImGui.end()
    }

    private fun content(service: CurrencyService) {
        val definitions = service.all
        if (strings.tipped(ImGui.button(strings.label("currencies.add")), "currencies.add")) {
            publish(CurrencySet(definitions + CurrencyDefaults.currency(definitions)))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("currencies.reset_all")), "currencies.reset_all")) {
            engine.eventSystem.publish(CurrencyAction.Reset)
        }
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("currencies.empty"))
            return
        }
        definitions.forEachIndexed { index, definition ->
            val header = "${definition.id}###currency_${definition.id}"
            if (ImGui.collapsingHeader(header)) {
                ImGui.pushID(definition.id)
                body(service, definitions, index, definition)
                ImGui.popID()
            }
        }
    }

    private fun body(
        service: CurrencyService,
        all: List<CurrencyDefinition>,
        index: Int,
        definition: CurrencyDefinition,
    ) {
        fun update(change: CurrencyDefinition) = publish(CurrencySet(all.toMutableList().also { it[index] = change }))
        ImGui.text(strings.getString("currencies.balance", service.balance(definition.id)))
        debugButtons(definition)
        field("currencies.field.name_key", "name", definition.nameKey) { update(definition.copy(nameKey = it)) }
        field("currencies.field.symbol_key", "symbol", definition.symbolKey) { update(definition.copy(symbolKey = it)) }
        field("currencies.field.icon", "icon", definition.icon) { update(definition.copy(icon = it)) }
        number("currencies.field.initial", "initial", definition.initial) { update(definition.copy(initial = it)) }
        number("currencies.field.min", "min", definition.min) { update(definition.copy(min = it)) }
        number("currencies.field.max", "max", definition.max) { update(definition.copy(max = it)) }
        number("currencies.field.decimals", "decimals", definition.decimals.toLong()) {
            update(definition.copy(decimals = it.coerceIn(0, MAX_DECIMALS.toLong()).toInt()))
        }
        if (ImGui.checkbox(strings.label("currencies.field.persistent"), definition.persistent)) {
            update(definition.copy(persistent = !definition.persistent))
        }
        if (strings.tipped(ImGui.button(strings.label("currencies.move_up")), "currencies.move_up") && index > 0) {
            publish(CurrencySet(all.toMutableList().also { it.add(index - 1, it.removeAt(index)) }))
        }
        ImGui.sameLine()
        val down = strings.tipped(ImGui.button(strings.label("currencies.move_down")), "currencies.move_down")
        if (down && index < all.lastIndex) {
            publish(CurrencySet(all.toMutableList().also { it.add(index + 1, it.removeAt(index)) }))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("currencies.remove")), "currencies.remove")) {
            publish(CurrencySet(all.filterIndexed { i, _ -> i != index }))
        }
    }

    private fun debugButtons(definition: CurrencyDefinition) {
        val events = engine.eventSystem
        if (strings.tipped(ImGui.button(strings.label("currencies.add_ten")), "currencies.add_ten")) {
            events.publish(CurrencyAction.Add(definition.id, DEBUG_STEP))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("currencies.spend_ten")), "currencies.spend_ten")) {
            events.publish(CurrencyAction.Spend(definition.id, DEBUG_STEP))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("currencies.reset")), "currencies.reset")) {
            events.publish(CurrencyAction.SetBalance(definition.id, definition.initial))
        }
    }

    private fun field(labelKey: String, field: String, value: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(value, TEXT_LIMIT) }
        ImGui.inputText(strings.label(labelKey), buffer)
        if (ImGui.isItemDeactivatedAfterEdit()) commit(buffer.get()) else if (!ImGui.isItemActive()) buffer.set(value)
    }

    private fun number(labelKey: String, field: String, value: Long, commit: (Long) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(value.toString(), TEXT_LIMIT) }
        ImGui.inputText(strings.label(labelKey), buffer)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            buffer.get().trim().toLongOrNull()?.let(commit)
        } else if (!ImGui.isItemActive()) {
            buffer.set(value.toString())
        }
    }

    private fun bufferKey(field: String) = ImGui.getID(field).toString()

    private fun publish(set: CurrencySet) = engine.eventSystem.publish(CurrencyAction.Define(set))

    companion object {
        const val NAME = "window.currencies"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
        private const val TEXT_LIMIT = 256
        private const val DEBUG_STEP = 10L
        private const val MAX_DECIMALS = 9
    }
}
