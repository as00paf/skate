package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GameTextOpsTest {
    private val dir = createTempDirectory("skate-game-text").toFile()
    private val project: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("Text", dir, settings, prefabs).getOrThrow().projectPath).parentFile
    }
    private val table = ProjectStrings.file(project)
    private val session by lazy { headlessEditorSession(project, console = { _, _ -> }) }
    private val texts get() = session.engine.gameStrings

    @AfterEach
    fun english() {
        texts.setLocale("en")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun missing(): List<String> {
        val data = (call(GameTextOps.list, """{"missing":true}""") as OpResult.Ok).data
        return data.jsonObject.getValue("texts").jsonArray
            .map { it.jsonObject.getValue("key").jsonPrimitive.content }
    }

    @Test
    fun List_NamesTheKeysWithoutText_UntilTheyAreSet() {
        call(CurrencyOps.define, """{"set":{"currencies":[{"id":"coin","nameKey":"currency.coin"}]}}""")
        assertEquals(listOf("currency.coin"), missing())
        val before = table.readBytes()

        assertTrue(call(GameTextOps.set, """{"key":"currency.coin","text":"Coins"}""").changed)
        assertEquals("Coins", texts.getString("currency.coin"))
        assertEquals(emptyList<String>(), missing())
        assertFalse(call(GameTextOps.set, """{"key":"currency.coin","text":"Coins"}""").changed)

        assertTrue(session.undo())
        assertFalse(texts.hasString("currency.coin"))
        assertTrue(before.contentEquals(table.readBytes()))
    }

    @Test
    fun Set_WritesATranslation_OnlyOnceTheDefaultTextExists() {
        val french = """{"key":"menu.go","text":"Partir","language":"fr"}"""
        assertTrue(call(GameTextOps.set, french) is OpResult.Failed)
        assertTrue(call(GameTextOps.set, """{"key":"menu.go","text":"Go","language":"french"}""") is OpResult.Failed)
        call(GameTextOps.set, """{"key":"menu.go","text":"Go"}""")
        assertTrue(call(GameTextOps.set, french).changed)
        assertEquals("Go", texts.getString("menu.go"))
        texts.setLocale("fr")
        assertEquals("Partir", texts.getString("menu.go"))
        assertEquals("fr", GameTextOps.shownLanguage(session, "menu.go"))
        assertEquals(null, GameTextOps.shownLanguage(session, "menu.new"))
    }
}
