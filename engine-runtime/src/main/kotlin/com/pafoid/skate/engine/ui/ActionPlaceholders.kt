package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.scheme

/**
 * Expands `{action:<id>}` in game UI text into the names of the action's current bindings for the active input scheme:
 * "Press {action:ui.pause}" reads "Press Esc" on keyboard and "Press Start" on a gamepad. Names come from the game
 * string tables ([BindingNames], `binding.*` keys) in the current locale; several bindings of the scheme are joined
 * with " / ". A stick is named with its direction, except on an action that reads the whole stick. An action
 * with no binding in the active scheme shows the gamepad move that does it ([ActionDefinition.gestureKey]) on a
 * gamepad, else its bindings of the other scheme; an action of one device ([ActionDefinition.device]) shows that one's;
 * an unknown action is left as written so a typo stays visible.
 * Placeholders joined by " / " name an input they share once: the two axes of a stick read "Left Stick".
 *
 * Results are cached per action and dropped when the action map, its [ActionMap.revision], the active scheme or the
 * locale changes, so a rebind or a device switch shows on the next frame.
 */
class ActionPlaceholders(
    private val actions: () -> ActionMap?,
    private val scheme: () -> InputScheme,
    /** Text of a key in the current locale, or null when the tables lack it. */
    private val lookup: (String) -> String?,
    private val locale: () -> String = { "" },
) {
    private val cache = HashMap<String, List<String>?>()
    private val gamepadKeys = HashMap<String, String>()
    private var cachedMap: ActionMap? = null
    private var cachedRevision = -1
    private var cachedScheme: InputScheme? = null
    private var cachedLocale: String? = null

    /**
     * The key to show for [key] on the device in use: on a gamepad `<key>.gamepad` where the table has it, for a text
     * that must say something else there.
     */
    fun keyFor(key: String): String {
        if (scheme() != InputScheme.GAMEPAD) return key
        if (gamepadKeys.size >= MAX_GAMEPAD_KEYS) gamepadKeys.clear()
        val variant = gamepadKeys.getOrPut(key) { key + GAMEPAD_SUFFIX }
        return if (lookup(variant) != null) variant else key
    }

    fun expand(text: String): String {
        if (!text.contains(PREFIX)) return text
        val map = actions() ?: return text
        invalidateIfChanged(map)
        return JOINED.replace(text) { joined ->
            PATTERN.findAll(joined.value).flatMap { m ->
                val id = m.groupValues[1]
                cache.getOrPut(id) { names(map, id) } ?: listOf(m.value)
            }.distinct().joinToString(SEPARATOR)
        }
    }

    private fun invalidateIfChanged(map: ActionMap) {
        val s = scheme()
        val l = locale()
        if (map !== cachedMap || map.revision != cachedRevision || s != cachedScheme || l != cachedLocale) {
            cache.clear()
            cachedMap = map; cachedRevision = map.revision; cachedScheme = s; cachedLocale = l
        }
    }

    private fun names(map: ActionMap, id: String): List<String>? {
        val definition = map.definition(id) ?: return null
        val all = map.bindings(id)
        val active = definition.device ?: scheme()
        val ofScheme = all.filter { it.scheme() == active }
        val noButton = ofScheme.isEmpty() && active == InputScheme.GAMEPAD
        val gesture = definition.gestureKey?.takeIf { noButton }?.let(lookup)
        val shown = ofScheme.ifEmpty { all }
        val directional = !map.isAnalog(id)
        val names = shown.map { BindingNames.of(it, directional).resolve(lookup) }.distinct()
        return gesture?.let(::listOf) ?: names
    }

    companion object {
        const val PREFIX = "{action:"
        const val SEPARATOR = " / "
        const val GAMEPAD_SUFFIX = ".gamepad"

        /** A script may set a text that changes every frame as its key, so the cached keys are bounded. */
        private const val MAX_GAMEPAD_KEYS = 256

        /**
         * The placeholder pattern. Every brace is escaped: Android's java.util.regex rejects a bare `}`
         * that the desktop JVM accepts as a literal.
         */
        const val PATTERN_SOURCE = """\{action:([A-Za-z0-9_.\-]+)\}"""
        private val PATTERN = Regex(PATTERN_SOURCE)
        private val JOINED = Regex("$PATTERN_SOURCE(?:$SEPARATOR$PATTERN_SOURCE)*")

        /** The placeholder for [actionId], for code that builds UI text. */
        fun placeholder(actionId: String): String = "$PREFIX$actionId}"
    }
}
