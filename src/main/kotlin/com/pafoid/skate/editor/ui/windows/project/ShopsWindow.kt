package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.ShopOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.type.ImString
import kotlinx.serialization.json.Json

/**
 * The game's shops (`Assets/Data/game.shops`): add, reorder and edit shops and what they sell. A price is written
 * `currency=amount` pairs separated by commas (`coin=5, gem=1`). Every edit is one undo step
 * (`shop.define`).
 */
class ShopsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val shops: () -> ShopService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val texts = HashMap<String, ImString>()

    override val icon: String = Icons.STAR
    override val relatedWindows: List<String> = listOf("window.currencies", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings, engine.eventSystem) else content(shops())
        }
        ImGui.end()
    }

    private fun content(service: ShopService) {
        val definitions = service.all
        if (strings.tipped(ImGui.button(strings.label("shops.add")), "shops.add")) {
            define(ShopSet(definitions + CurrencyDefaults.shop(definitions)))
        }
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("shops.empty"))
            return
        }
        definitions.forEachIndexed { index, shop ->
            if (ImGui.collapsingHeader("${shop.id}###shop_${shop.id}")) {
                ImGui.pushID(shop.id)
                body(service, definitions, index, shop)
                ImGui.popID()
            }
        }
    }

    private fun body(service: ShopService, all: List<ShopDefinition>, index: Int, shop: ShopDefinition) {
        fun update(change: ShopDefinition) = define(ShopSet(all.toMutableList().also { it[index] = change }))
        field("shops.field.name_key", "name", shop.nameKey) { update(shop.copy(nameKey = it)) }
        shop.entries.forEachIndexed { i, entry ->
            ImGui.pushID(entry.itemId)
            entryRow(service, shop, entry) { change ->
                update(shop.copy(entries = shop.entries.toMutableList().also {
                    if (change == null) it.removeAt(i) else it[i] = change
                }))
            }
            ImGui.popID()
        }
        if (strings.tipped(ImGui.button(strings.label("shops.entry.add")), "shops.entry.add")) {
            val currencyId = engine.currency.all.firstOrNull()?.id.orEmpty()
            update(shop.copy(entries = shop.entries + CurrencyDefaults.entry(shop, currencyId)))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("shops.move_up")), "shops.move_up") && index > 0) {
            define(ShopSet(all.toMutableList().also { it.add(index - 1, it.removeAt(index)) }))
        }
        ImGui.sameLine()
        val down = strings.tipped(ImGui.button(strings.label("shops.move_down")), "shops.move_down")
        if (down && index < all.lastIndex) {
            define(ShopSet(all.toMutableList().also { it.add(index + 1, it.removeAt(index)) }))
        }
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("shops.remove")), "shops.remove")) {
            define(ShopSet(all.filterIndexed { i, _ -> i != index }))
        }
    }

    private fun entryRow(service: ShopService, shop: ShopDefinition, entry: ShopEntry, update: (ShopEntry?) -> Unit) {
        ImGui.separator()
        val left = service.stockLeft(shop.id, entry.itemId)
        val stock = if (entry.stock < 0) strings.getString("shops.stock.unlimited") else left.toString()
        ImGui.text(strings.getString("shops.entry.summary", entry.itemId, stock))
        field("shops.field.item", "item", entry.itemId) { update(entry.copy(itemId = it.trim())) }
        field("shops.field.price", "price", formatPrice(entry.price)) { text ->
            parsePrice(text)?.let { update(entry.copy(price = it)) }
        }
        field("shops.field.stock", "stock", entry.stock.toString()) { text ->
            text.trim().toIntOrNull()?.let { update(entry.copy(stock = it.coerceAtLeast(-1))) }
        }
        field("shops.field.sell_back", "sell_back", entry.sellBack.toString()) { text ->
            text.trim().toDoubleOrNull()?.let { update(entry.copy(sellBack = it.coerceIn(0.0, 1.0))) }
        }
        if (strings.tipped(ImGui.button(strings.label("shops.entry.remove")), "shops.entry.remove")) update(null)
    }

    private fun field(labelKey: String, field: String, value: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(ImGui.getID(field).toString()) { ImString(value, TEXT_LIMIT) }
        ImGui.inputText(strings.label(labelKey), buffer)
        if (ImGui.isItemDeactivatedAfterEdit()) commit(buffer.get()) else if (!ImGui.isItemActive()) buffer.set(value)
    }

    /** Saves [set] through `shop.define`, one undo step. */
    internal fun define(set: ShopSet) =
        EditorViews.run(ShopOps.define, Json.encodeToJsonElement(ShopSet.serializer(), set))

    companion object {
        const val NAME = "window.shops"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 420f
        private const val TEXT_LIMIT = 256

        fun formatPrice(price: Map<String, Long>): String = price.entries.joinToString(", ") { "${it.key}=${it.value}" }

        /** Null when a part is not `currency=amount`. */
        fun parsePrice(text: String): Map<String, Long>? {
            val parts = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val pairs = parts.map { part ->
                val sides = part.split('=', limit = 2).map { it.trim() }
                val amount = sides.getOrNull(1)?.toLongOrNull()
                if (sides[0].isEmpty() || amount == null) return null
                sides[0] to amount
            }
            return pairs.toMap(LinkedHashMap())
        }
    }
}
