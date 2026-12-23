package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.ComponentQuery
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.Serializable

/** What asked to pause: Esc or gamepad Start, the Android back button, or the app leaving the screen. */
enum class PauseSource { KEY, BACK, BACKGROUND }

/**
 * Published whenever the player asks to pause, whether or not the scene has a pause menu, so a game without the stock
 * menu can run its own; scripts get it as `game.pause_requested` with `{source}` (`key`, `back`, `background`).
 */
data class PauseRequested(val source: PauseSource) : GameplayEvent("game.pause_requested")

/** The scene's pause menu: [PauseMenuSystem] runs it in Play. A scene without one has no pause menu. */
@Serializable
class PauseMenuComponent(
    /** False where only a script opens the menu, as a title screen's options page: Esc and Start leave it closed. */
    var opensOnPause: Boolean = true,
) : Component()

/** The scene's inventory screen: [InventoryScreenSystem] runs it in Play. */
@Serializable
class InventoryScreenComponent : Component()

/** The scene's container screen: [ContainerScreenSystem] runs it in Play. */
@Serializable
class ContainerScreenComponent : Component()

/**
 * Finds the screen a game put in its scene: the first object [markers] matches, when it holds the canvas, else its
 * first child that does. A marker with neither gets [stock] as a runtime-only child while the scene plays, so the
 * generated tree is never saved.
 */
class UiScreenBinding(private val markers: ComponentQuery, private val stock: () -> GameObject) {
    var root: GameObject? = null
        private set

    val canvas: UICanvasComponent? get() = root?.getComponent<UICanvasComponent>()

    /** The root to bind now. Outside Play an authored root stays bound and a generated one goes. */
    fun next(playing: Boolean): GameObject? = if (playing) find() else root?.takeUnless { it.isRuntimeOnly }

    /** Drops the previous root (removing it when it was generated) and binds [next]. */
    fun bind(next: GameObject?) {
        root?.takeIf { it.isRuntimeOnly }?.let { it.parent?.removeChild(it) }
        root = next
    }

    private fun find(): GameObject? = markers.entities.firstOrNull()?.let { marker ->
        when {
            marker.getComponent<UICanvasComponent>() != null -> marker
            else -> marker.children.firstOrNull { it.getComponent<UICanvasComponent>() != null } ?: stock().also {
                it.isRuntimeOnly = true
                marker.addChild(it)
            }
        }
    }
}
