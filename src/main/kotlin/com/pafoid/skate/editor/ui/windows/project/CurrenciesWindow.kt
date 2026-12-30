package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.CurrencyOps
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import imgui.ImGui
import imgui.flag.ImGuiCond
import kotlinx.serialization.json.Json

class CurrenciesWindow(
    engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val currency: () -> CurrencyService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = DefinitionFields(strings, engine.gameStrings, "currencies")

    override val icon: String = Icons.COINS
    override val relatedWindows: List<String> = listOf("window.shops", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else loadedOrProblem(currency)?.let(::content)
        }
        ImGui.end()
    }

    private fun content(service: CurrencyService) {
        val definitions = service.all
        fields.refusals.showFailure("currencies")
        if (strings.button("currencies.add")) define(definitions + CurrencyDefaults.currency(definitions))
        ImGui.sameLine()
        if (strings.button("currencies.reset_all")) fields.refusals.submit(CurrencyOps.reset, Unit)
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("currencies.empty"))
            return
        }
        definitions.forEachIndexed { index, definition ->
            val key = "currency_$index"
            if (MImGui.collapsingHeader(key, "${definition.id}###$key")) {
                ImGui.pushID(index)
                ImGui.text(strings.getString("currencies.balance", service.balance(definition.id)))
                debugButtons(definition)
                body(definitions, index, definition)
                ImGui.popID()
            }
        }
    }

    private fun body(all: List<CurrencyDefinition>, index: Int, definition: CurrencyDefinition) {
        fun update(change: CurrencyDefinition) = define(all.replaced(index, change))
        fields.id("id", definition.id, all.map { it.id } - definition.id) {
            fields.refusals.submit(CurrencyOps.rename, CurrencyOps.RenameArgs(definition.id, it))
        }
        fields.textKey("name_key", definition.nameKey) { update(definition.copy(nameKey = it)) }
        fields.textKey("symbol_key", definition.symbolKey) { update(definition.copy(symbolKey = it)) }
        fields.text("icon", definition.icon) { update(definition.copy(icon = it)) }
        amount("initial", definition.initial) { update(definition.copy(initial = it)) }
        amount("min", definition.min) { update(definition.copy(min = it)) }
        fields.number("max", definition.max, NumberText.LIMIT) { update(definition.copy(max = it)) }
        fields.whole("decimals", definition.decimals, NumberText.between(0, CurrencySet.MAX_DECIMALS)) {
            update(definition.copy(decimals = it))
        }
        fields.flag("persistent", definition.persistent) { update(definition.copy(persistent = it)) }
        strings.moveButtons("currencies", all, index, ::define)
        if (strings.button("currencies.remove")) define(all.replaced(index, null))
    }

    private fun debugButtons(definition: CurrencyDefinition) {
        if (strings.button("currencies.add_ten")) {
            fields.refusals.submit(CurrencyOps.add, CurrencyOps.AmountArgs(definition.id, DEBUG_STEP))
        }
        ImGui.sameLine()
        if (strings.button("currencies.spend_ten")) {
            fields.refusals.submit(CurrencyOps.spend, CurrencyOps.AmountArgs(definition.id, DEBUG_STEP))
        }
        ImGui.sameLine()
        if (strings.button("currencies.reset")) {
            fields.refusals.submit(CurrencyOps.set, CurrencyOps.AmountArgs(definition.id, definition.initial))
        }
    }

    private fun amount(field: String, value: Long, commit: (Long) -> Unit) =
        fields.number(field, value, NumberText.LONG, commit = commit)

    private fun define(currencies: List<CurrencyDefinition>) {
        val set = Json.encodeToJsonElement(CurrencySet.serializer(), CurrencySet(currencies))
        fields.refusals.submit(CurrencyOps.define, set)
    }

    companion object {
        const val NAME = "window.currencies"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
        private const val DEBUG_STEP = 10L
    }
}
