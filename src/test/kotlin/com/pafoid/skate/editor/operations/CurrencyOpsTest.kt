package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.WalletComponent
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CurrencyOpsTest {
    private val dir = createTempDirectory("skate-currency-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    private val coins = """{"currencies":[{"id":"coin","nameKey":"c","initial":5,"max":100}]}"""

    @BeforeEach
    fun fresh() {
        CurrencyOps.currenciesFile(session).delete()
        ShopOps.file(session).delete()
        call(CurrencyOps.define, """{"set":{"currencies":[]}}""")
        call(ShopOps.define, """{"set":{"shops":[]}}""")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String = "{}"): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun balance(id: String): Long {
        val result = call(CurrencyOps.list) as OpResult.Ok
        val list = result.data.jsonObject["currencies"] as JsonArray
        return list.first { it.jsonObject.getValue("id").jsonPrimitive.content == id }
            .jsonObject.getValue("balance").jsonPrimitive.content.toLong()
    }

    @Test
    fun Registry_ListsTheCurrencyAndShopOperations() {
        val ids = EditorOperations.all.map { it.id }.filter { it.startsWith("currency.") || it.startsWith("shop.") }
        assertEquals(
            listOf(
                "currency.list", "currency.define", "currency.add", "currency.spend", "currency.set",
                "currency.reset", "shop.list", "shop.define",
            ),
            ids,
        )
    }

    @Test
    fun Define_WritesTheFile_AndUndoes() {
        assertTrue(call(CurrencyOps.define, """{"set":$coins}""").changed)
        assertEquals(5, balance("coin"))
        assertEquals(1, CurrencySet.decode(CurrencyOps.currenciesFile(session).readText()).currencies.size)
        assertTrue(session.undo())
        assertTrue(session.engine.currency.all.isEmpty())
    }

    @Test
    fun Define_RefusesAnInvalidSet() {
        val bad = """{"currencies":[{"id":"coin","nameKey":"c","initial":500,"max":100}]}"""
        assertTrue(call(CurrencyOps.define, """{"set":$bad}""") is OpResult.Failed)
    }

    @Test
    fun WalletOps_ChangeTheBalance_AndUndo() {
        call(CurrencyOps.define, """{"set":$coins}""")
        assertTrue(call(CurrencyOps.add, """{"currency":"coin","amount":20}""").changed)
        assertEquals(25, balance("coin"))
        assertTrue(call(CurrencyOps.spend, """{"currency":"coin","amount":10}""").changed)
        assertEquals(15, balance("coin"))
        assertTrue(session.undo())
        assertEquals(25, balance("coin"))
        assertTrue(call(CurrencyOps.reset).changed)
        assertEquals(5, balance("coin"))
    }

    @Test
    fun WalletOps_RefuseUnknownIdsAndUnaffordableSpends() {
        call(CurrencyOps.define, """{"set":$coins}""")
        assertTrue(call(CurrencyOps.add, """{"currency":"zz","amount":1}""") is OpResult.Failed)
        assertTrue(call(CurrencyOps.spend, """{"currency":"coin","amount":6}""") is OpResult.Failed)
        assertEquals(5, balance("coin"))
    }

    @Test
    fun ShopDefine_WritesTheShop_AndListsIt() {
        val entry = """{"itemId":"potion","price":{"coin":3},"stock":2}"""
        val shop = """{"shops":[{"id":"s","nameKey":"n","entries":[$entry]}]}"""
        assertTrue(call(ShopOps.define, """{"set":$shop}""").changed)
        val listed = (call(ShopOps.list) as OpResult.Ok).data.jsonObject["shops"] as JsonArray
        assertEquals("s", listed.single().jsonObject.getValue("id").jsonPrimitive.content)
        assertTrue(session.undo())
        assertTrue(session.engine.shops.all.isEmpty())
        val bad = """{"shops":[{"id":"s","nameKey":"n","entries":[{"itemId":"p","price":{}}]}]}"""
        assertTrue(call(ShopOps.define, """{"set":$bad}""") is OpResult.Failed)
    }

    @Test
    fun WalletComponent_IsAnAddableComponentType() {
        val entry = ComponentRegistry.entry(WalletComponent::class)
        assertTrue(entry?.create?.invoke() is WalletComponent && entry?.addable == true)
    }
}
