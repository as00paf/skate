package com.pafoid.skate.editor.help

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

data class HelpTopic(val id: String, val title: String)

/**
 * The Help window's topic list: the general topics first (Getting started, Keyboard shortcuts), then every other topic
 * by title in the current language.
 */
object HelpTopics {
    const val GETTING_STARTED = "getting_started"
    const val SHORTCUTS = "shortcuts"

    val GENERAL = listOf(GETTING_STARTED, SHORTCUTS)

    /** Engine feature guides (no window opens them): listed by title among the window topics, not pinned first. */
    const val SKATING = "skating"

    /** Opened by the IkSetup and Ragdoll setup cards' docs links. */
    const val IK_SETUP = "ik_setup"
    const val RAGDOLL = "ragdoll"
    const val CLOTH = "cloth"
    val FEATURES = listOf(SKATING, IK_SETUP, RAGDOLL, CLOTH)

    fun list(
        loader: HelpArticleLoader,
        locale: String,
        fallbackTitle: (String) -> String? = { null },
    ): List<HelpTopic> {
        val topics = loader.topics(locale).map { id ->
            HelpTopic(id, loader.load(id, locale)?.title ?: fallbackTitle(id) ?: id)
        }
        return order(topics, locale)
    }

    fun order(topics: List<HelpTopic>, locale: String): List<HelpTopic> {
        val collator = Collator.getInstance(Locale.forLanguageTag(HelpArticleLoader.languageOf(locale))).apply { strength = Collator.PRIMARY }
        val (general, rest) = topics.partition { it.id in GENERAL }
        return general.sortedBy { GENERAL.indexOf(it.id) } + rest.sortedWith { a, b -> collator.compare(a.title, b.title) }
    }

    fun filter(topics: List<HelpTopic>, query: String): List<HelpTopic> {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return topics
        return topics.filter { topic ->
            val hay = normalize(topic.title) + " " + topic.id.replace('_', ' ')
            words.all { it in hay }
        }
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
}

class HelpNavigation {
    var current: String? = null
        private set
    private val back = ArrayDeque<String?>()
    private val forward = ArrayDeque<String?>()

    val canGoBack: Boolean get() = back.isNotEmpty()
    val canGoForward: Boolean get() = forward.isNotEmpty()

    fun open(topic: String?) {
        if (topic == current) return
        back.addLast(current)
        if (back.size > MAX_HISTORY) back.removeFirst()
        forward.clear()
        current = topic
    }

    fun back() {
        if (!canGoBack) return
        forward.addLast(current)
        current = back.removeLast()
    }

    fun forward() {
        if (!canGoForward) return
        back.addLast(current)
        current = forward.removeLast()
    }

    private companion object {
        const val MAX_HISTORY = 100
    }
}

/**
 * Routes "show help" from anywhere in the editor to the Help window: a window's `?`, its tab menu's Help, the Help
 * menu.
 */
object HelpRouter {
    var open: (topic: String?) -> Unit = {}

    /** Draws a topic's article inline in the current ImGui window (modals, which hide every other window). */
    var renderInline: (topic: String) -> Unit = {}
}
