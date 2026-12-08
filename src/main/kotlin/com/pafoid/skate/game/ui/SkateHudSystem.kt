package com.pafoid.skate.game.ui

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.EcsChanges
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.game.input.SkateControls
import com.pafoid.skate.game.player.ComboMove
import com.pafoid.skate.game.player.ComboOutcome
import com.pafoid.skate.game.player.SkateCharacter
import com.pafoid.skate.game.player.SkateStateComponent
import com.pafoid.skate.game.player.TrickType
import org.joml.Vector4f

/**
 * The skate HUD in editor Play and the exported game (GPL-21, GPL-23 §6), written into the scene's HUD texts by name:
 *
 * - [GameUi.TRICK_NAME]: the trick in the air with its body spin ("FS 180 Kickflip"), then the one just landed for
 *   [showSec].
 * - [GameUi.COMBO_NAME]: the combo chain and its trick count ("Kickflip + 50-50 + Manual (3)"); it stays [showSec]
 *   after the combo lands, and shows "Bail!" in red when it is lost. No points or score yet.
 * - [GameUi.BALANCE_NAME]: the manual balance (a progress bar, half full when balanced), shown only during a manual.
 * - [GameUi.HINT_NAME]: what the rider can do now in the selected control scheme ([ControlHints]).
 * - [GameUi.PROMPT_NAME]: the interaction prompt from [InteractionFocusChanged] (GPL-24d).
 * - [GameUi.BREATH_NAME] with [GameUi.BREATH_LABEL_NAME]: the controlled character's breath underwater from
 *   [BreathChanged] (GPL-68), shown while below full, in the warning colour below its warning share.
 *
 * Each landed trick publishes [TrickCompleted] (score 0). Names come from the game strings through [string], so the
 * texts follow the language. A new scene (Play, Restart) starts a new run.
 */
class SkateHudSystem(
    private val events: EventSystem? = null,
    private val showSec: Float = 1.5f,
    /** The device the player uses now (INP-20); the hints name only its controls. */
    private val device: () -> InputScheme = { InputScheme.KEYBOARD_MOUSE },
    private val string: (key: String, args: Array<out Any>) -> String = { key, _ -> key },
) : System(priority = ExecutionPriority.DEFAULT) {

    /** What the texts show right now: key and args ("" key hides a text). */
    data class Line(val key: String = "", val args: List<String> = emptyList())

    var promptKey = ""
        private set
    var trickLine = Line()
        private set
    var comboLine = Line()
        private set
    var hintKey = ""
        private set
    /** Manual balance meter fill (0..1), null while hidden. */
    var balanceFill: Float? = null
        private set
    /** Breath meter fill (0..1), null while hidden (full, or no controlled swimmer). */
    var breathFill: Float? = null
        private set
    /** The breath meter is in its warning colour. */
    var breathWarning: Boolean = false
        private set
    /** The character [breathFill] is about; dropped when it is no longer the controlled one. */
    private var breathBody: GameObject? = null

    private var seenLanded = 0
    private var seenResults = 0
    /** The skater followed (its state component: the view is made anew each frame). */
    private var rider: SkateStateComponent? = null
    private var trickShownFor = 0f
    private var comboShownFor = 0f
    private var comboBailed = false

    private val riders = query(SkateStateComponent::class)
    private val texts = HashMap<String, MutableList<UITextComponent>>()
    private val meters = mutableListOf<Pair<UIElementComponent, UIProgressBarComponent>>()
    private val breathMeters = mutableListOf<Pair<UIElementComponent, UIProgressBarComponent>>()
    private var textsVersion = -1L

    init {
        events?.subscribe<InteractionFocusChanged> { promptKey = it.promptKey.orEmpty() }
        events?.subscribe<BreathChanged> { onBreath(it) }
    }

    /** Follows the controlled character's breath; other characters' breath is not shown. */
    fun onBreath(event: BreathChanged) {
        if (!isControlledCharacter(event.body)) return
        breathBody = event.body
        breathFill = event.fraction.takeIf { it < 1f }
        breathWarning = event.warning
    }

    override fun init(scene: Scene) {
        super.init(scene)
        promptKey = ""
        trickLine = Line()
        comboLine = Line()
        hintKey = ""
        balanceFill = null
        breathFill = null
        breathWarning = false
        breathBody = null
        rider = null
        trickShownFor = 0f
        comboShownFor = 0f
        comboBailed = false
        textsVersion = -1L
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) return
        breathBody?.let { body ->
            if (body.isDead || !isControlledCharacter(body)) { breathFill = null; breathBody = null }
        }
        val behavior = findRider()
        if (behavior == null) {
            hintKey = ""
            balanceFill = null
            return writeTexts()
        }
        if (behavior.skate !== rider) {
            rider = behavior.skate
            seenLanded = behavior.landedTricks
            seenResults = behavior.combo.resultCount
        }
        updateTrick(behavior, dt)
        updateCombo(behavior, dt)
        val swim = riders.entities.firstOrNull { SkateCharacter.of(it) != null }?.getComponent<SwimComponent>()?.takeIf { it.enabled }?.state
        hintKey = ControlHints.key(SkateControls.scheme, ControlHints.situation(behavior, swim), device())
        balanceFill = behavior.manualBalance?.let { (it + 1f) / 2f }
        writeTexts()
    }

    private fun updateTrick(behavior: SkateCharacter, dt: Float) {
        val inAir = behavior.trick
        val spin = behavior.airSpin
        when {
            behavior.landedTricks > seenLanded -> {
                seenLanded = behavior.landedTricks
                behavior.lastLanded?.let { landed ->
                    trickLine = line(landed)
                    trickShownFor = 0f
                    events?.publish(TrickCompleted(landed.trick.nameKey, 0, 1f))
                }
            }
            inAir != null && (inAir != TrickType.OLLIE || spin != null) -> {
                trickLine = line(ComboMove.Air(inAir, spin))
                trickShownFor = 0f
            }
            trickLine.key.isNotEmpty() -> {
                trickShownFor += dt
                if (trickShownFor >= showSec) trickLine = Line()
            }
        }
    }

    private fun updateCombo(behavior: SkateCharacter, dt: Float) {
        val combo = behavior.combo
        val result = combo.lastResult
        when {
            combo.moves.isNotEmpty() -> {
                comboLine = chainLine(combo.moves)
                comboBailed = false
                comboShownFor = 0f
                seenResults = combo.resultCount
            }
            combo.resultCount > seenResults && result != null -> {
                seenResults = combo.resultCount
                comboBailed = result.outcome == ComboOutcome.BAILED
                comboLine = if (comboBailed) Line(HUD_BAIL_KEY) else chainLine(result.moves)
                comboShownFor = 0f
            }
            comboLine.key.isNotEmpty() -> {
                comboShownFor += dt
                if (comboShownFor >= showSec) comboLine = Line()
            }
        }
    }

    private fun line(move: ComboMove) = Line(HUD_LINE_KEY, listOf(move.label(string)))

    private fun chainLine(moves: List<ComboMove>) =
        Line(HUD_COMBO_KEY, listOf(moves.joinToString(" + ") { it.label(string) }, moves.size.toString()))

    /** The first skate rider anywhere in the scene, e.g. a skater parented under its board (GPL-25). */
    private fun findRider(): SkateCharacter? = riders.entities.firstNotNullOfOrNull { SkateCharacter.of(it) }

    private fun writeTexts() {
        if (textsVersion != EcsChanges.version) {
            textsVersion = EcsChanges.version
            texts.clear()
            meters.clear()
            breathMeters.clear()
            collect(scene)
        }
        write(GameUi.TRICK_NAME, trickLine)
        write(GameUi.COMBO_NAME, comboLine)
        write(GameUi.HINT_NAME, Line(hintKey))
        write(GameUi.PROMPT_NAME, Line(promptKey))
        texts[GameUi.COMBO_NAME]?.forEach { it.color.set(if (comboBailed) BAIL_COLOR else NORMAL_COLOR) }
        val fill = balanceFill
        meters.forEach { (element, bar) ->
            element.visible = fill != null
            if (fill != null) bar.value = fill
        }
        val breath = breathFill
        write(GameUi.BREATH_LABEL_NAME, Line(if (breath != null) HUD_BREATH_KEY else ""))
        breathMeters.forEach { (element, bar) ->
            element.visible = breath != null
            if (breath != null) {
                bar.value = breath
                bar.fillColor.set(if (breathWarning) BREATH_WARNING_COLOR else BREATH_COLOR)
            }
        }
    }

    private fun write(name: String, line: Line) {
        texts[name]?.forEach { text ->
            text.key = line.key
            if (text.args != line.args) text.args = line.args
        }
    }

    /** Caches the HUD widgets; walked again only after the scene tree changes (GPL-25). */
    private fun collect(root: GameObject) {
        for (child in root.children) {
            when (child.name) {
                GameUi.TRICK_NAME, GameUi.COMBO_NAME, GameUi.HINT_NAME, GameUi.PROMPT_NAME, GameUi.BREATH_LABEL_NAME ->
                    child.getComponent<UITextComponent>()?.let { texts.getOrPut(child.name) { mutableListOf() } += it }
                GameUi.BALANCE_NAME -> {
                    val element = child.getComponent<UIElementComponent>()
                    val bar = child.getComponent<UIProgressBarComponent>()
                    if (element != null && bar != null) meters += element to bar
                }
                GameUi.BREATH_NAME -> {
                    val element = child.getComponent<UIElementComponent>()
                    val bar = child.getComponent<UIProgressBarComponent>()
                    if (element != null && bar != null) breathMeters += element to bar
                }
            }
            collect(child)
        }
    }
}

/** Game strings: one resolved name, the chain with its count, and the lost combo. */
const val HUD_LINE_KEY = "hud.line"
const val HUD_COMBO_KEY = "hud.comboLine"
const val HUD_BAIL_KEY = "hud.bail"
/** Game string of the breath meter's label (GPL-68). */
const val HUD_BREATH_KEY = "hud.breath"

private val NORMAL_COLOR = Vector4f(1f, 1f, 1f, 1f)
private val BAIL_COLOR = Vector4f(0.95f, 0.25f, 0.2f, 1f)
private val BREATH_COLOR = Vector4f(0.35f, 0.75f, 1f, 1f)
private val BREATH_WARNING_COLOR = Vector4f(0.95f, 0.3f, 0.2f, 1f)
