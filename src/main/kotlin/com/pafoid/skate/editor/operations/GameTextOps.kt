package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.SetGameTextCommand
import com.pafoid.skate.editor.project.PropertiesText
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.ui.ProjectStrings
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object GameTextOps {
    private const val LANGUAGE_CODE_LENGTH = 2

    data class SetArgs(val key: String, val text: String, val language: String? = null)

    fun shownLanguage(session: EditorSession, key: String): String? {
        val strings = session.engine.gameStrings
        return StringTables.languageOf(strings.locale).takeIf { strings.hasString(key) && table(session, it).isFile }
    }

    private fun table(session: EditorSession, language: String?): File {
        val default = ProjectStrings.file(session.project.getProjectDirectory())
        return if (language == null) default else StringTables.localized(default, language)
    }

    private fun load(session: EditorSession) =
        ProjectStrings.load(session.engine.gameStrings, session.project.getProjectDirectory())

    val list = object : Operation<Boolean>(
        "text.list",
        "The text keys that the game's currencies, shops, quests, skills, achievements and weapons use, each with " +
            "its text in the game's current language; the player sees !!key!! for a key marked missing",
        OpKind.QUERY,
        listOf(OpParam("missing", OpParamType.BOOL, required = false, doc = "Only the keys without a text")),
    ) {
        override fun parse(args: OpArgs) = args.bool("missing", false)

        override fun run(session: EditorSession, args: Boolean): OpResult {
            load(session)
            val strings = session.engine.gameStrings
            val byKey = GameTextKeys.of(session).groupBy({ it.key }, { it.owner })
            return OpResult.Ok(buildJsonObject {
                put("language", strings.locale)
                putJsonArray("texts") {
                    byKey.filterKeys { !args || !strings.hasString(it) }.forEach { (key, owners) ->
                        val written = strings.hasString(key)
                        add(buildJsonObject {
                            put("key", key)
                            if (written) put("text", strings.getString(key)) else put("missing", true)
                            putJsonArray("usedBy") { owners.distinct().forEach { add(JsonPrimitive(it)) } }
                        })
                    }
                }
            })
        }
    }

    val set = object : Operation<SetArgs>(
        "text.set",
        "Writes the text of a key in Assets/strings.properties, or in strings_<language>.properties; one undo step",
        OpKind.EDIT,
        listOf(
            OpParam("key", OpParamType.STRING, required = true, doc = "Text key, such as currency.coins"),
            OpParam(
                "text", OpParamType.STRING, required = true,
                doc = "The text the player sees; empty removes the project's text of this key",
            ),
            OpParam(
                "language", OpParamType.STRING, required = false,
                doc = "Two-letter code of a translation, such as fr; default: the game's default text",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) =
            SetArgs(args.string("key").trim(), args.string("text"), args.optString("language"))

        override fun run(session: EditorSession, args: SetArgs): OpResult {
            if (args.key.isBlank()) throw OpFailure("'key' must not be empty")
            args.language?.let { checkTranslation(session, args.key, it) }
            val table = table(session, args.language)
            val before = if (table.isFile) PropertiesText.read(table.readText())[args.key] else null
            val after = args.text.ifEmpty { null }
            if (before == after) return edited(false)
            return session.edit(SetGameTextCommand(table, args.key, after) { load(session) })
        }
    }

    private fun checkTranslation(session: EditorSession, key: String, language: String) {
        val twoLetters = language.length == LANGUAGE_CODE_LENGTH && language == language.lowercase()
        if (!twoLetters || !LanguageCodes.isValid(language)) {
            throw OpFailure("'language': '$language' is not a two-letter language code, such as fr")
        }
        if (!session.engine.gameStrings.hasString(key) || !table(session, language = null).isFile) {
            throw OpFailure("'$key' has no default text yet: set it without 'language' first")
        }
    }

    val all: List<Operation<*>> = listOf(list, set)
}
