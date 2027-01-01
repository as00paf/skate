package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveVersionMismatchException
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.requireComponent

/** Above any gameplay, character or script context. */
private const val MODAL_PRIORITY = 1_000_000

class PauseMenuActions(
    /** Game: reload the scene as it was at launch. Editor: restart Play from the pre-play snapshot. */
    var restart: () -> Unit = {},
    /** Game: close the window. Editor: Stop. */
    var quit: () -> Unit = {},
    /** Saves the playing scene; null: no save game, Save is disabled. */
    var save: ((Scene) -> Unit)? = null,
    /** Loads the save into the playing scene; false when there is none. Null: Load is disabled. */
    var load: ((Scene) -> Boolean)? = null,
    /** False while the host has nowhere to save (no project open): Save and Load are disabled. */
    var savesAvailable: () -> Boolean = { true },
) {
    /** Save and Load use [slot] of the engine's shared `gameSaves` (the slots scripts' `ctx.saves` see) current at each click. */
    fun useSaves(slot: String = PauseMenu.SAVE_SLOT, saves: () -> GameSaves?) {
        save = { scene -> checkNotNull(saves()) { "No save game open" }.save(slot, scene) }
        load = { scene -> checkNotNull(saves()) { "No save game open" }.load(slot, scene) }
        savesAvailable = { saves() != null }
    }
}

object PauseMenu {
    const val NAME = "PauseMenu"
    const val RESUME = "Resume"
    const val RESTART = "Restart"
    const val LANGUAGE = "Language"
    const val QUIT = "Quit"
    const val SAVE_ROW = "SaveLoad"
    const val SAVE = "Save"
    const val LOAD = "Load"
    /** The pause menu's save slot (one quick save per game). */
    const val SAVE_SLOT = "quicksave"
    const val VOLUME = "Volume"
    const val VOLUME_LABEL = "VolumeLabel"

    /** The Fullscreen/Windowed row ([FullscreenOption]); present only where the host registers the option. */
    const val DISPLAY = "Display"

    /** Opens the Replay screen; present only in a scene that records a replay ([PauseMenuReplay.isAvailable]). */
    const val REPLAY = "Replay"

    /** The Camera row with its page; present only in a scene that shows an option of [CAMERA_GROUP]. */
    const val CAMERA = "Camera"

    /** The [GameOption.group] of the camera and look settings. */
    const val CAMERA_GROUP = "camera"

    /** The built-in rows a project may hide ([GameSettings.hiddenEntries]); Resume and Quit always show. */
    val HIDEABLE_ENTRIES = listOf(REPLAY, RESTART, SAVE_ROW, LANGUAGE, DISPLAY, VOLUME, CAMERA)

    /** The rows about the running level, left out of the options page ([PauseMenuSystem.openOptions]). */
    val LEVEL_ENTRIES = setOf(REPLAY, RESTART, SAVE_ROW, QUIT)

    /** Built-in entries that are engine [GameOption]s rather than authored rows: hiding the entry hides the option. */
    val ENTRY_OPTIONS: Map<String, String> = mapOf(DISPLAY to FullscreenOption.OPTION_ID)

    /** Built-in entries that are the page of a [GameOption.group]: hiding the entry hides every option of the group. */
    val ENTRY_GROUPS: Map<String, String> = mapOf(CAMERA to CAMERA_GROUP)

    /**
     * The ids of [options] left out of the menu: [hiddenOptions] plus the options of [hiddenEntries]
     * ([ENTRY_OPTIONS], [ENTRY_GROUPS]).
     */
    fun hiddenOptionIds(
        options: List<GameOption>,
        hiddenOptions: Set<String>,
        hiddenEntries: Set<String>,
    ): Set<String> {
        val groups = hiddenEntries.mapNotNull(ENTRY_GROUPS::get)
        val grouped = if (groups.isEmpty()) emptyList() else options.filter { it.group in groups }.map { it.id }
        return hiddenOptions + hiddenEntries.mapNotNull(ENTRY_OPTIONS::get) + grouped
    }

    /** Name prefix of the rows of game options ([GameOption]), placed after Language. */
    const val OPTION_PREFIX = "Option:"

    /** Name prefix of the row that opens the page of a [GameOption.group]. */
    const val GROUP_PREFIX = "Group:"

    /** String key prefix of a group's name: its row on the main page and the title of its page. */
    const val GROUP_LABEL_PREFIX = "pause.group."

    /** The row that leaves a group's page. */
    const val BACK = "Back"

    /** The row of a group's page that puts its options back to their defaults. */
    const val RESET = "Reset"
    const val TITLE = "Title"
    internal const val TITLE_KEY = "pause.title"
    internal const val OPTIONS_TITLE_KEY = "pause.options"
    internal const val RESUME_KEY = "pause.resume"
    internal const val BACK_KEY = "pause.back"
    const val DIM = "Dim"
    const val PANEL = "Panel"
    /** Panel height without game options, and what each option row adds (button height + spacing). */
    const val PANEL_HEIGHT = 760f
    const val OPTION_ROW_HEIGHT = 96f
    const val SPACING = 16f

    /** The height [panel]'s vertical layout needs for its rows: paddings, row heights and the spacing between them. */
    fun contentHeight(panel: GameObject): Float {
        val g = panel.getComponent<UIElementComponent>()?.layout ?: return 0f
        val heights = panel.children.mapNotNull { it.getComponent<UIElementComponent>()?.height }
        return g.paddingTop + g.paddingBottom + heights.sum() + g.spacing * (heights.size - 1).coerceAtLeast(0)
    }

    /** The hideable entry [row] belongs to: the volume label goes with the slider. */
    fun entryOf(row: String): String = if (row == VOLUME_LABEL) VOLUME else row

    fun create(): GameObject = UiModal.panel(NAME, 100, PANEL, UiModalStyle(640f, PANEL_HEIGHT, 32f, 32f, SPACING)) {
        addChild(text(TITLE, TITLE_KEY, 64f).also { it.requireComponent<UIElementComponent>().height = 90f })
        addChild(button(RESUME, RESUME_KEY))
        addChild(button(RESTART, "pause.restart"))
        addChild(GameObject(SAVE_ROW).apply {
            addComponent(UIElementComponent(height = 80f, layout = UiLayoutGroup(UiLayoutKind.HORIZONTAL, spacing = 16f, fillCross = true)))
            addChild(button(SAVE, "pause.save").also { it.requireComponent<UIElementComponent>().width = 280f })
            addChild(button(LOAD, "pause.load").also { it.requireComponent<UIElementComponent>().width = 280f })
        })
        addChild(button(LANGUAGE, "pause.language"))
        addChild(button(QUIT, "pause.quit"))
        addChild(text(VOLUME_LABEL, "pause.volume", 36f, alignX = 0f).also {
            it.requireComponent<UIElementComponent>().height = 48f
        })
        addChild(GameObject(VOLUME).apply {
            addComponent(UIElementComponent(height = 40f))
            addComponent(UISliderComponent(0f, 1f, 1f, 0.05f))
        })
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

    fun optionButton(option: GameOption, value: String): GameObject = button(OPTION_PREFIX + option.id, option.labelKey(value))

    fun groupButton(group: String): GameObject = button(GROUP_PREFIX + group, GROUP_LABEL_PREFIX + group)

    /** A row that ends a group's page: [RESET] or [BACK]. */
    fun pageButton(name: String): GameObject = button(name, if (name == RESET) "pause.reset" else BACK_KEY)

    internal fun button(name: String, labelKey: String) = GameObject(name).apply {
        addComponent(UIElementComponent(height = 80f))
        addComponent(UIButtonComponent(labelKey = labelKey, fontSize = 44f))
    }
}

/**
 * Runs the scene's [PauseMenu] (the object with a [PauseMenuComponent]) identically in the exported game and in
 * editor Play; a scene without one has no pause menu and [open] does nothing. Restart and Quit go through [defer]
 * because they may switch scenes or stop Play, which must happen outside the system update. While open, the menu
 * holds `ui` with [ContextBlocking.ALL], so gameplay, character and script contexts read nothing and keys held when
 * it closes are not new presses.
 *
 * A script shows the same menu as an options page by making its canvas visible ([openOptions]); hiding the canvas
 * closes either.
 */
class PauseMenuSystem(
    private val setFrozen: (Boolean) -> Unit,
    val actions: PauseMenuActions = PauseMenuActions(),
    private val toggleLanguage: () -> Unit = {},
    private val volume: () -> Float = { 1f },
    private val setVolume: (Float) -> Unit = {},
    private val defer: (() -> Unit) -> Unit = { it() },
    private val options: GameOptions = GameOptions(),
    /** Where option choices are saved (null: kept for this session only). */
    private val settings: () -> GameSettingsStore? = { null },
    private val inputContexts: () -> InputContextStack? = { null },
) : System() {
    /** The engine puts its own here, shared with the scripts' `ctx.game`. */
    var player = PlayerSettings(options, settings, volume, setVolume)

    override val runsInEditMode: Boolean get() = true

    override val phase = SystemPhase.LATE_UPDATE
    override val runsBefore get() = listOf(UiLayoutSystem::class)
    override val runsWhilePaused get() = true

    private val markers = query(PauseMenuComponent::class)
    private val binding = UiScreenBinding(markers, PauseMenu::create)

    /** The rows as the game authored them; the hidden ones are out of the tree while bound. */
    private class Rows(private val root: GameObject) {
        val panel = PauseMenu.find(root, PauseMenu.PANEL)
        val base = panel?.children?.toList().orEmpty()
        val height = panel?.getComponent<UIElementComponent>()?.height ?: PauseMenu.PANEL_HEIGHT
        val labels: Map<String, String> = listOf(PauseMenu.RESUME, PauseMenu.SAVE, PauseMenu.LOAD)
            .mapNotNull { name -> button(name)?.let { name to it.labelKey } }.toMap()
        val look = PauseMenuLook(root)

        private fun button(name: String) = PauseMenu.find(root, name)?.getComponent<UIButtonComponent>()

        /** The tree as authored, so binding it again does not take option rows for the game's own. */
        fun restore() {
            panel?.let { target ->
                target.children.toList().forEach(target::removeChild)
                base.forEach(target::addChild)
            }
            labels.forEach { (name, key) -> button(name)?.labelKey = key }
            look.restore(height)
        }
    }

    private var rows: Rows? = null

    /** What the Replay row opens; null: no such row. */
    var replay: PauseMenuReplay? = null
    private var replayAvailable = false

    /** The scene's menu while bound; null when the scene has none. */
    val menu: GameObject? get() = binding.root

    val isOpen: Boolean get() = binding.canvas?.visible == true

    private enum class Mode { PAUSE, OPTIONS }

    /** What the menu was opened as; null while closed. */
    private var mode: Mode? = null

    /** Whether the rows are those of the options page; kept when it closes, so nothing is rebuilt until it reopens. */
    private var asOptions = false

    /** True while the menu keeps the game frozen; the options page does not. */
    val freezesGame: Boolean get() = mode == Mode.PAUSE

    private fun bind(next: GameObject?) {
        close()
        rows?.restore()
        rows = null
        built = null
        asOptions = false
        binding.bind(next)
    }

    private fun follow() {
        val next = binding.next(scene.isRunning)
        if (next === binding.root) return
        bind(next)
        rows = next?.let(::Rows)
        next?.let(::wire)
    }

    private fun wire(root: GameObject) {
        root.getComponent<UICanvasComponent>()?.apply {
            visible = false
            onCancel = { if (page != null) openPage(null) else close() }
        }
        button(PauseMenu.RESUME)?.onClick = { close() }
        button(PauseMenu.RESTART)?.onClick = {
            close()
            defer { actions.restart() }
        }
        button(PauseMenu.QUIT)?.onClick = { defer { actions.quit() } }
        button(PauseMenu.LANGUAGE)?.onClick = { toggleLanguage() }
        button(PauseMenu.SAVE)?.onClick = { save() }
        button(PauseMenu.LOAD)?.onClick = { load() }
        slider()?.onValueChanged = { player.masterVolume = it }
    }

    private fun button(name: String) = row(name)?.getComponent<UIButtonComponent>()

    private fun slider() = row(PauseMenu.VOLUME)?.getComponent<UISliderComponent>()

    /** Also finds the rows a project hides, which are out of the tree. A row the game deleted is null. */
    private fun row(name: String): GameObject? {
        val root = binding.root ?: return null
        return PauseMenu.find(root, name)
            ?: rows?.base?.firstNotNullOfOrNull { if (it.name == name) it else PauseMenu.find(it, name) }
    }

    private var modalInput: ContextHandle? = null

    /** The button then reads "Saved" (or why it failed) until the menu reopens. */
    fun save(): Boolean {
        val hook = actions.save?.takeIf { actions.savesAvailable() } ?: return false
        val ok = runCatching { hook(scene) }.isSuccess
        button(PauseMenu.SAVE)?.labelKey = if (ok) "pause.saved" else "pause.save_failed"
        return ok
    }

    /** Resumes the game when loaded; otherwise the menu stays open and the button says why. */
    fun load(): Boolean {
        val hook = actions.load?.takeIf { actions.savesAvailable() } ?: return false
        val key = try {
            if (hook(scene)) null else "pause.load_empty"
        } catch (e: SaveVersionMismatchException) {
            "pause.load_version"
        } catch (e: Exception) {
            "pause.load_failed"
        }
        if (key == null) close() else button(PauseMenu.LOAD)?.labelKey = key
        return key == null
    }

    private fun syncSaveRow() {
        button(PauseMenu.SAVE)?.labelKey = rows?.labels?.get(PauseMenu.SAVE) ?: "pause.save"
        button(PauseMenu.LOAD)?.labelKey = rows?.labels?.get(PauseMenu.LOAD) ?: "pause.load"
        val available = actions.savesAvailable()
        row(PauseMenu.SAVE)?.getComponent<UIElementComponent>()?.interactable = available && actions.save != null
        row(PauseMenu.LOAD)?.getComponent<UIElementComponent>()?.interactable = available && actions.load != null
    }

    /** What the option rows were last built from; rows are rebuilt when it changes. */
    private data class BuiltRows(
        val revision: Int,
        val hidden: Set<String>,
        val hiddenEntries: Set<String>,
        val shown: List<String>,
        val page: String?,
        val replay: Boolean,
        val asOptions: Boolean,
    )

    private var built: BuiltRows? = null

    /** The [GameOption.group] whose page the panel shows; null: the main page. */
    var page: String? = null
        private set

    /** Ids of the options [GameOption.shownIn] the scene at the last scan (scene load, menu open, a registration). */
    private var shownInScene: Set<String> = emptySet()
    private var scannedOptions = -1

    private fun hidden(): Set<String> =
        PauseMenu.hiddenOptionIds(options.all, settings()?.settings?.hiddenOptions.orEmpty(), hiddenEntries())

    private fun hiddenEntries(): Set<String> =
        settings()?.settings?.hiddenEntries.orEmpty() + if (asOptions) PauseMenu.LEVEL_ENTRIES else emptySet()

    fun valueOf(option: GameOption): String = player.valueOf(option)

    fun cycle(option: GameOption) = choose(mapOf(option to option.next(valueOf(option))))

    /** Takes the value before the current one for a negative [direction], else the next one. */
    fun step(option: GameOption, direction: Int) {
        val current = valueOf(option)
        choose(mapOf(option to if (direction < 0) option.previous(current) else option.next(current)))
    }

    /** Puts every shown option of [group] back to its default. */
    fun resetGroup(group: String) = choose(shownRows().filter { it.group == group }.associateWith { it.default })

    private fun choose(values: Map<GameOption, String>) {
        player.choose(values)
        values.forEach { (option, value) -> optionButton(option)?.labelKey = option.labelKey(value) }
    }

    private fun optionButton(option: GameOption) =
        menu?.let { PauseMenu.find(it, PauseMenu.OPTION_PREFIX + option.id) }?.getComponent<UIButtonComponent>()

    /**
     * Options applied at scene load before the store was attached would otherwise keep their defaults while the
     * menu shows the saved values.
     */
    fun settingsChanged() {
        applyOptions()
        relabelOptions()
        player.applySavedVolumes()
    }

    /**
     * Returns true when the rows were rebuilt. [scan] asks every option whether the scene shows it (its content may
     * have changed, e.g. a skater added); the per-frame call reuses the last answer, so it never walks the scene.
     */
    private fun syncOptions(scan: Boolean = false): Boolean {
        val hidden = hidden()
        val hiddenEntries = hiddenEntries()
        if (scan || scannedOptions != options.revision) {
            shownInScene = options.shown(emptySet(), scene).mapTo(HashSet()) { it.id }
            scannedOptions = options.revision
            replayAvailable = replay?.isAvailable == true
        }
        val shown = options.shown(hidden).filter { it.id in shownInScene }
        if (page != null && shown.none { it.group == page }) page = null
        val ids = shown.map { it.id }
        val next = BuiltRows(options.revision, hidden, hiddenEntries, ids, page, replayAvailable, asOptions)
        val authored = rows?.takeIf { it.panel != null && next != built }
        authored?.let {
            built = next
            rebuildRows(it, shown, hiddenEntries)
        }
        return authored != null
    }

    /**
     * Shows the page of [group] (its options, Reset and Back) in the panel, or the main page with null; the focus goes
     * to the page's first option, or back to the group's row.
     */
    fun openPage(group: String?) {
        val from = page
        page = group
        syncOptions()
        val focus = if (group != null) {
            shownRows().firstOrNull { it.group == group }?.let { PauseMenu.OPTION_PREFIX + it.id }
        } else {
            from?.let { PauseMenu.GROUP_PREFIX + it }
        }
        val row = focus?.let { name -> menu?.let { PauseMenu.find(it, name) } }
        row?.getComponent<UIElementComponent>()?.requestFocus()
    }

    private fun GameObject.whenClicked(action: () -> Unit) {
        requireNotNull(getComponent<UIButtonComponent>()) { "$name is not a button" }.onClick = action
    }

    private fun shownRows(): List<GameOption> = options.shown(hidden()).filter { it.id in shownInScene }

    private fun optionRow(option: GameOption) = PauseMenu.optionButton(option, valueOf(option)).also {
        it.whenClicked { cycle(option) }
        it.getComponent<UIButtonComponent>()?.onStep = { direction -> step(option, direction) }
    }

    /** A group's page: the title row with the group's name, the group's options, Reset and Back. */
    private fun rebuildPage(authored: Rows, panel: GameObject, group: String, options: List<GameOption>) {
        authored.base.firstOrNull { it.name == PauseMenu.TITLE }?.let(panel::addChild)
        options.forEach { panel.addChild(optionRow(it)) }
        val reset = PauseMenu.pageButton(PauseMenu.RESET)
        reset.whenClicked { resetGroup(group) }
        panel.addChild(reset)
        val back = PauseMenu.pageButton(PauseMenu.BACK)
        back.whenClicked { openPage(null) }
        panel.addChild(back)
        authored.look.showPage(group, PauseMenu.contentHeight(panel))
        applyOptions()
    }

    private fun rebuildRows(authored: Rows, all: List<GameOption>, hiddenEntries: Set<String>) {
        val panel = authored.panel ?: return
        panel.children.toList().forEach(panel::removeChild)
        page?.let { group -> return rebuildPage(authored, panel, group, all.filter { it.group == group }) }
        val shown = all.filter { it.group == null }
        val groups = all.mapNotNull { it.group }.distinct()
        var height = authored.height + (shown.size + groups.size) * PauseMenu.OPTION_ROW_HEIGHT
        val optionRows = {
            shown.forEach { panel.addChild(optionRow(it)) }
            groups.forEach { group ->
                val row = PauseMenu.groupButton(group)
                row.whenClicked { openPage(group) }
                panel.addChild(row)
            }
        }
        authored.base.forEach { row ->
            if (PauseMenu.entryOf(row.name) in hiddenEntries) {
                height -= (row.getComponent<UIElementComponent>()?.height ?: 0f) + PauseMenu.SPACING
            } else {
                panel.addChild(row)
            }
            if (row.name == PauseMenu.LANGUAGE) optionRows()
            if (row.name == PauseMenu.RESUME) height += addReplayRow(panel, hiddenEntries)
        }
        if (authored.base.none { it.name == PauseMenu.LANGUAGE }) optionRows()
        authored.look.showMain(maxOf(height, PauseMenu.contentHeight(panel)), asOptions)
        labelResume()
        applyOptions()
    }

    /** The options page goes back rather than resumes; a label the game wrote stays. */
    private fun labelResume() {
        if (rows?.labels?.get(PauseMenu.RESUME) != PauseMenu.RESUME_KEY) return
        button(PauseMenu.RESUME)?.labelKey = if (asOptions) PauseMenu.BACK_KEY else PauseMenu.RESUME_KEY
    }

    private fun addReplayRow(panel: GameObject, hiddenEntries: Set<String>): Float {
        if (!replayAvailable || PauseMenu.REPLAY in hiddenEntries) return 0f
        panel.addChild(PauseMenu.button(PauseMenu.REPLAY, "pause.replay").also { it.whenClicked { replay?.open() } })
        return PauseMenu.OPTION_ROW_HEIGHT
    }

    private fun applyOptions() = options.all.forEach { it.apply(valueOf(it)) }

    private fun relabelOptions() = options.all.forEach { option ->
        optionButton(option)?.labelKey = option.labelKey(valueOf(option))
    }

    override fun init(scene: Scene) {
        bind(null)
        super.init(scene)
        follow()
        if (!syncOptions(scan = true)) applyOptions()
        player.applySavedVolumes()
    }

    fun open() = show(Mode.PAUSE)

    /** [open] for a request to pause: a scene whose menu is only an options page keeps it closed. */
    fun openOnPause() {
        val marker = markers.entities.firstOrNull()?.getComponent<PauseMenuComponent>()
        if (marker?.opensOnPause == true) open()
    }

    /**
     * Shows the menu as an options page, for a title screen or a game's own pause screen: without the rows about the
     * running level ([PauseMenu.LEVEL_ENTRIES]), with Back in place of Resume, and without freezing the game. Every
     * row shows its current value each time. A script does the same by making the menu's canvas visible.
     */
    fun openOptions() = show(Mode.OPTIONS)

    private fun show(next: Mode) {
        if (mode != null || replay?.isOpen == true || !scene.isRunning) return
        follow()
        val canvas = binding.canvas ?: return
        asOptions = next == Mode.OPTIONS
        syncOptions(scan = true)
        relabelOptions()
        syncSaveRow()
        slider()?.let { it.value = player.masterVolume.coerceIn(it.min, it.max) }
        canvas.visible = true
        mode = next
        if (freezesGame) setFrozen(true)
        if (modalInput == null) {
            modalInput = inputContexts()?.push(InputContext.UI, MODAL_PRIORITY, ContextBlocking.ALL, owner = "pause-menu")
        }
    }

    fun close() {
        releaseInput()
        page = null
        val wasFreezing = freezesGame
        mode = null
        binding.canvas?.visible = false
        if (wasFreezing) setFrozen(false)
    }

    /** Takes up a canvas a script showed or hid since the last frame. */
    private fun followVisibility() {
        if (isOpen == (mode != null)) return
        if (isOpen) openOptions()
        if (mode == null || !isOpen) close()
    }

    private fun releaseInput() {
        modalInput?.let { inputContexts()?.pop(it) }
        modalInput = null
    }

    override fun update(dt: Float) {
        if (!scene.isRunning) close()
        follow()
        followVisibility()
        syncOptions()
        if (isOpen) relabelOptions()
    }

    override fun destroy() {
        bind(null)
        super.destroy()
    }
}
