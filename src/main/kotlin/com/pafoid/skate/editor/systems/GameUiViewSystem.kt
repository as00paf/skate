package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.settings.GameUiView
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiEditing
import com.pafoid.skate.engine.ui.UiRenderSystem
import kotlin.reflect.KClass

/** The canvases the edit view draws this frame, with the elements drawn at [GameUiViewPlanner.DIM_OPACITY]. */
class GameUiViewPlan(val canvases: List<GameObject>, val dimmed: List<UIElementComponent>)

object GameUiViewPlanner {
    const val DIM_OPACITY = 0.3f

    /** Null when the game UI draws exactly as in the game: in Play, or [GameUiView.ALL] with nothing to dim. */
    fun plan(view: GameUiView, playing: Boolean, selected: GameObject?, canvases: List<GameObject>): GameUiViewPlan? {
        if (playing) return null
        val canvasGo = selected?.let(UiEditing::canvasOf)
        val dimmed = if (selected != null && canvasGo != null && selected !== canvasGo) {
            dimmedElements(selected, canvasGo)
        } else {
            emptyList()
        }
        return when (view) {
            GameUiView.HIDDEN -> GameUiViewPlan(emptyList(), emptyList())
            GameUiView.SELECTED_CANVAS -> GameUiViewPlan(listOfNotNull(canvasGo?.takeIf { it in canvases }), dimmed)
            GameUiView.ALL -> if (dimmed.isEmpty()) null else GameUiViewPlan(canvases, dimmed)
        }
    }

    /**
     * The elements of [canvasGo] that neither contain [selected] nor are inside it. Only the topmost of each dimmed
     * branch is listed: opacity multiplies down the tree, so its children dim with it.
     */
    fun dimmedElements(selected: GameObject, canvasGo: GameObject): List<UIElementComponent> {
        val out = ArrayList<UIElementComponent>()
        var lit = selected
        var parent = selected.parent
        while (parent != null) {
            for (child in parent.children) {
                if (child === lit || child.getComponent<UICanvasComponent>() != null) continue
                child.getComponent<UIElementComponent>()?.let(out::add)
            }
            if (parent === canvasGo) break
            lit = parent
            parent = parent.parent
        }
        return out
    }

    /** The dimmed opacities live only for this call: the saved values are put back even when drawing throws. */
    fun draw(plan: GameUiViewPlan, list: UiDrawList, draw: (UiDrawList, List<GameObject>) -> Unit) {
        if (plan.canvases.isEmpty()) return
        val saved = FloatArray(plan.dimmed.size) { plan.dimmed[it].opacity }
        try {
            plan.dimmed.forEach { it.opacity *= DIM_OPACITY }
            draw(list, plan.canvases)
        } finally {
            plan.dimmed.forEachIndexed { i, e -> e.opacity = saved[i] }
        }
    }
}

/**
 * The viewport's Game UI view in edit mode. Runs just before the engine's [UiRenderSystem]: when the view differs from
 * the game's, it turns that system off for the frame and draws the planned canvases through it instead.
 */
class GameUiViewSystem(
    private val view: () -> GameUiView,
    private val playing: () -> Boolean,
    private val systems: SystemManager,
    private val drawList: () -> UiDrawList?,
) : System(ExecutionPriority.LATE) {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.RENDER
    override val runsBefore: List<KClass<out System>> get() = listOf(UiRenderSystem::class)

    private val canvases = query(UICanvasComponent::class)

    /** The renderer this system turned off; one turned off by anything else (its error handler) stays off. */
    private var turnedOff: UiRenderSystem? = null

    override fun render(alpha: Float) {
        val ui = systems.getSystem<UiRenderSystem>()
        val plan = ui?.let { GameUiViewPlanner.plan(view(), playing(), scene.selectedGameObject, canvases.entities) }
        if (ui == null || plan == null) {
            restore()
        } else if (takeOver(ui)) {
            drawList()?.let { GameUiViewPlanner.draw(plan, it, ui::draw) }
        }
    }

    /** Whether this system draws for [ui] this frame: false while something else keeps it off. */
    private fun takeOver(ui: UiRenderSystem): Boolean {
        if (turnedOff !== ui) {
            restore()
            if (ui.enabled) {
                ui.enabled = false
                turnedOff = ui
            }
        }
        return turnedOff === ui
    }

    private fun restore() {
        turnedOff?.enabled = true
        turnedOff = null
    }
}
