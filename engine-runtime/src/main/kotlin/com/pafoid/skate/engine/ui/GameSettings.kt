package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.PlayerBindingStore
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import kotlinx.serialization.Serializable
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** The player's settings for the running game; separate from the editor's settings. */
@Serializable
data class GameSettings(
    /** Locale of runtime UI text (pause menu, HUD, game widgets). */
    val locale: String = DEFAULT_GAME_LOCALE,
    /** The export writes the project's choice here; a player may edit it (e.g. back to `OPENGL`). Null: the project's. */
    val graphicsBackend: GraphicsBackend? = null,
    /** Why [graphicsBackend] fell back to OpenGL, for the player and support; the choice itself is kept. */
    val graphicsNote: String? = null,
    /** Null uses the project's seed; the `-Dskate.seed` system property wins over it. See [resolveSeed]. */
    val randomSeed: Long? = null,
    /** Overall graphics quality preset (LOW/MEDIUM/HIGH/ULTRA): post-processing, LOD, terrain distance and debris. */
    val graphicsQuality: String? = null,
    /** Anti-aliasing samples of the 3D scene (2, 4 or 8; 0 and 1 are off). Null: the project's or the quality's. */
    val msaaSamples: Int? = null,
    /** LOW, MEDIUM or HIGH. */
    val shadowQuality: String? = null,
    val textureQuality: String? = null,
    /** Game-defined pause menu options ([GameOption]) by id, e.g. the control scheme. */
    val options: Map<String, String> = emptyMap(),
    /**
     * Chosen in the editor (Project Settings › Game), so the export takes it from the project, never from the
     * player's file. A hidden option still applies its saved value or default.
     */
    val hiddenOptions: Set<String> = emptySet(),
    /** Built-in pause menu rows ([PauseMenu.HIDEABLE_ENTRIES]) the project hides; taken from the project like [hiddenOptions]. */
    val hiddenEntries: Set<String> = emptySet(),
    /** Supported locales for the exported game; written from [Project.supportedLanguages]. */
    val supportedLanguages: List<String> = emptyList(),
    /**
     * The export writes the game language chosen in the editor here, else the project's start language. Blank starts
     * the game in the player's system language.
     */
    val startupLanguage: String = DEFAULT_GAME_LOCALE,
    /** True once [locale] was picked (pause menu Language, Project Settings): from then on it wins over [startupLanguage]. */
    val localeChosen: Boolean = false,
    /** The player's master volume (pause menu slider, 0..1); null until they move it, so the game's own level stays. */
    val masterVolume: Float? = null,
    /** The player's volumes of the buses under the master, 0 to 1 on top of the project's mix; absent ones are 1. */
    val busVolumes: Map<BusId, Float> = emptyMap(),
    /** The bindings the player changed, by action id; the project's bindings stay the defaults. */
    val bindings: Map<String, List<ActionBinding>> = emptyMap(),
) {
    /**
     * The player's own choice when they made one, else [startupLanguage], else the one of [supported] the player's
     * [system] speaks, else the first of [supported].
     */
    fun startLocale(supported: List<String>, system: Locale = Locale.getDefault(Locale.Category.DISPLAY)): String {
        val languages = supported.ifEmpty { listOf(DEFAULT_GAME_LOCALE) }
        return when {
            localeChosen && locale in languages -> locale
            startupLanguage in languages -> startupLanguage
            else -> languageFor(system, languages) ?: languages.first()
        }
    }

    /**
     * [editor] is the project's `game.settings.json`: options the player never set take the values chosen in editor
     * Play, so the exported pause menu starts as editor Play's does. A language nobody chose there is not one:
     * [fallbackStartup] applies.
     */
    fun withEditorChoices(editor: GameSettings, supported: List<String>, fallbackStartup: String): GameSettings = copy(
        startupLanguage = editor.locale.takeIf { editor.localeChosen && it in supported } ?: fallbackStartup,
        options = editor.options + options,
    ).withHiddenRowsOf(editor)

    /**
     * The pause menu rows [project] hides (its `game.settings.json`), for every host that plays the game without that
     * file as its own settings: the exported game, a headless run and a capture.
     */
    fun withHiddenRowsOf(project: GameSettings): GameSettings =
        copy(hiddenOptions = project.hiddenOptions, hiddenEntries = project.hiddenEntries)

    fun withOptionShown(id: String, shown: Boolean): GameSettings =
        copy(hiddenOptions = if (shown) hiddenOptions - id else hiddenOptions + id)
}

private fun languageFor(system: Locale, languages: List<String>): String? {
    val tags = languages.associateWith { Locale.forLanguageTag(it.replace('_', '-')) }
    return languages.firstOrNull { tags[it] == system }
        ?: languages.firstOrNull { tags[it]?.language == system.language }
}

const val DEFAULT_GAME_LOCALE = "en"
const val GAME_SETTINGS_FILE_NAME = "game.settings.json"

/** The settings file in [dir]: the project directory in the editor, the game.bin directory when exported. */
fun gameSettingsFileIn(dir: File): File = File(dir, GAME_SETTINGS_FILE_NAME)

/**
 * Loads and saves [GameSettings] as JSON in [file]. A missing file gives [defaults] (the JSON an export packed inside
 * the game jar), else the built-in defaults; nothing is written until [update].
 */
class GameSettingsStore(val file: File, private val logger: LoggerService, private val defaults: String? = null) :
    PlayerBindingStore {
    private val json = engineJson

    var settings: GameSettings = load()
        private set

    private var saved = settings

    /** While true, [update] changes [settings] only; setting it to false writes them if they differ from the file. */
    var savesHeld: Boolean = false
        set(value) {
            field = value
            if (!value && settings != saved) save()
        }

    private fun load(): GameSettings {
        if (!file.isFile) return defaults?.let { decode(it, "packed game settings") } ?: GameSettings()
        return decode(file.readText(), "game settings ${file.absolutePath}") ?: GameSettings()
    }

    private fun decode(text: String, what: String): GameSettings? =
        runCatching { json.decodeFromString(GameSettings.serializer(), text) }
            .onFailure { logger.logError("Could not read $what; using defaults", it, source = "game") }
            .getOrNull()

    override fun read(): Map<String, List<ActionBinding>> = settings.bindings

    override fun write(bindings: Map<String, List<ActionBinding>>) = update { it.copy(bindings = bindings) }

    fun update(change: (GameSettings) -> GameSettings) {
        settings = change(settings)
        if (!savesHeld) save()
    }

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(GameSettings.serializer(), settings))
            saved = settings
        }.onFailure { logger.logError("Could not save game settings ${file.absolutePath}", it, source = "game") }
    }
}

/**
 * Runtime UI text with the game's own locale. [strings] is a StringManager used only by runtime UI, so a
 * language switch from the game never touches the editor's strings; [store], when set, keeps the choice.
 */
class GameLocale(val strings: StringManager) {
    var store: GameSettingsStore? = null
        private set

    private val storeListeners = CopyOnWriteArrayList<(GameSettingsStore?) -> Unit>()

    /** So settings saved in the store take effect at once instead of only on the next scene load. */
    fun onStoreChanged(listener: (GameSettingsStore?) -> Unit) {
        storeListeners += listener
    }

    /** Uses [store]'s saved locale from now on (project opened in the editor, or the exported game started). */
    fun attach(store: GameSettingsStore) {
        this.store = store
        strings.setLocale(store.settings.locale)
        storeListeners.forEach { it(store) }
    }

    /** No project: forget the store (later changes are not saved anywhere) and go back to the default locale. */
    fun detach() {
        store = null
        strings.setLocale(DEFAULT_GAME_LOCALE)
        storeListeners.forEach { it(null) }
    }

    fun set(locale: String) {
        strings.setLocale(locale)
        store?.update { it.copy(locale = locale, localeChosen = true) }
    }

    fun toggle() = set(if (strings.locale == "fr") "en" else "fr")
}
