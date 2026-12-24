package com.pafoid.skate.architecture

import com.pafoid.skate.editor.help.HelpArticleSource
import com.pafoid.skate.editor.help.HelpMarkdown
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readBytes

class HelpArticleCoverageTest {

    private val root: Path = Paths.get(System.getProperty("user.dir")).toAbsolutePath()
    private val helpDir: Path = root.resolve(HELP_DIR)

    private val articles: Map<String, Map<String, Path>> by lazy {
        LOCALES.associateWith { locale ->
            val dir = helpDir.resolve(locale)
            if (!Files.isDirectory(dir)) emptyMap()
            else Files.list(dir).use { s ->
                s.filter { it.isRegularFile() && it.name.endsWith(".md") }.toList()
            }.associateBy { it.name.removeSuffix(".md") }
        }
    }

    @Test
    fun Locales_HaveTheSameTopics() {
        val en = articles.getValue("en").keys
        val diff = LOCALES.drop(1).associateWith { (en - articles.getValue(it).keys) + (articles.getValue(it).keys - en) }
            .filterValues { it.isNotEmpty() }
        assertTrue(diff.isEmpty(), "Topics present in only one locale: $diff")
    }

    @Test
    fun EveryArticle_ParsesAndLinksResolve() {
        val failures = articles.flatMap { (locale, byTopic) ->
            byTopic.flatMap { (topic, path) -> articleProblems(path.readBytes(), byTopic.keys).map { "$locale/$topic.md: $it" } }
        }
        assertTrue(failures.isEmpty(), "Malformed help articles:\n" + failures.joinToString("\n"))
    }

    companion object {
        const val HELP_DIR = "src/main/resources/editor/help"

        val LOCALES = listOf("en", "fr")

        fun articleProblems(bytes: ByteArray, topics: Set<String>): List<String> {
            val text = HelpArticleSource.decode(bytes) ?: return listOf("not valid UTF-8")
            return HelpMarkdown.problems(text, topics)
        }
    }
}
