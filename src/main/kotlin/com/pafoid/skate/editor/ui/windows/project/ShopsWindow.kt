package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.GameDataIds
import com.pafoid.skate.editor.operations.ShopOps
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import imgui.ImGui
import imgui.flag.ImGuiCond
import kotlinx.serialization.json.Json

class ShopsWindow(
    engine: Engine,
    ids: GameDataIds,
    private val hasProject: () -> Boolean = { true },
    private val shops: () -> ShopService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = DefinitionFields(strings, engine.gameStrings, "shops")
    private val items = IdChoices.items(ids)
    private val currencies = IdChoices.currencies(ids)
    private val refresh = ChoiceRefresh(ids, items)

    override val icon: String = Icons.STORE
    override val relatedWindows: List<String> = listOf("window.currencies", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else loadedOrProblem(shops)?.let(::content)
        }
        ImGui.end()
    }

    private fun content(service: ShopService) {
        val definitions = service.all
        refresh.update()
        currencies.refresh()
        fields.refusals.showFailure("shops")
        if (strings.button("shops.add")) define(definitions + CurrencyDefaults.shop(definitions))
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("shops.empty"))
            return
        }
        definitions.forEachIndexed { index, shop ->
            val key = "shop_$index"
            if (MImGui.collapsingHeader(key, "${shop.id}###$key")) {
                ImGui.pushID(index)
                body(service, definitions, index, shop)
                ImGui.popID()
            }
        }
    }

    private fun body(service: ShopService, all: List<ShopDefinition>, index: Int, shop: ShopDefinition) {
        fun update(change: ShopDefinition) = define(all.replaced(index, change))
        fields.id("id", shop.id, all.map { it.id } - shop.id) {
            fields.refusals.submit(ShopOps.rename, ShopOps.RenameArgs(shop.id, it))
        }
        fields.textKey("name_key", shop.nameKey) { update(shop.copy(nameKey = it)) }
        shop.entries.forEachIndexed { i, entry ->
            ImGui.pushID(i)
            entryRow(service, shop, entry) { update(shop.copy(entries = shop.entries.replaced(i, it))) }
            ImGui.popID()
        }
        addEntry(shop, ::update)
        strings.moveButtons("shops", all, index, ::define)
        if (strings.button("shops.remove")) define(all.replaced(index, null))
    }

    private fun entryRow(service: ShopService, shop: ShopDefinition, entry: ShopEntry, update: (ShopEntry?) -> Unit) {
        ImGui.separator()
        val left = service.stockLeft(shop.id, entry.itemId)
        val stock = if (entry.stock < 0) strings.getString("shops.stock.unlimited") else left.toString()
        ImGui.text(strings.getString("shops.entry.summary", entry.itemId, stock))
        fields.reference("item", entry.itemId, items, { typed ->
            val taken = shop.entries.any { it.itemId == typed }
            if (taken) strings.getString("definitions.id.taken", typed) else null
        }) { update(entry.copy(itemId = it)) }
        price(entry, update)
        fields.whole("stock", entry.stock, NumberText.from(-1)) { update(entry.copy(stock = it)) }
        fields.number("sell_back", entry.sellBack, NumberText.DOUBLE, NumberText.between(0, 1)) {
            update(entry.copy(sellBack = it))
        }
        if (strings.button("shops.entry.remove")) update(null)
    }

    private fun addEntry(shop: ShopDefinition, update: (ShopDefinition) -> Unit) {
        val item = items.ids.firstOrNull { id -> shop.entries.none { it.itemId == id } }
        val currency = currencies.ids.firstOrNull()
        ImGui.beginDisabled(item == null || currency == null)
        val add = strings.button("shops.entry.add")
        ImGui.endDisabled()
        if (currency == null) MImGui.wrappedText(strings.getString("shops.entry.no_currency"))
        if (item == null) MImGui.wrappedText(strings.getString("shops.entry.no_item"))
        if (add && item != null && currency != null) {
            update(shop.copy(entries = shop.entries + ShopEntry(item, mapOf(currency to 1L))))
        }
    }

    private fun price(entry: ShopEntry, update: (ShopEntry) -> Unit) {
        val picker = IdPicker(strings, currencies, entry.price.keys) {
            ShopPrice.format(ShopPrice.picked(entry.price, it, currencies.ids))
        }
        val refused = fields.checkedText(
            "price",
            ShopPrice.format(entry.price),
            { ShopPrice.problem(strings, it, entry.price, currencies) },
            picker,
        ) { typed -> ShopPrice.parse(typed)?.let { update(entry.copy(price = it)) } }
        if (!refused) entry.price.keys.forEach { fields.unknown("price", it, currencies) }
    }

    private fun define(shops: List<ShopDefinition>) {
        fields.refusals.submit(ShopOps.define, Json.encodeToJsonElement(ShopSet.serializer(), ShopSet(shops)))
    }

    companion object {
        const val NAME = "window.shops"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
    }
}
