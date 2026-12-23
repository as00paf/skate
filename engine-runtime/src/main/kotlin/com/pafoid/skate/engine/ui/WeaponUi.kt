package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.weapons.Ammo
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponPhase
import com.pafoid.skate.engine.gameplay.weapons.WeaponState
import com.pafoid.skate.engine.getComponent
import org.joml.Vector4f

object WeaponUiKeys {
    const val AMMO = "weapon.ammo"
    const val AMMO_INFINITE = "weapon.ammo.infinite"
}

/** Crosshair tick placement: the gap widens with the weapon's spread and kicks open for a moment after a shot. */
object CrosshairLayout {
    const val BASE_GAP = 6f
    const val PIXELS_PER_DEGREE = 8f
    const val KICK_GAP = 10f
    const val KICK_SECONDS = 0.15f
    const val TICK_LENGTH = 14f
    const val TICK_THICKNESS = 3f

    /** [kick] is 1 right after a shot and falls to 0. */
    fun gap(spreadDeg: Float, kick: Float): Float =
        BASE_GAP + spreadDeg.coerceAtLeast(0f) * PIXELS_PER_DEGREE + kick.coerceIn(0f, 1f) * KICK_GAP

    fun tickOffset(gap: Float) = gap + TICK_LENGTH * 0.5f
}

/** The HUD ammo block: weapon name, magazine / reserve, and a reload progress bar while reloading. */
object AmmoWidget {
    const val NAME = "AmmoWidget"
    const val NAME_TEXT = "WeaponName"
    const val AMMO_TEXT = "AmmoText"
    const val RELOAD_BAR = "ReloadBar"
    const val WIDTH = 320f
    private const val BAR_HEIGHT = 8f

    fun create(): GameObject = GameObject(NAME).apply {
        tag = NAME
        addComponent(UICanvasComponent(sortOrder = 10, visible = false))
        addComponent(UIElementComponent().stretched())
        addChild(GameObject(NAME_TEXT).apply {
            addComponent(UIElementComponent().placed(1f, 1f, -24f, -104f, WIDTH, 32f))
            addComponent(UITextComponent(fontSize = 24f, alignX = 1f))
        })
        addChild(GameObject(AMMO_TEXT).apply {
            addComponent(UIElementComponent().placed(1f, 1f, -24f, -60f, WIDTH, 48f))
            addComponent(UITextComponent(key = WeaponUiKeys.AMMO, fontSize = 44f, alignX = 1f))
        })
        addChild(GameObject(RELOAD_BAR).apply {
            addComponent(UIElementComponent(visible = false).placed(1f, 1f, -24f, -48f, WIDTH, BAR_HEIGHT))
            addComponent(UIProgressBarComponent(fillColor = Vector4f(0.95f, 0.75f, 0.2f, 1f)))
        })
    }

    fun apply(widget: GameObject, view: AmmoView?) {
        widget.getComponent<UICanvasComponent>()?.computedVisible = view != null
        if (view == null) return
        widget.child(NAME_TEXT)?.getComponent<UITextComponent>()?.let {
            it.key = view.nameKey
            it.args = emptyList()
        }
        widget.child(AMMO_TEXT)?.getComponent<UITextComponent>()?.let {
            it.key = if (view.reserve == null) WeaponUiKeys.AMMO_INFINITE else WeaponUiKeys.AMMO
            it.args = listOfNotNull(view.magazine.toString(), view.reserve?.toString())
        }
        widget.child(RELOAD_BAR)?.let { bar ->
            bar.getComponent<UIElementComponent>()?.computedVisible = view.reloadProgress != null
            bar.getComponent<UIProgressBarComponent>()?.value = view.reloadProgress ?: 0f
        }
    }

    private fun GameObject.child(name: String) = children.firstOrNull { it.name == name }
}

/** The crosshair: four ticks around the centre and a dot, shown while a weapon is in hand. */
object CrosshairWidget {
    const val NAME = "CrosshairWidget"
    private val TICKS = listOf("Left", "Right", "Up", "Down")
    private val COLOR = Vector4f(1f, 1f, 1f, 0.9f)

    fun create(): GameObject = GameObject(NAME).apply {
        tag = NAME
        addComponent(UICanvasComponent(sortOrder = 10, visible = false))
        addComponent(UIElementComponent().stretched())
        TICKS.forEach { addChild(tick(it)) }
        addChild(GameObject("Dot").apply {
            addComponent(
                UIElementComponent().placed(
                    0.5f, 0.5f, 0f, 0f, CrosshairLayout.TICK_THICKNESS, CrosshairLayout.TICK_THICKNESS,
                ),
            )
            addComponent(UIImageComponent(tint = COLOR))
        })
    }

    private fun tick(name: String) = GameObject(name).apply {
        val horizontal = name == "Left" || name == "Right"
        val w = if (horizontal) CrosshairLayout.TICK_LENGTH else CrosshairLayout.TICK_THICKNESS
        val h = if (horizontal) CrosshairLayout.TICK_THICKNESS else CrosshairLayout.TICK_LENGTH
        addComponent(UIElementComponent().placed(0.5f, 0.5f, 0f, 0f, w, h))
        addComponent(UIImageComponent(tint = COLOR))
    }

    fun apply(widget: GameObject, spreadDeg: Float?, kick: Float) {
        widget.getComponent<UICanvasComponent>()?.computedVisible = spreadDeg != null
        if (spreadDeg == null) return
        val offset = CrosshairLayout.tickOffset(CrosshairLayout.gap(spreadDeg, kick))
        widget.children.forEach { tick ->
            val element = tick.getComponent<UIElementComponent>() ?: return@forEach
            when (tick.name) {
                "Left" -> element.x = -offset
                "Right" -> element.x = offset
                "Up" -> element.y = -offset
                "Down" -> element.y = offset
            }
        }
    }
}

/** What the ammo block shows; [reserve] is null without an ammo item, [reloadProgress] null when not reloading. */
data class AmmoView(
    val nameKey: String,
    val magazine: Int,
    val reserve: Int?,
    val reloadProgress: Float?,
)

/**
 * Binds the ammo block and the crosshair to the controlled character's [WeaponHolderComponent] and its inventory.
 * A scene without an [AmmoWidget] or [CrosshairWidget] gets one, never saved, the first time the player holds a weapon.
 * Outside Play the scene's own widgets stay as authored.
 */
class WeaponUiSystem(private val events: EventSystem) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    private val holders = query(WeaponHolderComponent::class)
    private var uiScene: Scene? = null
    private var kick = 0f
    private val onFired: (WeaponFired) -> Unit = {
        if (isControlledCharacter(it.holder)) kick = 1f
    }

    init {
        events.subscribe(WeaponFired::class, onFired)
    }

    override fun init(scene: Scene) {
        super.init(scene)
        uiScene = scene
    }

    override fun update(dt: Float) {
        val scene = uiScene?.takeIf { it.isRunning } ?: return
        kick = (kick - dt / CrosshairLayout.KICK_SECONDS).coerceAtLeast(0f)
        val holder = holders.entities.firstOrNull { isControlledCharacter(it) && !isCorpse(it) }
        val weapons = holder?.getComponent<WeaponHolderComponent>()
        val state = weapons?.activeId?.let { weapons.states[it] }
        val raised = holder?.getComponent<PlayerController>()?.sights?.raised ?: 0f
        val view = if (holder != null && state != null) ammoView(holder, state) else null
        if (view != null) ensureWidgets(scene)
        scene.findByTag(AmmoWidget.NAME).forEach { AmmoWidget.apply(it, view) }
        scene.findByTag(CrosshairWidget.NAME).forEach {
            CrosshairWidget.apply(it, state?.definition?.spreadAt(raised), kick)
        }
    }

    private fun ammoView(holder: GameObject, state: WeaponState): AmmoView {
        val def = state.definition
        val inventory = holder.getComponent<InventoryComponent>()?.inventory
        return AmmoView(
            nameKey = def.nameKey.ifEmpty { def.id },
            magazine = state.magazine,
            reserve = if (def.ammoType.isBlank()) null else Ammo.reserve(inventory, def.ammoType),
            reloadProgress = if (state.phase == WeaponPhase.RELOADING) state.reloadProgress else null,
        )
    }

    private fun ensureWidgets(scene: Scene) {
        if (scene.findByTag(AmmoWidget.NAME).isEmpty()) addWidget(scene, AmmoWidget.create())
        if (scene.findByTag(CrosshairWidget.NAME).isEmpty()) addWidget(scene, CrosshairWidget.create())
    }

    private fun addWidget(scene: Scene, widget: GameObject) {
        widget.isRuntimeOnly = true
        scene.addChild(widget)
    }

    override fun destroy() {
        events.unsubscribe(WeaponFired::class, onFired)
        super.destroy()
    }
}
