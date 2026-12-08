package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.events.InventoryFull
import com.pafoid.skate.engine.events.InventoryRefused
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.joml.Vector4f

/** A slot the inventory screen shows: an inventory slot by index, or an equipment slot by its id (e.g. `HEAD`). */
sealed interface InventoryTarget {
    data class Slot(val index: Int) : InventoryTarget
    data class Equip(val slotId: String) : InventoryTarget
}

/** What one click (mouse or gamepad confirm) on a slot does; see [InventoryScreenModel.click]. */
sealed interface InventoryClick {
    /** Nothing to pick up. */
    data object None : InventoryClick
    /** The slot's item is now held, waiting for where it goes. */
    data class Pick(val target: InventoryTarget) : InventoryClick
    /** The held item was put back where it was. */
    data object Drop : InventoryClick
    data class Move(val from: Int, val to: Int) : InventoryClick
    data class Equip(val slot: Int) : InventoryClick
    /** Takes off the item worn in [slotId]; it goes to inventory slot [to] when that slot is empty. */
    data class Unequip(val slotId: String, val to: Int?) : InventoryClick
    /** Refused before any request: [reason] is an [com.pafoid.skate.engine.ecs.systems.InventoryRefusals] value. */
    data class Refuse(val reason: String) : InventoryClick
}

/**
 * Pick-and-place on the inventory screen (GUI-18), pure: the first click on a filled slot holds its item, the second
 * click says where it goes. The same two clicks work with the mouse and with gamepad confirm.
 */
class InventoryScreenModel {
    var held: InventoryTarget? = null
        private set

    /**
     * Applies a click on [target]. [hasItem] says whether a slot holds an item; [equipSlotOf] gives the equip slot id of
     * the item in an inventory slot (null when it cannot be equipped). A refusal keeps the held item.
     */
    fun click(target: InventoryTarget, hasItem: (InventoryTarget) -> Boolean, equipSlotOf: (Int) -> String?): InventoryClick {
        val from = held
        if (from == null) {
            if (!hasItem(target)) return InventoryClick.None
            held = target
            return InventoryClick.Pick(target)
        }
        if (from == target) return InventoryClick.Drop.also { held = null }
        val result = when (from) {
            is InventoryTarget.Slot -> when (target) {
                is InventoryTarget.Slot -> InventoryClick.Move(from.index, target.index)
                is InventoryTarget.Equip -> when (equipSlotOf(from.index)) {
                    null -> return InventoryClick.Refuse(NOT_EQUIPPABLE)
                    target.slotId -> InventoryClick.Equip(from.index)
                    else -> return InventoryClick.Refuse(WRONG_SLOT)
                }
            }
            is InventoryTarget.Equip -> when (target) {
                is InventoryTarget.Slot -> InventoryClick.Unequip(from.slotId, target.index.takeUnless { hasItem(target) })
                // Another equipment slot: hold that one instead (or let go when it is empty).
                is InventoryTarget.Equip -> {
                    held = null
                    return click(target, hasItem, equipSlotOf)
                }
            }
        }
        held = null
        return result
    }

    /** Lets go of the held item without moving it; true when one was held. */
    fun cancel(): Boolean = (held != null).also { held = null }

    companion object {
        const val NOT_EQUIPPABLE = "not_equippable"
        /** The held item is worn in another equipment slot than the one clicked. */
        const val WRONG_SLOT = "wrong_slot"
    }
}

/**
 * The runtime inventory and equipment screen (GUI-18, GPL-24 §8): a modal canvas with the owner's equipment slots,
 * the inventory grid, the hovered item's name, count and durability, and a status line for refusals.
 */
object InventoryScreen {
    const val NAME = "InventoryScreen"
    const val PANEL = "Panel"
    const val EQUIPMENT = "Equipment"
    const val GRID = "Grid"
    const val DETAILS = "Details"
    const val DURABILITY = "Durability"
    const val STATUS = "Status"
    const val CLOSE = "Close"

    /** Name prefixes of the inventory slot buttons (`Slot:3`) and equipment slot buttons (`Equip:HEAD`). */
    const val SLOT_PREFIX = "Slot:"
    const val EQUIP_PREFIX = "Equip:"

    /** Children of a slot button: the stack count and the durability bar. */
    const val COUNT = "Count"
    const val WEAR = "Wear"

    /** Gameplay action that opens the screen; defaults B and gamepad d-pad down (see [bindDefaults]). */
    const val ACTION = "inventory"

    const val COLUMNS = 8
    const val CELL_WIDTH = 130f
    const val CELL_HEIGHT = 110f
    const val SPACING = 12f

    /** Panel height without the grid: padding, titles, equipment row, details, status, Close and the spacing between. */
    const val PANEL_BASE_HEIGHT = 670f

    /** Background of the slot whose item is held. */
    val HELD_COLOR = Vector4f(0.75f, 0.5f, 0.1f, 0.95f)
    private val SLOT_COLOR = UIButtonComponent().normalColor

    /**
     * Adds [ACTION] to [map] when it is missing. B and d-pad down are free in the gameplay context (I is a skate
     * trick, Tab is UI next, Back cycles cameras). Players can rebind it.
     */
    fun bindDefaults(map: ActionMap) {
        if (map.definition(ACTION) != null) return
        map.define(ActionDefinition(ACTION, InputContext.GAMEPLAY, "Actions", defaults = listOf(
            ActionBinding.Key('B'.code), ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_DOWN))))
    }

    fun create(): GameObject = GameObject(NAME).apply {
        addComponent(UICanvasComponent(sortOrder = 90, visible = false, modal = true))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Dim").apply {
            addComponent(UIElementComponent().stretched())
            addComponent(UIImageComponent(tint = Vector4f(0f, 0f, 0f, 0.6f)))
        })
        addChild(GameObject(PANEL).apply {
            addComponent(
                UIElementComponent(
                    layout = UiLayoutGroup(
                        UiLayoutKind.VERTICAL,
                        paddingLeft = 40f, paddingTop = 30f, paddingRight = 40f, paddingBottom = 30f,
                        spacing = 16f, fillCross = true,
                    )
                ).placed(0.5f, 0.5f, 0f, 0f, COLUMNS * (CELL_WIDTH + SPACING) - SPACING + 80f, PANEL_BASE_HEIGHT + CELL_HEIGHT)
            )
            addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.1f, 0.14f, 0.95f)))
            addChild(text("Title", "inventory.title", 56f, 0.5f, 70f))
            addChild(text("EquipmentLabel", "inventory.equipment", 32f, 0f, 40f))
            addChild(GameObject(EQUIPMENT).apply {
                addComponent(UIElementComponent(height = CELL_HEIGHT, layout = UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = SPACING, fillCross = true)))
            })
            addChild(text("InventoryLabel", "inventory.items", 32f, 0f, 40f))
            addChild(GameObject(GRID).apply {
                addComponent(UIElementComponent(height = CELL_HEIGHT, layout = UiLayoutGroup(
                    UiLayoutKind.GRID, spacing = SPACING, columns = COLUMNS, cellWidth = CELL_WIDTH, cellHeight = CELL_HEIGHT)))
            })
            addChild(text(DETAILS, "", 36f, 0f, 48f))
            addChild(text(DURABILITY, "", 28f, 0f, 36f))
            addChild(text(STATUS, "", 28f, 0f, 36f).also { it.getComponent<UITextComponent>()!!.color = Vector4f(1f, 0.55f, 0.4f, 1f) })
            addChild(GameObject(CLOSE).apply {
                addComponent(UIElementComponent(height = 70f))
                addComponent(UIButtonComponent(labelKey = "inventory.close", fontSize = 36f))
            })
        })
    }

    /** One slot button: the item's name as its label, the stack count in the corner and a durability bar along the bottom. */
    fun slotButton(name: String): GameObject = GameObject(name).apply {
        addComponent(UIElementComponent(width = CELL_WIDTH, height = CELL_HEIGHT))
        addComponent(UIButtonComponent(fontSize = 24f))
        addChild(GameObject(COUNT).apply {
            addComponent(UIElementComponent().stretched(left = 6f, top = 4f, right = 8f, bottom = 4f))
            addComponent(UITextComponent(fontSize = 24f, alignX = 1f, alignY = 1f))
        })
        addChild(GameObject(WEAR).apply {
            addComponent(UIElementComponent(anchorMinX = 0f, anchorMinY = 1f, anchorMaxX = 1f, anchorMaxY = 1f, pivotX = 0.5f, pivotY = 1f, x = 0f, y = -4f, width = -16f, height = 6f))
            addComponent(UIProgressBarComponent())
        })
    }

    /** Shows [stack] (null: an empty slot labelled [emptyKey]) on [button]; [held] highlights it. */
    fun showStack(button: GameObject, stack: ItemStack?, items: ItemDatabase, emptyKey: String, held: Boolean) {
        val def = stack?.let { items[it.itemId] }
        val b = button.getComponent<UIButtonComponent>()!!
        b.labelKey = when {
            stack == null -> emptyKey
            def != null && def.nameKey.isNotEmpty() -> def.nameKey
            else -> "inventory.unknown"
        }
        b.normalColor = if (held) HELD_COLOR else SLOT_COLOR
        find(button, COUNT)?.let { go ->
            val count = stack?.count ?: 0
            go.getComponent<UIElementComponent>()!!.visible = count > 1
            go.getComponent<UITextComponent>()!!.apply { key = if (count > 1) "inventory.count" else ""; args = listOf(count.toString()) }
        }
        find(button, WEAR)?.let { go ->
            val max = def?.maxDurability
            val left = stack?.durability
            go.getComponent<UIElementComponent>()!!.visible = max != null && max > 0 && left != null
            go.getComponent<UIProgressBarComponent>()!!.value = if (max != null && max > 0 && left != null) left.toFloat() / max else 0f
        }
    }

    fun find(root: GameObject, name: String): GameObject? = PauseMenu.find(root, name)

    private fun text(name: String, key: String, size: Float, alignX: Float, height: Float) = GameObject(name).apply {
        addComponent(UIElementComponent(height = height))
        addComponent(UITextComponent(key = key, fontSize = size, alignX = alignX))
    }
}

/**
 * Runs the [InventoryScreen] for the player (the character under control with an [InventoryComponent], GPL-65: with
 * several characters, never one waiting for Take Control)
 * while the scene plays, in editor Play and in the exported game alike. The `inventory` action opens it; cancel (Esc /
 * gamepad B) lets go of a held item, else closes it, as does Close. While open the game is frozen and the UI input
 * context blocks gameplay input, as for the pause menu.
 *
 * The screen never changes an inventory itself: every move goes out as an [InventoryRequest] (`InventorySystem` applies
 * it) and refusals come back as [InventoryRefused] / [InventoryFull], shown on the status line. The slots are redrawn
 * from the components each frame while open.
 *
 * @param slotsOf the equip slots the owner offers (its skeleton config); null: the slots of what it wears and carries
 * @param nameOf resolves an item's name key for the details line (text args are inserted as they are)
 */
class InventoryScreenSystem(
    private val events: EventSystem,
    private val items: ItemDatabase,
    private val slotsOf: (GameObject) -> Set<String>? = { null },
    private val openPressed: () -> Boolean = { false },
    private val setFrozen: (Boolean) -> Unit = {},
    private val inputContexts: () -> InputContextStack? = { null },
    private val nameOf: (String) -> String = { it },
) : System(priority = ExecutionPriority.LATE) {

    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore get() = listOf(UiLayoutSystem::class)
    override val runsWhilePaused get() = true

    val screen: GameObject = InventoryScreen.create()
    private val canvas = screen.getComponent<UICanvasComponent>()!!
    private val model = InventoryScreenModel()
    private val players = query(PlayerController::class, InventoryComponent::class)
    private var modalInput: ContextHandle? = null

    /** Whose inventory is shown; null while closed. */
    var owner: GameObject? = null
        private set

    val isOpen: Boolean get() = canvas.visible

    /** The held slot, for tests and the highlight. */
    val held: InventoryTarget? get() = model.held

    init {
        canvas.onCancel = { if (!model.cancel()) close() }
        button(InventoryScreen.CLOSE).onClick = { close() }
        events.subscribe<InventoryRefused> { if (isOpen && it.request.owner === owner) status("inventory.refused.${it.reason}") }
        events.subscribe<InventoryFull> { if (isOpen && it.owner === owner) status("inventory.refused.inventory_full") }
    }

    private fun button(name: String) = InventoryScreen.find(screen, name)!!.getComponent<UIButtonComponent>()!!

    /** Opens the screen on [who] (by default the controlled character) and freezes the game; ignored when not playing or no owner. */
    fun open(who: GameObject? = players.entities.firstOrNull(::isControlledCharacter)) {
        if (isOpen || !scene.isRunning || who?.getComponent<InventoryComponent>() == null) return
        owner = who
        model.cancel()
        status("")
        attach()
        sync()
        canvas.visible = true
        setFrozen(true)
        if (modalInput == null) {
            modalInput = inputContexts()?.push(InputContext.UI, MODAL_PRIORITY, ContextBlocking.ALL, owner = "inventory-screen")
        }
    }

    fun close() {
        modalInput?.let { inputContexts()?.pop(it) }
        modalInput = null
        model.cancel()
        owner = null
        if (!isOpen) return
        canvas.visible = false
        setFrozen(false)
    }

    /** A click on [target], as from the mouse or gamepad confirm. */
    fun click(target: InventoryTarget) {
        val who = owner ?: return
        val inventory = who.getComponent<InventoryComponent>()?.inventory ?: return
        val equipment = who.getComponent<EquipmentComponent>()
        val hasItem = { t: InventoryTarget ->
            when (t) {
                is InventoryTarget.Slot -> inventory.slots.getOrNull(t.index) != null
                is InventoryTarget.Equip -> equipment?.equipped?.get(t.slotId) != null
            }
        }
        val equipSlotOf = { i: Int -> inventory.slots.getOrNull(i)?.let { items[it.itemId]?.equip?.slot } }
        when (val c = model.click(target, hasItem, equipSlotOf)) {
            InventoryClick.None, InventoryClick.Drop, is InventoryClick.Pick -> status("")
            is InventoryClick.Refuse -> status("inventory.refused.${c.reason}")
            is InventoryClick.Move -> request(InventoryRequest.Move(who, c.from, c.to))
            is InventoryClick.Equip -> request(InventoryRequest.Equip(who, c.slot))
            is InventoryClick.Unequip -> {
                val worn = equipment?.equipped?.get(c.slotId)
                request(InventoryRequest.Unequip(who, c.slotId))
                // InventorySystem puts it in the first free slot; then it goes where it was dropped.
                val at = inventory.slots.indexOfFirst { it === worn }
                if (worn != null && c.to != null && at >= 0 && at != c.to) events.publish(InventoryRequest.Move(who, at, c.to))
            }
        }
        sync()
    }

    /** Publishes [r]; a refusal published by `InventorySystem` meanwhile replaces the cleared status line. */
    private fun request(r: InventoryRequest) {
        status("")
        events.publish(r)
    }

    private fun status(key: String) {
        InventoryScreen.find(screen, InventoryScreen.STATUS)?.getComponent<UITextComponent>()?.key = key
    }

    /** The equipment slots shown for [who]: its skeleton config's, else those it wears or could wear. */
    fun equipSlots(who: GameObject): List<String> {
        slotsOf(who)?.let { return it.toList() }
        val worn = who.getComponent<EquipmentComponent>()?.equipped?.keys.orEmpty()
        val carried = who.getComponent<InventoryComponent>()?.inventory?.slots.orEmpty().mapNotNull { s -> s?.let { items[it.itemId]?.equip?.slot } }
        return (worn + carried).distinct()
    }

    /** Rebuilds the slot buttons when their number changed and redraws every slot from the owner's components. */
    private fun sync() {
        val who = owner ?: return
        val inventory = who.getComponent<InventoryComponent>()?.inventory ?: return
        val equipment = who.getComponent<EquipmentComponent>()
        val slots = equipSlots(who)
        val equipRow = InventoryScreen.find(screen, InventoryScreen.EQUIPMENT)!!
        rebuild(equipRow, slots.map { InventoryScreen.EQUIP_PREFIX + it }) { name ->
            InventoryTarget.Equip(name.removePrefix(InventoryScreen.EQUIP_PREFIX))
        }
        equipRow.getComponent<UIElementComponent>()!!.visible = slots.isNotEmpty()
        val grid = InventoryScreen.find(screen, InventoryScreen.GRID)!!
        rebuild(grid, inventory.slots.indices.map { InventoryScreen.SLOT_PREFIX + it }) { name ->
            InventoryTarget.Slot(name.removePrefix(InventoryScreen.SLOT_PREFIX).toInt())
        }
        val rows = (inventory.capacity + InventoryScreen.COLUMNS - 1) / InventoryScreen.COLUMNS
        val gridHeight = (rows * (InventoryScreen.CELL_HEIGHT + InventoryScreen.SPACING) - InventoryScreen.SPACING).coerceAtLeast(0f)
        grid.getComponent<UIElementComponent>()!!.height = gridHeight
        InventoryScreen.find(screen, InventoryScreen.PANEL)!!.getComponent<UIElementComponent>()!!.height = InventoryScreen.PANEL_BASE_HEIGHT + gridHeight

        val held = model.held
        slots.forEach { id ->
            InventoryScreen.find(equipRow, InventoryScreen.EQUIP_PREFIX + id)?.let {
                InventoryScreen.showStack(it, equipment?.equipped?.get(id), items, "inventory.slot.$id", held == InventoryTarget.Equip(id))
            }
        }
        inventory.slots.forEachIndexed { i, stack ->
            InventoryScreen.find(grid, InventoryScreen.SLOT_PREFIX + i)?.let {
                InventoryScreen.showStack(it, stack, items, "", held == InventoryTarget.Slot(i))
            }
        }
        showDetails(inventory.slots, equipment)
    }

    private fun rebuild(parent: GameObject, names: List<String>, targetOf: (String) -> InventoryTarget) {
        if (parent.children.map { it.name } == names) return
        parent.children.toList().forEach(parent::removeChild)
        names.forEach { name ->
            val target = targetOf(name)
            parent.addChild(InventoryScreen.slotButton(name).also {
                it.getComponent<UIButtonComponent>()!!.onClick = { click(target) }
            })
        }
    }

    /** Name, count and durability of the hovered or focused slot's item; the held item's when none is. */
    private fun showDetails(slots: List<ItemStack?>, equipment: EquipmentComponent?) {
        val pointed = (InventoryScreen.find(screen, InventoryScreen.GRID)!!.children + InventoryScreen.find(screen, InventoryScreen.EQUIPMENT)!!.children)
            .firstOrNull { it.getComponent<UIButtonComponent>()?.hovered == true || it.getComponent<UIElementComponent>()?.focused == true }
        val target = pointed?.name?.let(::targetOf) ?: model.held
        val stack = when (target) {
            is InventoryTarget.Slot -> slots.getOrNull(target.index)
            is InventoryTarget.Equip -> equipment?.equipped?.get(target.slotId)
            null -> null
        }
        val def = stack?.let { items[it.itemId] }
        InventoryScreen.find(screen, InventoryScreen.DETAILS)?.getComponent<UITextComponent>()?.apply {
            key = when {
                stack == null -> ""
                stack.count > 1 -> "inventory.details.stack"
                else -> "inventory.details"
            }
            args = listOf(def?.nameKey?.takeIf { it.isNotEmpty() }?.let { nameOf(it) } ?: stack?.itemId.orEmpty(), (stack?.count ?: 0).toString())
        }
        InventoryScreen.find(screen, InventoryScreen.DURABILITY)?.getComponent<UITextComponent>()?.apply {
            val max = def?.maxDurability
            val left = stack?.durability
            key = if (max != null && left != null) "inventory.durability" else ""
            args = listOf(left?.toString().orEmpty(), max?.toString().orEmpty())
        }
    }

    private fun targetOf(name: String): InventoryTarget? = when {
        name.startsWith(InventoryScreen.SLOT_PREFIX) -> name.removePrefix(InventoryScreen.SLOT_PREFIX).toIntOrNull()?.let { InventoryTarget.Slot(it) }
        name.startsWith(InventoryScreen.EQUIP_PREFIX) -> InventoryTarget.Equip(name.removePrefix(InventoryScreen.EQUIP_PREFIX))
        else -> null
    }

    override fun init(scene: Scene) {
        super.init(scene)
        close()
        if (screen.parent != null && screen.parent !== scene) screen.parent?.removeChild(screen)
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            openNextFrame = false
            close()
            if (screen.parent === scene) scene.removeChild(screen)
            return
        }
        attach()
        if (isOpen) {
            if (owner?.isDead == true) close() else sync()
        } else if (openNextFrame) {
            open()
        }
        // The press opens on the next frame: d-pad down is also UI "down", and would move the new focus at once.
        openNextFrame = !isOpen && openPressed()
    }

    private var openNextFrame = false

    private fun attach() {
        if (screen.parent !== scene) scene.addChild(screen)
    }

    override fun destroy() {
        close()
        screen.parent?.removeChild(screen)
        super.destroy()
    }

    private companion object {
        /** Same layer as the pause menu: above any gameplay, character or script context. */
        const val MODAL_PRIORITY = 1_000_000
    }
}
