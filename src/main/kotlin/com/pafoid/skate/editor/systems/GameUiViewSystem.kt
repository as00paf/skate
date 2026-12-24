package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.settings.GameUiView
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiEditing
import com.pafoid.skate.engine.ui.UiRenderSystem
import kotlin.reflect.KClass

class GameUiViewPlan(val canvases: List<GameObject>, val dimmed: List<UIElementComponent>)

object GameUiViewPlanner {
    const val DIM_OPACITY = 0.3f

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

class GameUiViewSystem(
    private val view: () -> GameUiView,
    private val playing: () -> Boolean,
    private val systems: SystemManager,
    private val drawList: () -> UiDrawList?,
) : System() {
    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.RENDER
    override val runsBefore: List<KClass<out System>> get() = listOf(UiRenderSystem::class)

    private val canvases = query(UICanvasComponent::class)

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
