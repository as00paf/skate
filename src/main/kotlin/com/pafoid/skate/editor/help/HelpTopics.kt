package com.pafoid.skate.editor.help

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

data class HelpTopic(val id: String, val title: String)

object HelpTopics {
    const val GETTING_STARTED = "getting_started"
    const val SHORTCUTS = "shortcuts"

    val GENERAL = listOf(GETTING_STARTED, SHORTCUTS)

    const val SKATING = "skating"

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

object HelpRouter {
    var open: (topic: String?) -> Unit = {}

    var renderInline: (topic: String) -> Unit = {}
}
