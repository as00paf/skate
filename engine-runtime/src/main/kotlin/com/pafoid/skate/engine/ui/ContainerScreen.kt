package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InventoryRefusals
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.events.ContainerOpened
import com.pafoid.skate.engine.events.InventoryFull
import com.pafoid.skate.engine.events.InventoryRefused
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import org.joml.Vector3f
import org.joml.Vector4f

enum class ContainerSide(val prefix: String) { OWN("Own:"), STORED("Stored:") }

/**
 * The opener's inventory on the left, the container's on the right.
 * One click (mouse or gamepad confirm) on a filled slot moves its whole stack to the other side.
 */
object ContainerScreen {
    const val NAME = "ContainerScreen"
    const val PANEL = "Panel"
    const val DETAILS = "Details"
    const val STATUS = "Status"
    const val CLOSE = "Close"

    /** The grid of each side; its slot buttons are named [ContainerSide.prefix] + index (`Own:0`, `Stored:3`). */
    fun gridName(side: ContainerSide) = "Grid${side.name}"

    const val COLUMNS = 5
    private val CELL_WIDTH = InventoryScreen.CELL_WIDTH
    private val CELL_HEIGHT = InventoryScreen.CELL_HEIGHT
    private val SPACING = InventoryScreen.SPACING
    private const val GAP = 40f
    val GRID_WIDTH = COLUMNS * (CELL_WIDTH + SPACING) - SPACING

    /** Panel height without the grids: padding, title, side labels, details, status, Close and the spacing between. */
    const val PANEL_BASE_HEIGHT = 420f

    fun create(): GameObject = GameObject(NAME).apply {
        addComponent(UICanvasComponent(sortOrder = 90, visible = false, modal = true))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Dim").apply {
            addComponent(UIElementComponent().stretched())
            addComponent(UIImageComponent(tint = Vector4f(0f, 0f, 0f, 0.45f)))
        })
        addChild(GameObject(PANEL).apply {
            addComponent(
                UIElementComponent(
                    layout = UiLayoutGroup(
                        UiLayoutKind.VERTICAL,
                        paddingLeft = 40f, paddingTop = 30f, paddingRight = 40f, paddingBottom = 30f,
                        spacing = 16f, fillCross = true,
                    )
                ).placed(0.5f, 0.5f, 0f, 0f, 2 * GRID_WIDTH + GAP + 80f, PANEL_BASE_HEIGHT + CELL_HEIGHT)
            )
            addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.1f, 0.14f, 0.95f)))
            addChild(text("Title", "inventory.container.title", 56f, 0.5f, 70f))
            addChild(GameObject("Sides").apply {
                addComponent(UIElementComponent(height = 52f + CELL_HEIGHT, layout = UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = GAP, fillCross = true)))
                addChild(side(ContainerSide.OWN, "inventory.container.yours"))
                addChild(side(ContainerSide.STORED, "inventory.container.contents"))
            })
            addChild(text(DETAILS, "", 36f, 0f, 48f))
            addChild(text(STATUS, "", 28f, 0f, 36f).also { it.getComponent<UITextComponent>()!!.color = Vector4f(1f, 0.55f, 0.4f, 1f) })
            addChild(GameObject(CLOSE).apply {
                addComponent(UIElementComponent(height = 70f))
                addComponent(UIButtonComponent(labelKey = "inventory.close", fontSize = 36f))
            })
        })
    }

    private fun side(side: ContainerSide, labelKey: String) = GameObject("Side${side.name}").apply {
        addComponent(UIElementComponent(width = GRID_WIDTH, layout = UiLayoutGroup(UiLayoutKind.VERTICAL, spacing = 12f, fillCross = true)))
        addChild(text("Label", labelKey, 32f, 0f, 40f))
        addChild(GameObject(gridName(side)).apply {
            addComponent(UIElementComponent(height = CELL_HEIGHT, layout = UiLayoutGroup(
                UiLayoutKind.GRID, spacing = SPACING, columns = COLUMNS, cellWidth = CELL_WIDTH, cellHeight = CELL_HEIGHT)))
        })
    }

    fun gridHeight(capacity: Int): Float {
        val rows = (capacity + COLUMNS - 1) / COLUMNS
        return (rows * (CELL_HEIGHT + SPACING) - SPACING).coerceAtLeast(0f)
    }

    fun find(root: GameObject, name: String): GameObject? = PauseMenu.find(root, name)

    private fun text(name: String, key: String, size: Float, alignX: Float, height: Float) = GameObject(name).apply {
        addComponent(UIElementComponent(height = height))
        addComponent(UITextComponent(key = key, fontSize = size, alignX = alignX))
    }
}

/**
 * Runs the scene's [ContainerScreen] (the object with a [ContainerScreenComponent]) while the scene plays, in editor
 * Play and in the exported game alike; a scene without one has no container screen. It opens on
 * [ContainerOpened] (published by `InteractionSystem` when the player uses an `open` interactable with an inventory),
 * one frame later so the press that opened it is not also a UI confirm on the first slot.
 *
 * Every move is an [InventoryRequest.Transfer] (`InventorySystem` applies it); refusals and overflow come back as
 * [InventoryRefused] / [InventoryFull] and show on the status line. The grids are redrawn from the components each frame.
 *
 * The game keeps running while the screen is open (a container is not a pause), and the screen closes by itself when
 * the opener goes further from the container than its [InteractableComponent.radius], or either of them is destroyed.
 * Cancel (Esc / gamepad B) and Close close it too. The `ui` context it pushes consumes only the sources UI actions are
 * bound to ([ContextBlocking.CONSUME_BOUND]), so movement keys still reach the character.
 */
class ContainerScreenSystem(
    private val events: EventSystem,
    private val items: ItemDatabase,
    private val inputContexts: () -> InputContextStack? = { null },
    private val nameOf: (String) -> String = { it },
) : System(priority = ExecutionPriority.LATE) {

    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore get() = listOf(UiLayoutSystem::class)

    private val binding = UiScreenBinding(query(ContainerScreenComponent::class), ContainerScreen::create)

    /** The scene's screen while bound; null when the scene has none. */
    val screen: GameObject? get() = binding.root
    private var modalInput: ContextHandle? = null

    /** Who opened the screen, and the container it shows; null while closed. */
    var opener: GameObject? = null
        private set
    var container: GameObject? = null
        private set

    val isOpen: Boolean get() = binding.canvas?.visible == true

    private var pending: ContainerOpened? = null
    private var ready: ContainerOpened? = null

    init {
        events.subscribe<ContainerOpened> { pending = it }
        events.subscribe<InventoryRefused> {
            val r = it.request
            if (isOpen && r is InventoryRequest.Transfer && involved(r.owner)) status("inventory.refused.${it.reason}")
        }
        events.subscribe<InventoryFull> {
            if (!isOpen) return@subscribe
            when {
                it.owner === container -> status("inventory.container.full")
                it.owner === opener -> status("inventory.refused.${InventoryRefusals.INVENTORY_FULL}")
            }
        }
    }

    private fun find(name: String) = screen?.let { ContainerScreen.find(it, name) }

    private fun follow() {
        val next = binding.next(scene.isRunning)
        if (next === binding.root) return
        close()
        binding.bind(next)
        if (next == null) return
        next.getComponent<UICanvasComponent>()?.apply {
            visible = false
            onCancel = { close() }
        }
        find(ContainerScreen.CLOSE)?.getComponent<UIButtonComponent>()?.onClick = { close() }
    }

    private fun involved(go: GameObject) = go === opener || go === container

    fun open(who: GameObject, container: GameObject) {
        if (!scene.isRunning || who.getComponent<InventoryComponent>() == null || container.getComponent<InventoryComponent>() == null) return
        if (isOpen) close()
        follow()
        val canvas = binding.canvas ?: return
        opener = who
        this.container = container
        status("")
        sync()
        canvas.visible = true
        if (modalInput == null) {
            modalInput = inputContexts()?.push(InputContext.UI, MODAL_PRIORITY, ContextBlocking.CONSUME_BOUND, owner = "container-screen")
        }
    }

    fun close() {
        modalInput?.let { inputContexts()?.pop(it) }
        modalInput = null
        opener = null
        container = null
        binding.canvas?.visible = false
    }

    /** A click on [side]'s slot [index], as from the mouse or gamepad confirm: moves its stack to the other side. */
    fun click(side: ContainerSide, index: Int) {
        val who = opener ?: return
        val box = container ?: return
        val (from, to) = if (side == ContainerSide.OWN) who to box else box to who
        if (from.getComponent<InventoryComponent>()?.inventory?.slots?.getOrNull(index) == null) return
        status("")
        // A refusal or InventoryFull published meanwhile sets the status line again.
        events.publish(InventoryRequest.Transfer(from, index, to))
        sync()
    }

    private fun status(key: String) {
        find(ContainerScreen.STATUS)?.getComponent<UITextComponent>()?.key = key
    }

    /** True while [who] is within [box]'s interaction radius (always, when it has no [InteractableComponent]). */
    fun inRange(who: GameObject, box: GameObject): Boolean {
        val radius = box.getComponent<InteractableComponent>()?.radius ?: return true
        return positionOf(who).distance(positionOf(box)) <= radius
    }

    private fun positionOf(go: GameObject): Vector3f =
        go.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()

    private fun sync() {
        val sides = mapOf(ContainerSide.OWN to (opener ?: return), ContainerSide.STORED to (container ?: return))
        var height = 0f
        sides.forEach { (side, go) ->
            val inventory = go.getComponent<InventoryComponent>()?.inventory ?: return@forEach
            val grid = find(ContainerScreen.gridName(side)) ?: return@forEach
            val names = inventory.slots.indices.map { side.prefix + it }
            if (grid.children.map { it.name } != names) {
                grid.children.toList().forEach(grid::removeChild)
                inventory.slots.indices.forEach { i ->
                    grid.addChild(InventoryScreen.slotButton(side.prefix + i).also {
                        it.getComponent<UIButtonComponent>()!!.onClick = { click(side, i) }
                    })
                }
            }
            val gridHeight = ContainerScreen.gridHeight(inventory.capacity)
            grid.getComponent<UIElementComponent>()?.height = gridHeight
            height = maxOf(height, gridHeight)
            inventory.slots.forEachIndexed { i, stack ->
                InventoryScreen.find(grid, side.prefix + i)?.let { InventoryScreen.showStack(it, stack, items, "", held = false) }
            }
        }
        find("Sides")?.getComponent<UIElementComponent>()?.height = 52f + height
        find(ContainerScreen.PANEL)?.getComponent<UIElementComponent>()?.height =
            ContainerScreen.PANEL_BASE_HEIGHT + height
        showDetails(sides)
    }

    /** Name and count of the hovered or focused slot's item. */
    private fun showDetails(sides: Map<ContainerSide, GameObject>) {
        val pointed = ContainerSide.entries.flatMap { find(ContainerScreen.gridName(it))?.children.orEmpty() }
            .firstOrNull { it.getComponent<UIButtonComponent>()?.hovered == true || it.getComponent<UIElementComponent>()?.focused == true }
        val side = pointed?.let { p -> ContainerSide.entries.firstOrNull { p.name.startsWith(it.prefix) } }
        val stack = side?.let { s ->
            val index = pointed.name.removePrefix(s.prefix).toIntOrNull() ?: return@let null
            sides[s]?.getComponent<InventoryComponent>()?.inventory?.slots?.getOrNull(index)
        }
        val def = stack?.let { items[it.itemId] }
        find(ContainerScreen.DETAILS)?.getComponent<UITextComponent>()?.apply {
            key = when {
                stack == null -> ""
                stack.count > 1 -> "inventory.details.stack"
                else -> "inventory.details"
            }
            args = listOf(def?.nameKey?.takeIf { it.isNotEmpty() }?.let { nameOf(it) } ?: stack?.itemId.orEmpty(), (stack?.count ?: 0).toString())
        }
    }

    override fun init(scene: Scene) {
        close()
        binding.bind(null)
        super.init(scene)
        pending = null
        ready = null
        follow()
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            pending = null
            ready = null
            close()
            follow()
            return
        }
        follow()
        // Opened by last frame's event: the press that published it must not confirm on the new focus.
        ready?.let { open(it.opener, it.container) }
        ready = pending
        pending = null
        if (!isOpen) return
        val who = opener
        val box = container
        if (who == null || box == null || who.isDead || box.isDead || !inRange(who, box)) close() else sync()
    }

    override fun destroy() {
        close()
        binding.bind(null)
        super.destroy()
    }

    private companion object {
        /** Same layer as the pause menu, above gameplay, character and script contexts. */
        const val MODAL_PRIORITY = 1_000_000
    }
}
