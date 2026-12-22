package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.quests.ObjectiveEntry
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestEntry
import com.pafoid.skate.engine.gameplay.quests.QuestFailed
import com.pafoid.skate.engine.gameplay.quests.QuestJournal
import com.pafoid.skate.engine.gameplay.quests.QuestObjectiveCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestObjectiveProgressed
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.quests.QuestStarted
import com.pafoid.skate.engine.gameplay.quests.QuestState
import com.pafoid.skate.engine.getComponent
import org.joml.Vector4f

object QuestRows {
    const val ACTIVE_KEY = "quest.journal.active"
    const val COMPLETED_KEY = "quest.journal.completed"
    const val FAILED_KEY = "quest.journal.failed"
    const val AVAILABLE_KEY = "quest.journal.available"
    const val OBJECTIVE_KEY = "quest.objective.row"
    const val OBJECTIVE_DONE_KEY = "quest.objective.done"
    const val OBJECTIVE_OPTIONAL_KEY = "quest.objective.optional"
    const val OBJECTIVE_OPTIONAL_DONE_KEY = "quest.objective.optional.done"
    const val EMPTY_KEY = "quest.journal.empty"
    const val TRACKER_EMPTY_KEY = "quest.tracker.empty"

    fun title(entry: QuestEntry): UiListItem {
        val key = when (entry.state) {
            QuestState.ACTIVE -> ACTIVE_KEY
            QuestState.COMPLETED -> COMPLETED_KEY
            QuestState.FAILED -> FAILED_KEY
            else -> AVAILABLE_KEY
        }
        return UiListItem(key, listOf("@${entry.titleKey}"))
    }

    fun objective(objective: ObjectiveEntry): UiListItem {
        val key = when {
            objective.optional && objective.done -> OBJECTIVE_OPTIONAL_DONE_KEY
            objective.optional -> OBJECTIVE_OPTIONAL_KEY
            objective.done -> OBJECTIVE_DONE_KEY
            else -> OBJECTIVE_KEY
        }
        val args = listOf("@${objective.descriptionKey}", objective.value.toString(), objective.goal.toString())
        return UiListItem(key, args)
    }

    fun journal(journal: QuestJournal): List<UiListItem> {
        val rows = journal.entries(QuestState.ACTIVE, QuestState.AVAILABLE, QuestState.COMPLETED, QuestState.FAILED)
            .sortedBy { order(it.state) }
            .flatMap { quest ->
                val active = quest.state == QuestState.ACTIVE
                val objectives = if (active) quest.objectives.map(::objective) else emptyList()
                listOf(title(quest)) + objectives
            }
        return rows.ifEmpty { listOf(UiListItem(EMPTY_KEY)) }
    }

    fun tracker(journal: QuestJournal): List<UiListItem> {
        val quest = journal.tracked ?: return listOf(UiListItem(TRACKER_EMPTY_KEY))
        return listOf(title(quest)) + quest.objectives.map(::objective)
    }

    private fun order(state: QuestState) = when (state) {
        QuestState.ACTIVE -> 0
        QuestState.AVAILABLE -> 1
        QuestState.COMPLETED -> 2
        else -> 3
    }
}

/** The journal screen: visible quests grouped by state, active ones with their objectives. */
object QuestJournalWidget {
    const val NAME = "QuestJournal"

    fun create(journal: QuestJournal): GameObject = GameObject(NAME).apply {
        tag = NAME
        addComponent(UIElementComponent().placed(0.5f, 0.5f, 0f, 0f, 900f, 600f))
        addComponent(UIListComponent(items = QuestRows.journal(journal), itemHeight = 40f))
    }

    fun refresh(widget: GameObject, journal: QuestJournal) {
        widget.getComponent<UIListComponent>()?.let { it.items = QuestRows.journal(journal) }
    }

    fun refreshAll(scene: Scene, journal: QuestJournal) {
        scene.findByTag(NAME).forEach { refresh(it, journal) }
    }
}

/** The HUD tracker: the tracked quest's title and objectives with progress. */
object QuestTrackerWidget {
    const val NAME = "QuestTracker"
    const val WIDTH = 420f
    const val ROW_HEIGHT = 32f
    const val MAX_ROWS = 6

    fun create(journal: QuestJournal): GameObject = GameObject(NAME).apply {
        tag = NAME
        addComponent(UICanvasComponent(sortOrder = 10))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject("Panel").apply {
            addComponent(UIElementComponent().placed(1f, 0.3f, -24f, 0f, WIDTH, ROW_HEIGHT * MAX_ROWS))
            addComponent(
                UIListComponent(
                    items = QuestRows.tracker(journal),
                    itemHeight = ROW_HEIGHT,
                    selectionColor = Vector4f(0f, 0f, 0f, 0f),
                ),
            )
        })
    }

    fun refresh(widget: GameObject, journal: QuestJournal) {
        val list = widget.children.firstOrNull { it.name == "Panel" }?.getComponent<UIListComponent>() ?: return
        list.items = QuestRows.tracker(journal)
    }

    fun refreshAll(scene: Scene, journal: QuestJournal) {
        scene.findByTag(NAME).forEach { refresh(it, journal) }
    }
}

/**
 * Keeps the journal and tracker widgets of the scene current and toasts (same look as the achievement toast) when a
 * quest starts, completes or fails and when an objective completes. Runs while paused so a toast raised by a menu
 * action still plays out.
 */
class QuestUiSystem(
    private val events: EventSystem,
    private val quests: QuestService,
    private val journal: QuestJournal = QuestJournal(quests),
    settings: AchievementToastSettings = AchievementToastSettings(anchorX = 0.5f),
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsWhilePaused get() = true

    val queue = AchievementToastQueue(settings)
    val overlay: GameObject = AchievementToast.create().also { it.name = TOAST_NAME }

    private val anchorX = settings.anchorX
    private val anchorY = settings.anchorY
    private val canvas = overlay.getComponent<UICanvasComponent>()!!
    private val panel = overlay.children.first { it.name == "Panel" }
    private val panelElement = panel.getComponent<UIElementComponent>()!!
    private var shown: AchievementDefinition? = null
    private var uiScene: Scene? = null

    private val subscriptions = mutableListOf<() -> Unit>()

    init {
        panelElement.placed(anchorX, anchorY, 0f, 0f, AchievementToast.WIDTH, AchievementToast.HEIGHT)
        listen<QuestStarted> { toast(STARTED_KEY, it.quest.titleKey, it.quest.descriptionKey) }
        listen<QuestCompleted> { toast(COMPLETED_KEY, it.quest.titleKey, it.quest.descriptionKey) }
        listen<QuestFailed> { toast(FAILED_KEY, it.quest.titleKey, it.quest.descriptionKey) }
        listen<QuestObjectiveCompleted> { event ->
            val quest = quests.all.firstOrNull { it.id == event.quest } ?: return@listen
            val objective = quest.objectives.firstOrNull { it.id == event.objective } ?: return@listen
            toast(OBJECTIVE_KEY, quest.titleKey, objective.descriptionKey)
        }
        listen<QuestObjectiveProgressed> { refresh() }
    }

    private inline fun <reified E : Event> listen(noinline handler: (E) -> Unit) {
        val wrapped: (E) -> Unit = { handler(it); refresh() }
        events.subscribe(E::class, wrapped)
        subscriptions += { events.unsubscribe(E::class, wrapped) }
    }

    private fun toast(headerKey: String, titleKey: String, descriptionKey: String) {
        queue.enqueue(AchievementDefinition(headerKey, titleKey, descriptionKey))
    }

    private fun refresh() {
        uiScene?.let {
            QuestJournalWidget.refreshAll(it, journal)
            QuestTrackerWidget.refreshAll(it, journal)
        }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        uiScene = scene
        if (overlay.parent != null && overlay.parent !== scene) overlay.parent?.removeChild(overlay)
        refresh()
    }

    override fun update(dt: Float) {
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
        val travel = (1f - queue.slide) * (AchievementToast.HEIGHT + AchievementToast.MARGIN)
        val margin = AchievementToast.MARGIN
        val direction = if (anchorY >= 0.5f) 1f else -1f
        panelElement.x = 0f
        panelElement.y = (if (anchorY >= 0.5f) -margin else margin) + direction * travel
    }

    private fun fill(definition: AchievementDefinition) {
        part("Header").getComponent<UITextComponent>()!!.key = definition.id
        part("Title").getComponent<UITextComponent>()!!.key = definition.titleKey
        part("Description").getComponent<UITextComponent>()!!.key = definition.descriptionKey
    }

    private fun part(name: String) = panel.children.first { it.name == name }

    override fun destroy() {
        subscriptions.forEach { it() }
        subscriptions.clear()
        queue.clear()
        overlay.parent?.removeChild(overlay)
        super.destroy()
    }

    companion object {
        const val TOAST_NAME = "QuestToast"
        const val STARTED_KEY = "quest.toast.started"
        const val OBJECTIVE_KEY = "quest.toast.objective"
        const val COMPLETED_KEY = "quest.toast.completed"
        const val FAILED_KEY = "quest.toast.failed"
    }
}
