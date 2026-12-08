package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** The player's settings for the running game; separate from the editor's settings. */
@Serializable
data class GameSettings(
    /** Locale of runtime UI text (pause menu, HUD, game widgets). */
    val locale: String = DEFAULT_GAME_LOCALE,
    /**
     * Backend the exported game starts with. The export writes the project's choice here; a player may edit
     * it (e.g. back to `OPENGL`). Null: use the project's. See [GraphicsBackend.resolve].
     */
    val graphicsBackend: GraphicsBackend? = null,
    /**
     * Written by the game when [graphicsBackend] could not start and it fell back to OpenGL: why, for the
     * player and support. Cleared when the chosen backend starts. Informational only; the choice itself is kept.
     */
    val graphicsNote: String? = null,
    /**
     * Random seed override: null uses the project's seed. A player or tester sets it to replay a run; the
     * `-Dskate.seed` system property wins over it. See [resolveSeed].
     */
    val randomSeed: Long? = null,
    /** Overall graphics quality preset (LOW/MEDIUM/HIGH/ULTRA). Applies to shadows, post-processing and textures. */
    val graphicsQuality: String? = null,
    /** MSAA sample count for the window (1/2/4/8, 0 = use window default). */
    val msaaSamples: Int? = null,
    /** Texture quality (LOW/MEDIUM/HIGH). */
    val textureQuality: String? = null,
    /** Game-defined pause menu options ([GameOption]) by id, e.g. the control scheme. */
    val options: Map<String, String> = emptyMap(),
    /**
     * Ids of the registered [GameOption]s the pause menu does not show (GUI-24). Chosen in the editor (Project Settings
     * › Game), so the export takes it from the project, never from the player's file. A hidden option still applies its
     * saved value or default.
     */
    val hiddenOptions: Set<String> = emptySet(),
    /** Supported locales for the exported game; written from [Project.supportedLanguages]. */
    val supportedLanguages: List<String> = emptyList(),
    /**
     * Startup locale for the exported game. The export writes the editor's game language here, so
     * the game starts in the language editor Play shows; see [startLocale].
     */
    val startupLanguage: String = DEFAULT_GAME_LOCALE,
    /** True once [locale] was picked (pause menu Language, Project Settings): from then on it wins over [startupLanguage]. */
    val localeChosen: Boolean = false,
) {
    /**
     * The locale the exported game starts in: the player's own choice when they made one, else
     * [startupLanguage], else the first of [supported] (English when none are listed).
     */
    fun startLocale(supported: List<String>): String {
        val languages = supported.ifEmpty { listOf(DEFAULT_GAME_LOCALE) }
        return when {
            localeChosen && locale in languages -> locale
            startupLanguage in languages -> startupLanguage
            else -> languages.first()
        }
    }

    /**
     * These settings (the export folder's, holding the player's choices) with the editor's game choices from
     * [editor] (the project's `game.settings.json`) as defaults: the game starts in the editor's game
     * language when it is one of [supported] (else [fallbackStartup]), and options the player never set take the
     * values chosen in editor Play. The exported pause menu then starts as editor Play's does.
     */
    fun withEditorChoices(editor: GameSettings, supported: List<String>, fallbackStartup: String): GameSettings = copy(
        startupLanguage = editor.locale.takeIf { it in supported } ?: fallbackStartup,
        options = editor.options + options,
        hiddenOptions = editor.hiddenOptions,
    )

    /** These settings with option [id] shown in the pause menu ([shown] true) or hidden. */
    fun withOptionShown(id: String, shown: Boolean): GameSettings =
        copy(hiddenOptions = if (shown) hiddenOptions - id else hiddenOptions + id)
}

const val DEFAULT_GAME_LOCALE = "en"
const val GAME_SETTINGS_FILE_NAME = "game.settings.json"

/** The settings file in [dir]: the project directory in the editor, the game.bin directory when exported. */
fun gameSettingsFileIn(dir: File): File = File(dir, GAME_SETTINGS_FILE_NAME)

/**
 * Loads and saves [GameSettings] as JSON in [file]. A missing file gives [defaults] (the JSON an export packed inside
 * the game jar, AST-43), else the built-in defaults; nothing is written until [update].
 */
class GameSettingsStore(val file: File, private val logger: LoggerService, private val defaults: String? = null) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    var settings: GameSettings = load()
        private set

    private fun load(): GameSettings {
        if (!file.isFile) return defaults?.let { decode(it, "packed game settings") } ?: GameSettings()
        return decode(file.readText(), "game settings ${file.absolutePath}") ?: GameSettings()
    }

    private fun decode(text: String, what: String): GameSettings? =
        runCatching { json.decodeFromString(GameSettings.serializer(), text) }
            .onFailure { logger.logError("Could not read $what; using defaults", it, source = "game") }
            .getOrNull()

    fun update(change: (GameSettings) -> GameSettings) {
        settings = change(settings)
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(GameSettings.serializer(), settings))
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

    /**
     * Calls [listener] each time [store] is attached or detached, so settings saved in it (e.g. the game options) take
     * effect at once instead of only on the next scene load.
     */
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

    /** The pause menu's Language button: English <-> French. */
    fun toggle() = set(if (strings.locale == "fr") "en" else "fr")
}
