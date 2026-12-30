package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.currency.Cost
import com.pafoid.skate.engine.gameplay.currency.CurrencyChanged
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.ShopPurchased
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSold
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.getComponent
import org.joml.Vector4f
import kotlin.math.abs

object CurrencyRows {
    const val ROW_KEY = "currency.row"
    const val ROW_DELTA_KEY = "currency.row.delta"
    const val SHOP_ROW_KEY = "shop.row"
    const val SHOP_ROW_LIMITED_KEY = "shop.row.limited"
    const val SHOP_ROW_SOLD_OUT_KEY = "shop.row.soldOut"
    const val SHOP_EMPTY_KEY = "shop.empty"
    const val PRICE_PART_KEY = "shop.price"

    fun amount(value: Long, decimals: Int): String {
        if (decimals <= 0) return value.toString()
        val scale = Math.pow(10.0, decimals.toDouble()).toLong()
        val whole = abs(value) / scale
        val fraction = (abs(value) % scale).toString().padStart(decimals, '0')
        return (if (value < 0) "-" else "") + "$whole.$fraction"
    }

    fun balance(definition: CurrencyDefinition, value: Long, delta: Long = 0): UiListItem {
        val name = "@${definition.nameKey}"
        val shown = amount(value, definition.decimals)
        if (delta == 0L) return UiListItem(ROW_KEY, listOf(name, shown))
        val sign = if (delta > 0) "+" else "-"
        return UiListItem(ROW_DELTA_KEY, listOf(name, shown, sign + amount(abs(delta), definition.decimals)))
    }

    fun balances(currency: CurrencyService, deltas: Map<String, Long> = emptyMap()): List<UiListItem> =
        currency.all.map { balance(it, currency.balance(it.id), deltas[it.id] ?: 0) }

    fun price(cost: Cost, currency: CurrencyService, text: (String) -> String): String =
        cost.entries.joinToString(", ") { (id, value) ->
            val definition = currency.all.firstOrNull { it.id == id }
            val unit = definition?.let { text(it.symbolKey.ifEmpty { it.nameKey }) } ?: id
            text(PRICE_PART_KEY).format(amount(value, definition?.decimals ?: 0), unit)
        }

    fun shop(
        shopId: String,
        shops: ShopService,
        currency: CurrencyService,
        items: ItemDatabase,
        text: (String) -> String,
    ): List<UiListItem> {
        val entries = shops.all.firstOrNull { it.id == shopId }?.entries.orEmpty()
        val rows = entries.map { entry ->
            val name = "@${items[entry.itemId]?.nameKey?.ifEmpty { null } ?: entry.itemId}"
            val price = price(entry.price, currency, text)
            val left = shops.stockLeft(shopId, entry.itemId)
            when {
                left == 0 -> UiListItem(SHOP_ROW_SOLD_OUT_KEY, listOf(name))
                left > 0 -> UiListItem(SHOP_ROW_LIMITED_KEY, listOf(name, price, left.toString()))
                else -> UiListItem(SHOP_ROW_KEY, listOf(name, price))
            }
        }
        return rows.ifEmpty { listOf(UiListItem(SHOP_EMPTY_KEY)) }
    }
}

/** The HUD balance: one row per currency, with the last change shown beside it for a moment. */
object CurrencyWidget {
    const val NAME = "CurrencyWidget"
    const val WIDTH = 300f
    const val ROW_HEIGHT = 32f
    const val MAX_ROWS = 4

    fun create(currency: CurrencyService): GameObject = GameObject(NAME).apply {
        tag = NAME
        addComponent(UICanvasComponent(sortOrder = 10))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Panel").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 24f, 24f, WIDTH, ROW_HEIGHT * MAX_ROWS))
            addComponent(
                UIListComponent(
                    items = CurrencyRows.balances(currency),
                    itemHeight = ROW_HEIGHT,
                    selectionColor = Vector4f(0f, 0f, 0f, 0f),
                ),
            )
        })
    }

    fun refresh(widget: GameObject, currency: CurrencyService, deltas: Map<String, Long> = emptyMap()) {
        val list = widget.children.firstOrNull { it.name == "Panel" }?.getComponent<UIListComponent>() ?: return
        list.computedItems = CurrencyRows.balances(currency, deltas)
    }
}

/** A shop's stock list; confirm (Enter, gamepad A) or a click on the selected row buys one. */
object ShopWidget {
    const val NAME = "ShopWidget"
    private const val PREFIX = "Shop_"

    /** The object name that tells which shop a widget shows. */
    fun nameFor(shopId: String): String = PREFIX + shopId

    fun create(shopId: String): GameObject = GameObject(nameFor(shopId)).apply {
        tag = NAME
        addComponent(UIElementComponent().placed(0.5f, 0.5f, 0f, 0f, 700f, 500f))
        addComponent(UIListComponent(itemHeight = 40f))
    }

    fun shopOf(widget: GameObject): String = widget.name.removePrefix(PREFIX)
}

/**
 * Keeps the currency HUD and the shop lists of the scene current, and turns a confirm on a shop row into a purchase
 * for the controlled character's inventory. Runs while paused so a shop opened from a menu stays live.
 */
class CurrencyUiSystem(
    private val events: EventSystem,
    private val currency: CurrencyService,
    private val shops: ShopService,
    private val items: ItemDatabase,
    private val text: (String) -> String = { it },
    private val deltaSeconds: Float = DELTA_SECONDS,
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsWhilePaused get() = true

    /** `StringManager.revision` of [text]: the prices are built again when the language changes. */
    var textRevision: () -> Int = { 0 }

    private val players = query(PlayerController::class, InventoryComponent::class)
    private val deltas = LinkedHashMap<String, Long>()
    private val remaining = HashMap<String, Float>()
    private val subscriptions = mutableListOf<() -> Unit>()
    private var uiScene: Scene? = null

    /** Null until the first update of a scene: the item names may load in the `init` of a later system. */
    private var shownRevision: Int? = null

    init {
        listen<CurrencyChanged> {
            deltas.merge(it.currency, it.delta, Long::plus)
            remaining[it.currency] = deltaSeconds
        }
        listen<ShopPurchased> { }
        listen<ShopSold> { }
    }

    private inline fun <reified E : Event> listen(noinline handler: (E) -> Unit) {
        val wrapped: (E) -> Unit = { handler(it); refresh() }
        events.subscribe(E::class, wrapped)
        subscriptions += { events.unsubscribe(E::class, wrapped) }
    }

    fun buy(shopId: String, row: Int, quantity: Int = 1): Boolean {
        val entry = shops.all.firstOrNull { it.id == shopId }?.entries?.getOrNull(row)
        val inventory = players.entities.firstOrNull(::isControlledCharacter)
            ?.getComponent<InventoryComponent>()?.inventory
        return entry != null && inventory != null && shops.buy(shopId, entry.itemId, quantity, inventory, items)
    }

    private fun refresh() {
        val scene = uiScene ?: return
        scene.findByTag(CurrencyWidget.NAME).forEach { CurrencyWidget.refresh(it, currency, deltas) }
        scene.findByTag(ShopWidget.NAME).forEach { widget ->
            val list = widget.getComponent<UIListComponent>() ?: return@forEach
            val shop = ShopWidget.shopOf(widget)
            list.computedItems = CurrencyRows.shop(shop, shops, currency, items, text)
            if (scene.isRunning) list.select(list.selectedIndex)
            list.onActivated = { buy(shop, it) }
        }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        uiScene = scene
        shownRevision = null
        refresh()
    }

    override fun update(dt: Float) {
        val fresh = uiScene?.findByTag(ShopWidget.NAME).orEmpty()
            .filter { it.getComponent<UIListComponent>()?.onActivated == null }
        val revision = textRevision()
        if (fresh.isNotEmpty() || shownRevision != revision) refresh()
        shownRevision = revision
        if (remaining.isEmpty()) return
        remaining.replaceAll { _, left -> left - dt }
        val done = remaining.filterValues { it <= 0f }.keys
        if (done.isNotEmpty()) {
            done.forEach { deltas.remove(it); remaining.remove(it) }
            refresh()
        }
    }

    override fun destroy() {
        subscriptions.forEach { it() }
        subscriptions.clear()
        super.destroy()
    }

    companion object {
        const val DELTA_SECONDS = 2f
    }
}
