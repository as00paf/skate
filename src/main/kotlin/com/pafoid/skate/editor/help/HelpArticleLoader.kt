package com.pafoid.skate.editor.help

data class HelpArticle(
    val topic: String,
    val locale: String,
    val fallback: Boolean,
    val title: String?,
    val blocks: List<Block>,
)

class HelpArticleLoader(private val source: HelpArticleSource) {
    private val cache = HashMap<Pair<String, String>, HelpArticle?>()

    fun load(topic: String, locale: String): HelpArticle? {
        val language = languageOf(locale)
        return cache.getOrPut(language to topic) {
            read(topic, language, fallback = false) ?: if (language != FALLBACK) read(topic, FALLBACK, fallback = true) else null
        }
    }

    fun topics(locale: String): Set<String> {
        val language = languageOf(locale)
        return source.topics(FALLBACK) + if (language == FALLBACK) emptySet() else source.topics(language)
    }

    fun clear() = cache.clear()

    private fun read(topic: String, locale: String, fallback: Boolean): HelpArticle? {
        val text = source.read(locale, topic) ?: return null
        val blocks = HelpMarkdown.parse(text)
        return HelpArticle(topic, locale, fallback, HelpMarkdown.title(blocks), blocks)
    }

    companion object {
        const val FALLBACK = "en"

        fun languageOf(locale: String): String = locale.substringBefore('_').substringBefore('-').lowercase().ifBlank { FALLBACK }
    }
}
