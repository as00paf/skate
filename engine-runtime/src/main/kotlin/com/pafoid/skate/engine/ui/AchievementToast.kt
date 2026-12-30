package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.achievements.AchievementUnlocked
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector4f

/**
 * Where and how long unlock toasts show. [anchorX]/[anchorY] are 0..1 on the canvas; the toast slides in from the
 * nearer side edge.
 */
data class AchievementToastSettings(
    val anchorX: Float = 1f,
    val anchorY: Float = 0f,
    val holdSeconds: Float = 4f,
    val slideSeconds: Float = 0.35f,
)

/** One toast at a time: slide in, hold, slide out, then the next queued unlock. */
class AchievementToastQueue(private val settings: AchievementToastSettings = AchievementToastSettings()) {
    private val queue = ArrayDeque<AchievementDefinition>()
    private var elapsed = 0f

    var current: AchievementDefinition? = null
        private set

    val pending: Int get() = queue.size

    /** 0 = fully off screen, 1 = fully shown. */
    val slide: Float
        get() {
            if (current == null) return 0f
            val slideIn = settings.slideSeconds
            val outStart = slideIn + settings.holdSeconds
            return when {
                elapsed < slideIn -> elapsed / slideIn
                elapsed < outStart -> 1f
                else -> 1f - (elapsed - outStart) / slideIn
            }.coerceIn(0f, 1f)
        }

    fun enqueue(definition: AchievementDefinition) {
        if (current == null) start(definition) else queue.addLast(definition)
    }

    fun update(dt: Float) {
        if (current == null) return
        elapsed += dt
        if (elapsed >= settings.slideSeconds * 2 + settings.holdSeconds) {
            val next = queue.removeFirstOrNull()
            if (next == null) {
                current = null
                elapsed = 0f
            } else {
                start(next)
            }
        }
    }

    fun clear() {
        queue.clear()
        current = null
        elapsed = 0f
    }

    private fun start(definition: AchievementDefinition) {
        current = definition
        elapsed = 0f
    }
}

/** The toast overlay: a header ("Achievement unlocked"), the icon, the title and the description. */
object AchievementToast {
    const val NAME = "AchievementToast"
    const val HEADER_KEY = "achievement.toast.header"
    const val WIDTH = 520f
    const val HEIGHT = 120f
    const val MARGIN = 24f
    internal const val TITLE_HEIGHT = 36f
    internal const val DESCRIPTION_Y = 76f
    internal const val DESCRIPTION_HEIGHT = 32f

    fun create(): GameObject = GameObject(NAME).apply {
        addComponent(UICanvasComponent(sortOrder = 90, visible = false))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Panel").apply {
            addComponent(UIElementComponent().placed(1f, 0f, -MARGIN, MARGIN, WIDTH, HEIGHT))
            addChild(GameObject("Background").apply {
                addComponent(UIElementComponent().stretched())
                addComponent(UIImageComponent(tint = Vector4f(0.08f, 0.08f, 0.1f, 0.9f)))
            })
            addChild(GameObject("Icon").apply {
                addComponent(UIElementComponent().placed(0f, 0.5f, 12f, 0f, 96f, 96f))
                addComponent(UIImageComponent(tint = Vector4f(1f, 1f, 1f, 0f)))
            })
            addChild(GameObject("Header").apply {
                addComponent(UIElementComponent().placed(0f, 0f, 120f, 8f, WIDTH - 130f, 28f))
                addComponent(UITextComponent(key = HEADER_KEY, fontSize = 22f, color = Vector4f(0.9f, 0.7f, 0.2f, 1f)))
            })
            addChild(GameObject("Title").apply {
                addComponent(UIElementComponent().placed(0f, 0f, 120f, 38f, WIDTH - 130f, TITLE_HEIGHT))
                addComponent(UITextComponent(fontSize = 30f).apply { wrap = true })
            })
            addChild(GameObject("Description").apply {
                addComponent(UIElementComponent().placed(0f, 0f, 120f, DESCRIPTION_Y, WIDTH - 130f, DESCRIPTION_HEIGHT))
                addComponent(
                    UITextComponent(fontSize = 22f, color = Vector4f(0.8f, 0.8f, 0.8f, 1f)).apply { wrap = true },
                )
            })
        })
    }
}

/**
 * An [AchievementToast] overlay driven by an [AchievementToastQueue]: added to the scene while a toast shows, hidden
 * when the queue is empty, and never saved with it. [fill] writes a new toast into the panel; [place] moves the panel
 * for the current slide. The panel is [AchievementToast.HEIGHT] high, or higher when its title or description
 * needs more than one line.
 */
class ToastOverlay(
    settings: AchievementToastSettings,
    name: String = AchievementToast.NAME,
    private val fill: ToastOverlay.(AchievementDefinition) -> Unit,
    private val place: ToastOverlay.(UIElementComponent, Float) -> Unit,
) {
    val queue = AchievementToastQueue(settings)
    val overlay: GameObject = AchievementToast.create().also {
        it.name = name
        it.isRuntimeOnly = true
    }
    val anchorX = settings.anchorX
    val anchorY = settings.anchorY

    private val canvas = overlay.requireComponent<UICanvasComponent>()
    private val panel = overlay.children.first { it.name == "Panel" }
    private val panelElement = panel.requireComponent<UIElementComponent>()
    private var shown: AchievementDefinition? = null

    init {
        panelElement.placed(anchorX, anchorY, 0f, 0f, AchievementToast.WIDTH, AchievementToast.HEIGHT)
    }

    fun part(name: String) = panel.children.first { it.name == name }

    /** Drops the overlay from a previous scene so [update] re-adds it to [scene]. */
    fun attach(scene: Scene) {
        if (overlay.parent != null && overlay.parent !== scene) overlay.parent?.removeChild(overlay)
    }

    fun update(scene: Scene, dt: Float) {
        queue.update(dt)
        val current = queue.current
        if (current == null) {
            canvas.visible = false
            shown = null
            return
        }
        if (overlay.parent !== scene) scene.addChild(overlay)
        if (current !== shown) {
            fill(current)
            shown = current
        }
        canvas.visible = true
        growToText()
        place(panelElement, queue.slide)
    }

    private fun growToText() {
        val title = part("Title")
        val description = part("Description")
        val titleExtra = title.requireComponent<UITextComponent>().extraHeight
        val descriptionExtra = description.requireComponent<UITextComponent>().extraHeight
        title.requireComponent<UIElementComponent>().height = AchievementToast.TITLE_HEIGHT + titleExtra
        description.requireComponent<UIElementComponent>().apply {
            y = AchievementToast.DESCRIPTION_Y + titleExtra
            height = AchievementToast.DESCRIPTION_HEIGHT + descriptionExtra
        }
        panelElement.height = AchievementToast.HEIGHT + titleExtra + descriptionExtra
    }

    fun detach() {
        queue.clear()
        overlay.parent?.removeChild(overlay)
    }
}

/**
 * Shows an [AchievementToast] for every [AchievementUnlocked] on [events], queued one at a time. Runs while paused so a
 * toast raised by a menu action still plays out. Any [AchievementListWidget] in the scene is refreshed on an unlock.
 */
class AchievementToastSystem(
    private val events: EventSystem,
    private val service: AchievementService,
    settings: AchievementToastSettings = AchievementToastSettings(),
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsWhilePaused get() = true

    private val toaster = ToastOverlay(
        settings,
        fill = { definition ->
            part("Title").requireComponent<UITextComponent>().key = definition.titleKey
            part("Description").requireComponent<UITextComponent>().key = definition.descriptionKey
            val image = part("Icon").requireComponent<UIImageComponent>()
            image.texturePath = definition.icon
            image.texture = null
            image.tint = Vector4f(1f, 1f, 1f, if (definition.icon == null) 0f else 1f)
        },
        place = { element, slide ->
            val travel = (1f - slide) * (AchievementToast.WIDTH + AchievementToast.MARGIN)
            val side = if (anchorX >= 0.5f) 1f else -1f
            val margin = AchievementToast.MARGIN
            element.x = -side * margin + side * travel
            element.y = if (anchorY >= 0.5f) -margin else margin
        },
    )
    val queue get() = toaster.queue
    val overlay get() = toaster.overlay

    private var listScene: Scene? = null

    private val onUnlocked: (AchievementUnlocked) -> Unit = {
        queue.enqueue(it.definition)
        listScene?.let { scene -> AchievementListWidget.refreshAll(scene, service) }
    }

    init {
        events.subscribe(AchievementUnlocked::class, onUnlocked)
    }

    override fun init(scene: Scene) {
        super.init(scene)
        listScene = scene
        toaster.attach(scene)
        AchievementListWidget.refreshAll(scene, service)
    }

    override fun update(dt: Float) = toaster.update(scene, dt)

    override fun destroy() {
        events.unsubscribe(AchievementUnlocked::class, onUnlocked)
        toaster.detach()
        super.destroy()
    }
}

/** A list of every achievement of the game for a menu screen: title and description once unlocked, progress before. */
object AchievementListWidget {
    const val NAME = "AchievementList"
    const val UNLOCKED_KEY = "achievement.row.unlocked"
    const val PROGRESS_KEY = "achievement.row.progress"
    const val HIDDEN_KEY = "achievement.row.hidden"

    fun create(service: AchievementService): GameObject = GameObject(NAME).apply {
        tag = NAME
        addComponent(UIElementComponent().placed(0.5f, 0.5f, 0f, 0f, 900f, 600f))
        addComponent(UIListComponent(items = rows(service), itemHeight = 48f))
    }

    fun rows(service: AchievementService): List<UiListItem> = service.all.map { definition ->
        val title = "@${definition.titleKey}"
        val description = "@${definition.descriptionKey}"
        when {
            service.isUnlocked(definition.id) -> UiListItem(UNLOCKED_KEY, listOf(title, description))
            definition.hidden -> UiListItem(HIDDEN_KEY)
            else -> UiListItem(
                PROGRESS_KEY,
                listOf(title, description, service.progress(definition.id).toString(), definition.goal.toString()),
            )
        }
    }

    fun refresh(widget: GameObject, service: AchievementService) {
        widget.getComponent<UIListComponent>()?.let { it.computedItems = rows(service) }
    }

    fun refreshAll(scene: Scene, service: AchievementService) {
        scene.findByTag(NAME).forEach { refresh(it, service) }
    }
}
