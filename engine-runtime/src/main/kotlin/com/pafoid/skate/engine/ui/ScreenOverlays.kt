package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.events.DamagedEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.max
import kotlin.math.sqrt

/** An opacity that starts at [peak], stays there for the [hold] part of its [seconds], then falls to 0. */
class ScreenFade(private val peak: Float, private val seconds: Float, private val hold: Float = 0f) {
    private var age = 0f

    val done: Boolean get() = age >= seconds

    val opacity: Float
        get() {
            val held = seconds * hold
            return when {
                done -> 0f
                age <= held -> peak
                else -> peak * (1f - (age - held) / (seconds - held))
            }
        }

    fun advance(dt: Float) {
        age += dt
    }
}

/** How strongly each screen edge shows, 0..1. */
data class ScreenEdges(val top: Float, val right: Float, val bottom: Float, val left: Float) {
    /** The stronger of the two on each edge, with [other] scaled by [scale]. */
    fun strongest(other: ScreenEdges, scale: Float) = ScreenEdges(
        max(top, other.top * scale),
        max(right, other.right * scale),
        max(bottom, other.bottom * scale),
        max(left, other.left * scale),
    )

    companion object {
        val NONE = ScreenEdges(0f, 0f, 0f, 0f)
        val ALL = ScreenEdges(1f, 1f, 1f, 1f)
    }
}

/** The numbers behind the damage flash and the low-health vignette. */
object DamageOverlayMath {
    const val FLASH_SECONDS = 0.7f
    const val LOW_HEALTH = 0.35f
    private const val FLASH_MIN = 0.45f
    private const val FLASH_PER_HEALTH = 2f
    private const val VIGNETTE_MIN = 0.35f
    private const val MIN_DISTANCE = 0.05f

    /**
     * The edges facing damage that came from [offset] (world, relative to the character), seen by a camera looking
     * along [forward]: in front is the top edge, behind the bottom one. Every edge when there is no direction.
     */
    fun edges(forward: Vector3f, offset: Vector3f?): ScreenEdges {
        val distance = offset?.let { sqrt(it.x * it.x + it.z * it.z) } ?: 0f
        val length = sqrt(forward.x * forward.x + forward.z * forward.z)
        if (offset == null || !(distance > MIN_DISTANCE) || !(length > 0f)) return ScreenEdges.ALL
        val scale = 1f / (distance * length)
        val ahead = (offset.x * forward.x + offset.z * forward.z) * scale
        val right = (offset.z * forward.x - offset.x * forward.z) * scale
        return ScreenEdges(max(0f, ahead), max(0f, right), max(0f, -ahead), max(0f, -right))
    }

    /** Peak opacity of the flash for [applied] damage to a character of [maxHealth]; 0 when nothing was taken. */
    fun flash(applied: Float, maxHealth: Float): Float = when {
        !(applied > 0f) -> 0f
        maxHealth <= 0f -> 1f
        else -> (FLASH_MIN + FLASH_PER_HEALTH * applied / maxHealth).coerceAtMost(1f)
    }

    /** Opacity of the vignette at a [fraction] of full health: 0 above [LOW_HEALTH], full at 0. */
    fun vignette(fraction: Float): Float =
        if (fraction >= LOW_HEALTH) 0f else 1f - (1f - VIGNETTE_MIN) * fraction.coerceAtLeast(0f) / LOW_HEALTH
}

/**
 * Damage shown over the view and under the HUD: a glow on the screen edges facing the attacker and the low-health
 * vignette. A scene's own canvas with the tag [NAME] replaces the default one; its images keep their tint and texture,
 * and a part it leaves out does not show.
 */
object DamageOverlay {
    const val NAME = "DamageOverlay"
    const val VIGNETTE = "Vignette"
    const val TOP = "Top"
    const val RIGHT = "Right"
    const val BOTTOM = "Bottom"
    const val LEFT = "Left"
    private const val SORT_ORDER = -10
    private const val GLOW_DEPTH = 360f
    private val VIGNETTE_TINT = Vector4f(0.4f, 0f, 0f, 0.9f)
    private val GLOW_TINT = Vector4f(0.85f, 0.04f, 0.02f, 0.75f)

    fun create(): GameObject = overlayCanvas(NAME, SORT_ORDER).apply {
        addChild(image(VIGNETTE, UIElementComponent().stretched(), VIGNETTE_TINT, EngineDefaults.Overlays.VIGNETTE))
        addChild(glow(TOP, alongX = true, at = 0f))
        addChild(glow(RIGHT, alongX = false, at = 1f))
        addChild(glow(BOTTOM, alongX = true, at = 1f))
        addChild(glow(LEFT, alongX = false, at = 0f))
    }

    /** Centred on its edge, so half of the image lies outside the screen. */
    private fun glow(name: String, alongX: Boolean, at: Float): GameObject {
        val element = UIElementComponent(
            pivotX = 0.5f, pivotY = 0.5f,
            width = if (alongX) 0f else 2f * GLOW_DEPTH, height = if (alongX) 2f * GLOW_DEPTH else 0f,
        )
        if (alongX) element.anchors(0f, at, 1f, at) else element.anchors(at, 0f, at, 1f)
        return image(name, element, GLOW_TINT, EngineDefaults.Overlays.GLOW)
    }

    fun apply(overlay: GameObject, edges: ScreenEdges, vignette: Float) {
        overlay.getComponent<UICanvasComponent>()?.computedVisible = edges != ScreenEdges.NONE || vignette > 0f
        overlay.setOpacity(VIGNETTE, vignette)
        overlay.setOpacity(TOP, edges.top)
        overlay.setOpacity(RIGHT, edges.right)
        overlay.setOpacity(BOTTOM, edges.bottom)
        overlay.setOpacity(LEFT, edges.left)
    }
}

/** The screen going white, over the HUD and under menus. A scene's own canvas with the tag [NAME] replaces it. */
object WhiteOutOverlay {
    const val NAME = "WhiteOutOverlay"
    const val WHITE = "White"
    private const val SORT_ORDER = 40

    fun create(): GameObject = overlayCanvas(NAME, SORT_ORDER).apply {
        addChild(image(WHITE, UIElementComponent().stretched(), Vector4f(1f), null))
    }

    fun apply(overlay: GameObject, opacity: Float) {
        overlay.getComponent<UICanvasComponent>()?.computedVisible = opacity > 0f
        overlay.setOpacity(WHITE, opacity)
    }
}

private fun overlayCanvas(name: String, order: Int) = GameObject(name).apply {
    tag = name
    addComponent(UICanvasComponent(sortOrder = order, visible = false).apply { useSafeArea = false })
    addComponent(UIElementComponent(interactable = false).stretched())
}

private fun image(name: String, element: UIElementComponent, tint: Vector4f, texture: String?) = GameObject(name)
    .addComponent(element.apply { interactable = false })
    .addComponent(UIImageComponent(texturePath = texture, tint = Vector4f(tint)))

private fun GameObject.setOpacity(name: String, opacity: Float) {
    children.firstOrNull { it.name == name }?.getComponent<UIElementComponent>()?.opacity = opacity
}

/**
 * Draws what happens to the controlled character over the whole screen, in Play: a flash on the edges facing each
 * [DamagedEvent]'s origin, a vignette while its health is low, and the [whiteOut] a gameplay system asks for. The
 * default overlays join the scene the first time one is needed and are never saved.
 *
 * [forward] is the horizontal look direction of the active camera.
 */
class ScreenOverlaySystem(
    private val events: EventSystem,
    private val forward: () -> Vector3f,
) : System() {
    override val phase: SystemPhase get() = SystemPhase.PRE_UPDATE

    override val runsInEditMode: Boolean get() = true

    private class Hit(val target: GameObject, val origin: Vector3f?, val fade: ScreenFade)

    private val healths = query(HealthComponent::class)
    private val hits = ArrayList<Hit>()
    private val whites = ArrayList<ScreenFade>()
    private var vignette = 0f
    private val onDamaged: (DamagedEvent) -> Unit = ::damaged

    init {
        events.subscribe(DamagedEvent::class, onDamaged)
    }

    override fun init(scene: Scene) {
        super.init(scene)
        clear()
    }

    /**
     * Whites out the player's screen at [strength] (0..1) for [seconds], fading during the last part; the screen is
     * clear again after that time. While several run, the strongest shows.
     */
    fun whiteOut(strength: Float, seconds: Float) {
        if (strength > 0f && seconds > 0f && seconds.isFinite()) {
            whites.add(ScreenFade(strength.coerceAtMost(1f), seconds, WHITE_HOLD))
        }
    }

    private fun damaged(event: DamagedEvent) {
        val health = event.target.getComponent<HealthComponent>()?.takeIf { isControlledCharacter(event.target) }
        val peak = health?.let { DamageOverlayMath.flash(event.applied, it.max) } ?: 0f
        if (peak <= 0f) return
        if (hits.size == MAX_HITS) hits.removeAt(0)
        hits.add(Hit(event.target, event.origin, ScreenFade(peak, DamageOverlayMath.FLASH_SECONDS)))
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) {
            clear()
            return
        }
        hits.forEach { it.fade.advance(dt) }
        hits.removeAll { it.fade.done }
        whites.forEach { it.advance(dt) }
        whites.removeAll { it.done }
        val step = dt / VIGNETTE_SECONDS
        vignette += (lowHealth() - vignette).coerceIn(-step, step)

        val edges = edges()
        overlays(DamageOverlay.NAME, edges != ScreenEdges.NONE || vignette > 0f, DamageOverlay::create)
            .forEach { DamageOverlay.apply(it, edges, vignette) }
        val white = whites.maxOfOrNull { it.opacity } ?: 0f
        overlays(WhiteOutOverlay.NAME, white > 0f, WhiteOutOverlay::create)
            .forEach { WhiteOutOverlay.apply(it, white) }
    }

    private fun lowHealth(): Float = healths.entities.filter(::isControlledCharacter).maxOfOrNull { character ->
        val health = character.getComponent<HealthComponent>()
        if (health == null || health.max <= 0f) 0f else DamageOverlayMath.vignette(health.current / health.max)
    } ?: 0f

    private fun edges(): ScreenEdges = hits.fold(ScreenEdges.NONE) { shown, hit ->
        val offset = hit.origin?.let { Vector3f(it).sub(CharacterBodies.positionOf(hit.target)) }
        shown.strongest(DamageOverlayMath.edges(forward(), offset), hit.fade.opacity)
    }

    private fun overlays(tag: String, needed: Boolean, create: () -> GameObject): List<GameObject> {
        val found = scene.findByTag(tag)
        if (found.isNotEmpty() || !needed) return found
        val overlay = create().also { it.isRuntimeOnly = true }
        scene.addChild(overlay)
        return listOf(overlay)
    }

    private fun clear() {
        hits.clear()
        whites.clear()
        vignette = 0f
    }

    override fun destroy() {
        events.unsubscribe(DamagedEvent::class, onDamaged)
        super.destroy()
    }

    private companion object {
        const val MAX_HITS = 8
        const val WHITE_HOLD = 0.4f
        const val VIGNETTE_SECONDS = 0.5f
    }
}
