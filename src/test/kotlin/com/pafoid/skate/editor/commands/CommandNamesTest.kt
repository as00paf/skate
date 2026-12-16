package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.commands.objects.AssignMaterialCommand
import com.pafoid.skate.editor.commands.project.SaveMaterialFileCommand
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.RenderComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

private fun named(name: String): Command = mockk(relaxed = true) { every { getDisplayName() } returns name }

class CommandNamesTest {

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    private val editorKeys = StringTables.merged(File(Assets.Strings.EDITOR_STRINGS)).stringPropertyNames()

    private class SaveSceneCommand : Command by mockk(relaxed = true)
    private class UnkeyedTestCommand : Command by named("Move a → b")

    @Test
    fun KeyedCommand_ShowsTheTranslation() {
        assertEquals("Save Scene", CommandNames.displayName(SaveSceneCommand(), strings("en")))
        assertEquals("Enregistrer la scène", CommandNames.displayName(SaveSceneCommand(), strings("fr")))
    }

    @Test
    fun SaveMaterialFile_IsTranslated_WithTheFileAsTarget() {
        val command = SaveMaterialFileCommand(File("ShowcaseJade.skmat"), "") {}
        assertEquals("Edit Material", CommandNames.displayName(command, strings("en")))
        assertEquals("Modifier le matériau", CommandNames.displayName(command, strings("fr")))
        assertEquals("ShowcaseJade.skmat", CommandNames.targetName(command, strings("fr")))
    }

    @Test
    fun CommandWithoutKey_FallsBackToItsDisplayName() {
        assertEquals("Move a → b", CommandNames.displayName(UnkeyedTestCommand(), strings("fr")))
    }

    @Test
    fun EveryCommandWithAFixedName_HasAKey() {
        val classDecl = Regex("""(?m)^(?:(?:private|internal|open|data|abstract)\s+)*class\s+(\w+)""")
        val fixed = Regex("""override fun getDisplayName\(\): String = "[^"$]*"\s*$""", RegexOption.MULTILINE)
        val missing = File("src/main/kotlin/com/pafoid/skate/editor").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                val text = file.readText()
                fixed.findAll(text).mapNotNull { m -> classDecl.findAll(text.substring(0, m.range.first)).lastOrNull()?.groupValues?.get(1) }
            }
            .map { "command.$it" }
            .filter { it !in editorKeys }
            .toList()
        assertTrue(missing.isEmpty(), "Add these keys to src/main/resources/editor/strings/core.properties (+ _fr): $missing")
    }

    /** The one-value and write-file commands carry no English name of their own: their history line is the key. */
    @Test
    fun EverySetValueAndWriteFileCommand_HasAKey() {
        val bases = Regex(
            """\)\s*:\s*(SetValueCommand|ProjectSettingCommand|ProjectGraphicsCommand|AnimatorSettingCommand|GameObjectFlagCommand|""" +
                """WriteTextFileCommand|SaveImportSettingsCommand)\b""",
        )
        val classes = File("src/main/kotlin/com/pafoid/skate/editor").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { it.readText().split(Regex("""(?m)^(?=[A-Za-z@/])""")).asSequence() }
            .filter { it.startsWith("class ") && bases.containsMatchIn(it) && "KeyedCommand" !in it }
            .map { Regex("""^class\s+(\w+)""").find(it)!!.groupValues[1] }
            .toList()
        assertTrue(classes.size >= 40, "found only $classes")
        val fr = StringTables.merged(File(Assets.Strings.EDITOR_STRINGS), "fr").stringPropertyNames()
        val missing = classes.map { "command.$it" }.filter { it !in editorKeys || it !in fr }
        assertTrue(missing.isEmpty(), "Add these keys to src/main/resources/editor/strings/core.properties (+ _fr): $missing")
    }

    @Test
    fun KeyedCommand_EveryAssignMaterialKindIsTranslated() {
        val fr = strings("fr")
        AssignMaterialCommand.Kind.entries.forEach { kind ->
            val command = AssignMaterialCommand(
                RenderComponent(), null, null, kind,
            )
            assertTrue(command.displayNameKey in editorKeys, command.displayNameKey)
            assertTrue(CommandNames.displayName(command, fr) != kind.englishName || kind == AssignMaterialCommand.Kind.ASSIGN)
        }
    }

    @Test
    fun SearchActions_UseExistingKeys() {
        val src = File("src/main/kotlin/com/pafoid/skate/editor/search/providers/ActionSearchProvider.kt").readText()
        val used = Regex("""(?:displayNameKey|descriptionKey) = "([\w.]+)"""").findAll(src).map { it.groupValues[1] }.toList()
        assertTrue(used.size >= 30)
        assertEquals(emptyList<String>(), used.filterNot { it in editorKeys })
    }
}
