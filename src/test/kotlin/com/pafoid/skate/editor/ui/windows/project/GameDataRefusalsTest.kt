package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.operations.CurrencyOps
import com.pafoid.skate.editor.operations.GameDataIds
import com.pafoid.skate.editor.operations.GameIdKind
import com.pafoid.skate.editor.operations.QuestOps
import com.pafoid.skate.editor.operations.ShopOps
import com.pafoid.skate.editor.operations.SkillOps
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.systems.EditorResources
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.project.skills.SkillsWindow
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import imgui.ImGui
import imgui.flag.ImGuiKey
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GameDataRefusalsTest {
    private val asserts = mutableListOf<String>()

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(height = 2400f, theme = "dark", asserts = asserts)

    private val dir = createTempDirectory("skate-game-data").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("Data", dir, settings, prefabs).getOrThrow().projectPath)
    }
    private val session by lazy {
        headlessEditorSession(projectFile.parentFile, console = { _, _ -> })
            .also { it.engine.stringManager.loadStrings(EditorResources.path("strings")) }
    }
    private val ids by lazy { GameDataIds(session) }
    private val items by lazy { ids.of(GameIdKind.ITEM).sorted() }
    private lateinit var window: EditorWindow

    private val shop get() = ShopOps.service(session).all.single()
    private val entry get() = shop.entries.first()
    private val weapon get() = WeaponOps.library(session).all.single()

    @BeforeEach
    fun setUp() {
        asserts.clear()
        writeShop(ShopEntry(items[0], mapOf(COINS to 5L), stock = 3, sellBack = 0.5))
        CurrencyOps.currenciesFile(session)
            .writeText(CurrencySet(listOf(COINS, GEMS).map { CurrencyDefinition(it, "n") }).encode())
        WeaponOps.weaponsFile(session).writeText(WeaponSet(listOf(WeaponDefinition("pistol"))).encode())
        EditorViews.session = session
        UiProbe.active = true
    }

    private fun writeShop(vararg entries: ShopEntry) =
        ShopOps.file(session).writeText(ShopSet(listOf(ShopDefinition("s", "n", entries.toList()))).encode())

    @AfterEach
    fun tearDown() {
        UiProbe.active = false
        EditorViews.reset()
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun open(shown: EditorWindow, row: String) {
        window = shown
        window.isOpen.set(true)
        frames(3)
        click(row)
    }

    private fun openShops() = open(ShopsWindow(session.engine, ids) { ShopOps.service(session) }, "shop_0")

    private fun openWeapons() = open(WeaponsWindow(session.engine, ids) { WeaponOps.library(session) }, "weapon_0")

    private fun frames(count: Int = 1) = repeat(count) {
        UiProbe.endFrame()
        ImGuiTestHarness.frame {
            ImGui.setNextWindowPos(0f, 0f)
            window.lastTitle?.let { ImGui.setWindowSize(it, 1400f, 2300f) }
            window.imgui()
        }
        UiProbe.endFrame()
    }

    private fun find(key: String): UiItem? = UiProbe.lastFrame.firstOrNull { key in it.node.keys }

    private fun click(item: UiItem) {
        val io = ImGui.getIO()
        io.addMousePosEvent(item.centerX, item.centerY)
        frames()
        io.addMouseButtonEvent(0, true)
        frames()
        io.addMouseButtonEvent(0, false)
        frames(2)
    }

    private fun click(key: String) = click(requireNotNull(find(key)) { "$key is not shown" })

    private fun key(key: Int) {
        ImGui.getIO().addKeyEvent(key, true)
        frames()
        ImGui.getIO().addKeyEvent(key, false)
        frames()
    }

    private fun type(field: String, text: String) {
        val io = ImGui.getIO()
        click(field)
        io.addKeyEvent(ImGuiKey.ModCtrl, true)
        key(ImGuiKey.A)
        io.addKeyEvent(ImGuiKey.ModCtrl, false)
        frames()
        io.addInputCharactersUTF8(text)
        frames(2)
        key(ImGuiKey.Enter)
        frames(2)
    }

    private fun pick(field: String, id: String) {
        click("$field.pick")
        click(requireNotNull(UiProbe.lastFrame.firstOrNull { it.node.text == id }) { "$id is not in the list" })
    }

    private fun refusal(field: String): String? = find("$field.refusal")?.value

    private fun assertRefused(field: String, typed: String, vararg says: String) {
        val before = find(field)?.value
        type(field, typed)
        val message = refusal(field)
        assertNotNull(message, "$field = $typed gives no message")
        says.forEach { assertTrue(it in message.orEmpty(), "$field = $typed says: $message") }
        assertEquals(before, find(field)?.value, field)
    }

    @Test
    fun Shops_SayWhatAFieldAccepts_UntilTheNextValidEdit() {
        openShops()
        val before = entry
        assertRefused("shops.field.item", "no.such.item", "no.such.item")
        assertRefused("shops.field.price", "gold=5", "gold", "Currencies")
        assertRefused("shops.field.price", "5", "$COINS=5")
        assertRefused("shops.field.price", "7", "$COINS=5")
        assertRefused("shops.field.price", "$COINS=1, $COINS=2", "$COINS=5")
        assertRefused("shops.field.stock", "abc", "abc", "whole number")
        assertRefused("shops.field.stock", "many", "many")
        assertRefused("shops.field.stock", "-2", "-1")
        assertRefused("shops.field.sell_back", "2", "0 to 1")
        assertEquals(before, entry)

        type("shops.field.stock", "8")
        assertEquals(8, entry.stock)
        assertTrue(UiProbe.lastFrame.none { item -> item.node.keys.any { it.endsWith(".refusal") } })
        assertEquals(emptyList<String>(), asserts)
    }

    @Test
    fun ItemsAndCurrencies_ArePickedFromAList() {
        openShops()
        pick("shops.field.item", items[1])
        assertEquals(items[1], entry.itemId)
        pick("shops.field.price", GEMS)
        assertEquals(mapOf(COINS to 5L, GEMS to 1L), entry.price)
        pick("shops.field.price", COINS)
        assertEquals(mapOf(GEMS to 1L), entry.price)
        assertEquals(emptyList<String>(), asserts)
    }

    @Test
    fun AShopWithUnknownIds_SaysSo_AndCanBeRepaired() {
        writeShop(ShopEntry("no.such.item", mapOf("gold" to 5L), stock = 3))
        openShops()
        assertTrue("no.such.item" in find("shops.field.item.unknown")?.value.orEmpty())
        assertTrue("gold" in find("shops.field.price.unknown")?.value.orEmpty())
        type("shops.field.stock", "4")
        assertEquals(4, entry.stock)
        pick("shops.field.price", GEMS)
        assertEquals(mapOf(GEMS to 5L), entry.price)
        assertNull(find("shops.field.price.unknown"))
    }

    @Test
    fun AddEntry_SellsAnItemThatExists() {
        openShops()
        click("shops.entry.add")
        assertEquals(listOf(ShopEntry(items[1], mapOf(COINS to 1L))), shop.entries.drop(1))
    }

    @Test
    fun Weapons_RefuseUnreadableDamage_AndUnknownPrefabsAndAmmo() {
        openWeapons()
        assertRefused("weapons.field.damage", "abc", "abc", "number")
        assertRefused("weapons.field.damage", "0", "positive damage")
        assertRefused("weapons.field.dropPrefab", "no.such.prefab", "no.such.prefab")
        assertRefused("weapons.field.ammoType", "no.such.item", "no.such.item")
        val prefab = ids.of(GameIdKind.PREFAB).first()
        type("weapons.field.dropPrefab", prefab)
        assertEquals(prefab, weapon.dropPrefab)
        assertNull(refusal("weapons.field.ammoType"))
        assertEquals(emptyList<String>(), asserts)
    }

    @Test
    fun Skills_RefuseAnUnreadableCost() {
        val skill = SkillDefinition("quick", "body", "n", "d")
        SkillOps.replace(session, SkillSet(listOf(SkillTree("body", "Body")), listOf(skill)))
        open(SkillsWindow(session.engine) { SkillOps.service(session) }, "skill_quick")
        assertRefused("skill_editor.field.cost", "x", "whole number")
        assertRefused("skill_editor.field.cost", "-1", "negative cost")
    }

    @Test
    fun QuestsAndCurrencies_RefuseWhatTheyUsedToDropOrChange() {
        val quest = QuestDefinition("q", "t", "d", listOf(ObjectiveDefinition("o", "d")))
        QuestOps.replace(session, QuestSet(listOf(quest)))
        open(QuestsWindow(session.engine) { QuestOps.service(session) }, "quest_0")
        assertRefused("quests.field.objective_goal", "0", "1 or more")
        assertRefused("quests.field.requires", "nobody", "nobody")

        open(CurrenciesWindow(session.engine) { CurrencyOps.service(session) }, "currency_0")
        assertRefused("currencies.field.max", "lots", "lots")
        assertRefused("currencies.field.max", "99999999999999999999", "Too large")
        assertRefused("currencies.field.decimals", "12", "0 to 9")
        assertEquals("", find("currencies.field.max")?.value)
        type("currencies.field.max", "50")
        assertEquals(50L, CurrencyOps.service(session).all.first().max)
        type("currencies.field.max", " ")
        assertEquals(Long.MAX_VALUE, CurrencyOps.service(session).all.first().max)
        assertRefused("currencies.field.initial", "-5", "min <= initial <= max")
    }

    @Test
    fun ANewCurrency_WarnsUntilItsTextIsWritten() {
        val strings = session.engine.gameStrings
        open(CurrenciesWindow(session.engine) { CurrencyOps.service(session) }, "currencies.add")
        click("currency_2")
        val key = requireNotNull(find("currencies.field.name_key")).value.orEmpty()
        assertFalse(strings.hasString(key))
        assertTrue("!!$key!!" in find(MISSING)?.value.orEmpty())

        type("currencies.field.name_key.text", "Rubies")
        assertEquals("Rubies", strings.getString(key))
        assertEquals("Rubies", find("currencies.field.name_key.text")?.value)
        assertNull(find(MISSING))

        assertTrue(session.undo())
        frames(2)
        assertNotNull(find(MISSING))
        assertEquals(emptyList<String>(), asserts)
    }

    private companion object {
        const val MISSING = "currencies.field.name_key.missing"
        const val COINS = "coins"
        const val GEMS = "gems"
    }
}
