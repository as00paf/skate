package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager.ExecutionPriority
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import org.joml.Vector4f

/** Above any gameplay, character or script context. */
private const val MODAL_PRIORITY = 1_000_000

/** What Restart and Quit do on the current host; everything else in the pause menu is shared. */
class PauseMenuActions(
    /** Game: reload the scene as it was at launch. Editor: restart Play from the pre-play snapshot. */
    var restart: () -> Unit = {},
    /** Game: close the window. Editor: Stop. */
    var quit: () -> Unit = {},
)

/** One row of the pause menu panel, see [PauseMenu.definition]. */
data class PauseMenuEntry(val name: String, val kind: Kind, val textKey: String, val height: Float) {
    enum class Kind { TEXT, BUTTON, SLIDER, OTHER }
}

/** The runtime pause menu: a modal canvas with Resume, Restart, Language, Quit and a volume slider. */
object PauseMenu {
    const val NAME = "PauseMenu"
    const val RESUME = "Resume"
    const val RESTART = "Restart"
    const val LANGUAGE = "Language"
    const val QUIT = "Quit"
    const val VOLUME = "Volume"

    /** Name prefix of the rows of game options ([GameOption]), placed after Language. */
    const val OPTION_PREFIX = "Option:"
    const val PANEL = "Panel"
    /** Panel height without game options, and what each option row adds (button height + spacing). */
    const val PANEL_HEIGHT = 744f
    const val OPTION_ROW_HEIGHT = 104f

    fun create(): GameObject = GameObject(NAME).apply {
        addComponent(UICanvasComponent(sortOrder = 100, visible = false, modal = true))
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
                        paddingLeft = 40f, paddingTop = 40f, paddingRight = 40f, paddingBottom = 40f,
                        spacing = 24f, fillCross = true,
                    )
                ).placed(0.5f, 0.5f, 0f, 0f, 640f, PANEL_HEIGHT)
            )
            addComponent(UIImageComponent(tint = Vector4f(0.1f, 0.1f, 0.14f, 0.95f)))
            addChild(text("Title", "pause.title", 64f).also { it.getComponent<UIElementComponent>()!!.height = 90f })
            addChild(button(RESUME, "pause.resume"))
            addChild(button(RESTART, "pause.restart"))
            addChild(button(LANGUAGE, "pause.language"))
            addChild(button(QUIT, "pause.quit"))
            addChild(text("VolumeLabel", "pause.volume", 36f, alignX = 0f).also { it.getComponent<UIElementComponent>()!!.height = 48f })
            addChild(GameObject(VOLUME).apply {
                addComponent(UIElementComponent(height = 40f))
                addComponent(UISliderComponent(0f, 1f, 1f, 0.05f))
            })
        })
    }

    /**
     * What [menu] shows, in panel order: each entry's name, widget kind, text key and height. Editor Play and the
     * exported game must produce the same list.
     */
    fun definition(menu: GameObject): List<PauseMenuEntry> {
        val panel = find(menu, PANEL) ?: return emptyList()
        return panel.children.map { go ->
            val height = go.getComponent<UIElementComponent>()?.height ?: 0f
            val button = go.getComponent<UIButtonComponent>()
            val text = go.getComponent<UITextComponent>()
            val slider = go.getComponent<UISliderComponent>()
            when {
                button != null -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.BUTTON, button.labelKey, height)
                slider != null -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.SLIDER, "", height)
                text != null -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.TEXT, text.key, height)
                else -> PauseMenuEntry(go.name, PauseMenuEntry.Kind.OTHER, "", height)
            }
        }
    }

    /**
     * Everything [menu] draws, one line per object in tree order: its path, canvas, element (anchors,
     * offsets, size, layout, laid-out rect), image, text, button and slider fields, with each text and label resolved
     * through [strings] when given. Two hosts show the same menu exactly when their snapshots are equal.
     */
    fun snapshot(menu: GameObject, strings: StringManager? = null): List<String> = buildList {
        fun text(key: String) = if (strings == null || key.isEmpty()) "" else " \"${strings.getString(key)}\""
        fun walk(go: GameObject, path: String) {
            val parts = mutableListOf(path)
            go.getComponent<UICanvasComponent>()?.let {
                parts += "canvas(sort=${it.sortOrder} ${it.scaleMode} ${it.referenceWidth}x${it.referenceHeight} match=${it.match} visible=${it.visible} modal=${it.modal})"
            }
            go.getComponent<UIElementComponent>()?.let {
                parts += "element(anchors=${it.anchorMinX},${it.anchorMinY},${it.anchorMaxX},${it.anchorMaxY} pivot=${it.pivotX},${it.pivotY} " +
                    "pos=${it.x},${it.y} size=${it.width}x${it.height} layout=${it.layout} visible=${it.visible} " +
                    "interactable=${it.interactable} opacity=${it.opacity} z=${it.zOrder} rect=${it.rect.x},${it.rect.y},${it.rect.w},${it.rect.h})"
            }
            go.getComponent<UIImageComponent>()?.let {
                parts += "image(texture=${it.texturePath} tint=${it.tint} slices=${it.sliceLeft},${it.sliceTop},${it.sliceRight},${it.sliceBottom})"
            }
            go.getComponent<UITextComponent>()?.let {
                parts += "text(key=${it.key}${text(it.key)} args=${it.args} color=${it.color} size=${it.fontSize} align=${it.alignX},${it.alignY} quantity=${it.quantity})"
            }
            go.getComponent<UIButtonComponent>()?.let {
                parts += "button(label=${it.labelKey}${text(it.labelKey)} colors=${it.normalColor} ${it.hoverColor} ${it.pressedColor} " +
                    "${it.disabledColor} ${it.focusColor} ${it.labelColor} size=${it.fontSize} clickable=${it.onClick != null})"
            }
            go.getComponent<UISliderComponent>()?.let {
                parts += "slider(range=${it.min}..${it.max} value=${it.value} step=${it.step} track=${it.trackColor} fill=${it.fillColor} " +
                    "listens=${it.onValueChanged != null})"
            }
            add(parts.joinToString(" "))
            go.children.forEach { walk(it, "$path/${it.name}") }
        }
        walk(menu, menu.name)
    }

    fun find(root: GameObject, name: String): GameObject? {
        for (c in root.children) {
            if (c.name == name) return c
            find(c, name)?.let { return it }
        }
        return null
    }

    private fun text(name: String, key: String, size: Float, alignX: Float = 0.5f) = GameObject(name).apply {
        addComponent(UIElementComponent())
        addComponent(UITextComponent(key = key, fontSize = size, alignX = alignX))
    }

    /** The pause menu row of [option] showing [value]. */
    fun optionButton(option: GameOption, value: String): GameObject = button(OPTION_PREFIX + option.id, option.labelKey(value))

    private fun button(name: String, labelKey: String) = GameObject(name).apply {
        addComponent(UIElementComponent(height = 80f))
        addComponent(UIButtonComponent(labelKey = labelKey, fontSize = 44f))
    }
}

/**
 * Runs the [PauseMenu] in any playing scene, identically in the exported game and in editor Play.
 *
 * The menu object is added to the scene only while it plays (so it never ends up in the editor's pre-play snapshot)
 * and removed when Play stops. Cancel (Esc / gamepad B) that no game canvas handles opens it ([open] is wired to
 * [UiInputSystem.onUnhandledCancel]); cancel or Resume closes it. Opening calls [setFrozen] (true), which pauses the
 * simulation, animation and audio; closing unfreezes. Restart and Quit go through [defer] so the host can run them
 * after the frame, outside the system update (they may switch scenes or stop Play).
 *
 * While open, the menu also holds `ui` on the input context stack from [inputContexts] with [ContextBlocking.ALL],
 * so gameplay, character and script contexts read nothing, and keys held when it closes are not new presses.
 */
class PauseMenuSystem(
    private val setFrozen: (Boolean) -> Unit,
    val actions: PauseMenuActions = PauseMenuActions(),
    private val toggleLanguage: () -> Unit = {},
    private val volume: () -> Float = { 1f },
    private val setVolume: (Float) -> Unit = {},
    private val defer: (() -> Unit) -> Unit = { it() },
    /** Game options shown after Language; none by default. */
    private val options: GameOptions = GameOptions(),
    /** Where option choices are saved (null: kept for this session only). */
    private val settings: () -> GameSettingsStore? = { null },
    private val inputContexts: () -> InputContextStack? = { null },
) : System(priority = ExecutionPriority.LATE) {

    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore get() = listOf(UiLayoutSystem::class)
    override val runsWhilePaused get() = true

    val menu: GameObject = PauseMenu.create()
    private val canvas = menu.getComponent<UICanvasComponent>()!!
    private val slider = PauseMenu.find(menu, PauseMenu.VOLUME)!!.getComponent<UISliderComponent>()!!

    val isOpen: Boolean get() = canvas.visible

    init {
        canvas.onCancel = { close() }
        button(PauseMenu.RESUME).onClick = { close() }
        button(PauseMenu.RESTART).onClick = {
            close()
            defer { actions.restart() }
        }
        button(PauseMenu.QUIT).onClick = { defer { actions.quit() } }
        button(PauseMenu.LANGUAGE).onClick = { toggleLanguage() }
        slider.onValueChanged = { setVolume(it) }
    }

    private fun button(name: String) = PauseMenu.find(menu, name)!!.getComponent<UIButtonComponent>()!!

    private var modalInput: ContextHandle? = null

    private val chosen = HashMap<String, String>()
    private var builtOptions = -1
    private var builtHidden: Set<String>? = null

    /** The options whose rows the menu shows: all registered ones but those hidden in the settings (GUI-24). */
    fun shownOptions(): List<GameOption> = options.shown(hidden())

    private fun hidden(): Set<String> = settings()?.settings?.hiddenOptions.orEmpty()

    /** The current value of [option]: saved in the settings, else chosen this session, else its default. */
    fun valueOf(option: GameOption): String =
        option.valid(settings()?.settings?.options?.get(option.id) ?: chosen[option.id])

    /** Cycles [option] to its next value, saves it, applies it and relabels its row. */
    fun cycle(option: GameOption) {
        val value = option.next(valueOf(option))
        chosen[option.id] = value
        settings()?.update { it.copy(options = it.options + (option.id to value)) }
        option.apply(value)
        PauseMenu.find(menu, PauseMenu.OPTION_PREFIX + option.id)?.getComponent<UIButtonComponent>()?.labelKey = option.labelKey(value)
    }

    /**
     * The settings store changed (a project opened or closed, or the exported game attached `game.settings.json`):
     * applies the values saved there and relabels the rows. Without this, options applied at scene load before the
     * store was attached kept their defaults while the menu showed the saved values.
     */
    fun settingsChanged() {
        applyOptions()
        relabelOptions()
    }

    /**
     * Rebuilds the option rows when options were registered or hidden since, and applies every option's current
     * value. Returns true when it did.
     */
    private fun syncOptions(): Boolean {
        val hidden = hidden()
        if (builtOptions == options.revision && builtHidden == hidden) return false
        builtOptions = options.revision
        builtHidden = hidden
        val panel = PauseMenu.find(menu, PauseMenu.PANEL) ?: return false
        panel.children.filter { it.name.startsWith(PauseMenu.OPTION_PREFIX) }.forEach(panel::removeChild)
        val at = panel.children.indexOfFirst { it.name == PauseMenu.LANGUAGE } + 1
        val shown = options.shown(hidden)
        shown.forEachIndexed { i, option ->
            val row = PauseMenu.optionButton(option, valueOf(option))
            row.getComponent<UIButtonComponent>()!!.onClick = { cycle(option) }
            panel.addChild(row, at + i)
        }
        panel.getComponent<UIElementComponent>()?.height = PauseMenu.PANEL_HEIGHT + shown.size * PauseMenu.OPTION_ROW_HEIGHT
        applyOptions()
        return true
    }

    private fun applyOptions() = options.all.forEach { it.apply(valueOf(it)) }

    private fun relabelOptions() = options.all.forEach { option ->
        PauseMenu.find(menu, PauseMenu.OPTION_PREFIX + option.id)?.getComponent<UIButtonComponent>()?.labelKey = option.labelKey(valueOf(option))
    }

    override fun init(scene: Scene) {
        super.init(scene)
        // Each scene load (Play, Restart, game start) applies the saved option values, once.
        if (!syncOptions()) applyOptions()
        // SystemManager.loadScene clears the pause, so the menu must not stay open over the new scene.
        close()
        // Another scene (Restart reloads it): the menu moves there on the next playing frame.
        if (menu.parent != null && menu.parent !== scene) menu.parent?.removeChild(menu)
    }

    /** Opens the menu and freezes the game; ignored when the scene is not playing. */
    fun open() {
        if (isOpen || !scene.isRunning) return
        attach()
        syncOptions()
        relabelOptions()
        slider.value = volume().coerceIn(slider.min, slider.max)
        canvas.visible = true
        setFrozen(true)
        if (modalInput == null) {
            modalInput = inputContexts()?.push(InputContext.UI, MODAL_PRIORITY, ContextBlocking.ALL, owner = "pause-menu")
        }
    }

    fun close() {
        releaseInput()
        if (!isOpen) return
        canvas.visible = false
        setFrozen(false)
    }

    private fun releaseInput() {
        modalInput?.let { inputContexts()?.pop(it) }
        modalInput = null
    }

    fun toggle() = if (isOpen) close() else open()

    override fun update(dt: Float) {
        syncOptions()
        if (scene.isRunning) {
            attach()
        } else {
            // Play stopped (editor Stop, or the toolbar's pause): the menu goes away with it.
            close()
            if (menu.parent === scene) scene.removeChild(menu)
        }
    }

    private fun attach() {
        if (menu.parent !== scene) scene.addChild(menu)
    }

    override fun destroy() {
        releaseInput()
        menu.parent?.removeChild(menu)
        super.destroy()
    }
}
