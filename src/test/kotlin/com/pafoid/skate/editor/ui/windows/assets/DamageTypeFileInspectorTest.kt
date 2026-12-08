package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.combat.DamageTypeDef
import com.pafoid.skate.engine.gameplay.combat.DamageTypeSet
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import kotlin.io.path.createTempDirectory

/** GPL-45: damage types are created and edited in the Properties window; items are created and get resistances. */
class DamageTypeFileInspectorTest {

    private val project: File = createTempDirectory("gpl45").toFile()
    private val dataDir = File(project, "Assets/Data").apply { mkdirs() }
    private val requested = mutableSetOf<String>()
    private val strings = mockk<StringManager>(relaxed = true) {
        every { getString(any()) } answers { firstArg<String>().also { requested += it } }
        every { getString(any(), *anyVararg()) } answers { firstArg<String>().also { requested += it } }
        every { hasString(any()) } returns true
    }
    private val history = UndoRedoManager(EventSystem(), LoggerService().apply { consoleSink = { _, _ -> } })
    private val inspector = DamageTypeFileInspector(strings, history::executeCommand)

    @AfterEach
    fun cleanup() {
        MImGui.strings = null
        project.deleteRecursively()
    }

    private fun typesFile(vararg ids: String) =
        File(dataDir, "elements.damage.json").apply { writeText(DamageTypeSet(ids.map { DamageTypeDef(it) }).toJson()) }

    @Test
    fun `damage types are added, renamed and removed, saved by Apply, and undo restores the file`() {
        val file = typesFile("fire")
        assertTrue(inspector.handles(File("x/Elements.Damage.JSON")))
        assertFalse(inspector.handles(File("hat.item.json")))
        assertFalse(ConfigFileDraft.handles(file), "the generic config editor leaves damage types alone")

        inspector.refresh(file)
        val draft = inspector.draft
        assertEquals(listOf("fire"), draft.set.ids)
        draft.edit(draft.set.added())
        draft.edit(draft.set.replaced(1, DamageTypeDef("cold", "damage.cold", "Ice and snow")))
        assertTrue(draft.dirty)
        assertTrue(inspector.apply(file))
        assertFalse(draft.dirty)
        assertEquals(listOf("physical", "impact", "fire", "cold"), DamageTypes.ids(project), "offered at once")
        assertEquals("Ice and snow", DamageTypeSet.fromJson(file.readText()).types[1].description)

        history.undo()
        assertEquals(listOf("fire"), DamageTypeSet.fromJson(file.readText()).ids)
    }

    @Test
    fun `a set with problems is not saved, and revert drops the edits`() {
        val file = typesFile("fire")
        inspector.refresh(file)
        inspector.draft.edit(inspector.draft.set.replaced(0, DamageTypeDef("hot fire")))
        assertEquals(listOf("damage.file.problem.space_in_id"), inspector.draft.problems())
        assertFalse(inspector.apply(file))
        assertEquals(listOf("fire"), DamageTypeSet.fromJson(file.readText()).ids)
        inspector.draft.revert()
        assertFalse(inspector.draft.dirty)
    }

    @Test
    fun `an unreadable file shows the error and nothing to edit`() {
        val file = File(dataDir, "bad.damage.json").apply { writeText("[1, 2") }
        inspector.refresh(file)
        assertNotNull(inspector.draft.error)
        assertTrue(inspector.draft.set.types.isEmpty())
    }

    @Test
    fun `New Item and New Damage Types create a free file, reveal it and select it`() {
        val events = EventSystem()
        val shown = mutableListOf<String>()
        events.subscribe<ProjectEvent.CreateFileRequested> { File(it.path).apply { parentFile.mkdirs() }.writeText(it.content!!) }
        events.subscribe<FileSystemEvent.RevealInProject> { shown += "reveal ${File(it.path).name}" }
        events.subscribe<FileSystemEvent.FileSelected> { shown += "select ${File(it.path).name}" }

        val item = NewGameplayAsset.ITEM.request(project, events)!!
        val second = NewGameplayAsset.ITEM.request(project, events)!!
        assertEquals(File(project, "Assets/Items/NewItem.item.json"), item)
        assertEquals("NewItem1.item.json", second.name)
        assertEquals(ItemDef("new_item1"), ItemDatabase().load(second.path, second.readText()))
        assertTrue(ItemFileDraft.handles(item))

        val types = NewGameplayAsset.DAMAGE_TYPES.request(project, events)!!
        assertEquals(File(dataDir, "DamageTypes.damage.json"), types)
        assertEquals(starterDamageTypes(), DamageTypeSet.fromJson(types.readText()))
        assertTrue(inspector.handles(types))
        assertEquals(listOf("reveal NewItem.item.json", "select NewItem.item.json", "reveal NewItem1.item.json",
            "select NewItem1.item.json", "reveal DamageTypes.damage.json", "select DamageTypes.damage.json"), shown)

        assertNull(NewGameplayAsset.DAMAGE_TYPES.request(project, EventSystem()), "nothing created (no handler): nothing shown")
        assertEquals(NewGameplayAsset.ITEM, NewGameplayAsset.forFolder(AssetFolder.ITEMS))
        assertEquals(NewGameplayAsset.DAMAGE_TYPES, NewGameplayAsset.forFolder(AssetFolder.DATA))
        assertNull(NewGameplayAsset.forFolder(AssetFolder.MODELS))
        assertEquals("cap_red2", NewGameplayAsset.idFor(File("CapRed2.item.json")))
    }

    @Test
    fun `an item gets a resistance to each damage type it does not resist yet`() {
        val types = listOf("physical", "fire", "cold")
        var item = ItemDef("cap", stats = mapOf("resist.fire" to 0.3f))
        assertEquals(listOf("physical", "cold"), ItemEdits.missingResistances(item, types))
        item = ItemEdits.addResistance(item, "cold")
        assertEquals(mapOf("resist.fire" to 0.3f, "resist.cold" to 0f), item.stats)
        assertEquals(item, ItemEdits.addResistance(item, "fire"), "an existing resistance keeps its value")
        assertEquals(item, ItemEdits.addResistance(item, " "))
    }

    @Test
    fun `every label and tooltip exists in English and French`() {
        fun table(name: String) = Properties().also { p -> File("src/main/resources/editor/strings/$name").reader(Charsets.UTF_8).use(p::load) }
        val en = table("assets.properties") + table("core.properties")
        val fr = table("assets_fr.properties") + table("core_fr.properties")
        val keys = en.keys.map { it.toString() }.filter { it.startsWith("damage.file.") || it.startsWith("item.file.stats.resist") || it.startsWith("context.browser.new_item") || it.startsWith("context.browser.new_damage") }
        assertTrue(keys.size >= 20, keys.toString())
        assertEquals(emptyList<String>(), keys.filterNot { fr.containsKey(it) })
        val fields = listOf("id", "nameKey", "description", "built_in", "add")
        assertEquals(emptyList<String>(), fields.flatMap { listOf("damage.file.$it", "damage.file.$it.tooltip") }.filterNot { en.containsKey(it) })
        val problems = DamageTypeSet.Problem.entries.map { "damage.file.problem.${it.name.lowercase()}" }
        assertEquals(emptyList<String>(), problems.filterNot { en.containsKey(it) && fr.containsKey(it) })
    }

    @Test
    fun `the inspector draws every field without ImGui errors`() {
        val file = typesFile("fire", "cold")
        inspector.refresh(file)
        inspector.draft.edit(inspector.draft.set.replaced(1, DamageTypeDef("")))
        val asserts = mutableListOf<String>()
        MImGui.strings = strings
        ImGui.createContext()
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) { asserts += "$assertion ($file:$line)" }
        })
        try {
            val io = ImGui.getIO()
            io.iniFilename = null
            io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
            io.setDisplaySize(1200f, 1000f)
            io.deltaTime = 1f / 60f
            ImGuiStyleManager.invalidate()
            ImGuiStyleManager.sync("dark")
            repeat(2) {
                ImGui.newFrame()
                ImGui.begin("Properties##damage")
                inspector.render(file)
                ImGui.end()
                ImGui.render()
            }
        } finally {
            ImGui.destroyContext()
        }
        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        val drawn = listOf("hint", "built_in", "id", "nameKey", "description", "add", "problem.blank_id").map { "damage.file.$it" }
        assertEquals(emptyList<String>(), drawn.filterNot { it in requested }, "not drawn")
        assertTrue(inspector.draft.dirty, "drawing keeps the draft's edits")
    }
}
