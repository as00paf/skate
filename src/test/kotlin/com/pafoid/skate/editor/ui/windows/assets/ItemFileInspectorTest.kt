package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.gameplay.appearance.MaterialOverride
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import kotlin.io.path.createTempDirectory

class ItemFileInspectorTest {

    private val project: File = createTempDirectory("gpl36").toFile()
    private val itemsDir = File(project, "Assets/Items").apply { mkdirs() }
    private val hatText = File("assets/Items/skate/hat.item.json").readText()
    private val requested = mutableSetOf<String>()
    private val strings = keyStrings(requested)
    private val assets = mockk<AssetsManager>(relaxed = true) {
        every { paths } returns AssetPaths().also { it.projectRoot = project }
    }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { assetsManager } returns assets
        every { eventSystem } returns EventSystem()
    }
    private val history = UndoRedoManager(EventSystem(), LoggerService().apply { consoleSink = { _, _ -> } })
    private val inspector = ItemFileInspector(engine, configSave(history))

    @AfterEach
    fun cleanup() {
        MImGui.strings = null
        project.deleteRecursively()
    }

    private fun hatFile() = File(itemsDir, "hat.item.json").apply { writeText(hatText) }

    private fun reload(file: File): ItemDef = ItemDatabase().load(file.path, file.readText()).orFail()

    @Test
    fun `the inspector handles item files only`() {
        assertTrue(inspector.handles(File("x/Cap.Item.JSON")))
        assertFalse(inspector.handles(File("skater.character.json")))
        assertFalse(ConfigFileDraft.handles(File("hat.item.json")), "the generic config editor leaves items alone")
    }

    @Test
    fun `edits are saved by Apply, reload as the edited item, and undo restores the file`() {
        val file = hatFile()
        inspector.refresh(file)
        val draft = inspector.draft
        assertEquals("skate.hat", draft.item.id)
        assertFalse(draft.dirty)

        draft.edit(ItemEdits.setStat(draft.item.copy(maxStack = 3, tags = setOf("headwear")), "resist.sun", 0.25f))
        draft.item.equip.orFail().offset.y = 0.05f
        assertTrue(draft.dirty)
        assertTrue(inspector.apply(file))
        assertFalse(draft.dirty)

        val saved = reload(file)
        assertEquals(3, saved.maxStack)
        assertEquals(setOf("headwear"), saved.tags)
        assertEquals(mapOf("resist.sun" to 0.25f), saved.stats)
        assertEquals(0.05f, saved.equip.orFail().offset.y)
        assertEquals("engine:Models/skate_cap.glb", saved.equip.orFail().model, "an engine reference stays a reference")

        history.undo()
        assertEquals(1, reload(file).maxStack)
    }

    @Test
    fun `revert drops the edits, vectors included`() {
        inspector.refresh(hatFile())
        val draft = inspector.draft
        val offset = Vector3f(draft.item.equip.orFail().offset)
        draft.item.equip.orFail().offset.set(9f, 9f, 9f)
        draft.edit(draft.item.copy(nameKey = "item.other"))
        assertTrue(draft.dirty)
        draft.revert()
        assertFalse(draft.dirty)
        assertEquals(offset, draft.item.equip.orFail().offset)
        assertEquals("item.skate.hat", draft.item.nameKey)
    }

    @Test
    fun `an item with problems is not saved`() {
        val file = hatFile()
        inspector.refresh(file)
        val draft = inspector.draft
        draft.edit(draft.item.copy(id = " ", equip = EquipDef(""), stats = mapOf("" to 1f)))
        assertEquals(listOf("item.file.problem.id", "item.file.problem.stat", "item.file.problem.slot"), draft.problems())
        assertFalse(inspector.apply(file))
        assertEquals("skate.hat", reload(file).id)
    }

    @Test
    fun `an unreadable file shows the error and nothing to edit`() {
        val file = File(itemsDir, "broken.item.json").apply { writeText("{ not json") }
        inspector.refresh(file)
        assertTrue(inspector.draft.error != null)
        assertFalse(inspector.draft.dirty)
    }

    @Test
    fun `project paths are saved relative to the project`() {
        val file = hatFile()
        inspector.refresh(file)
        val icon = File(project, "Assets/Textures/hat.png").absolutePath
        inspector.draft.edit(inspector.draft.item.copy(iconPath = icon))
        assertTrue(inspector.apply(file))
        assertEquals("Assets/Textures/hat.png", reload(file).iconPath.orFail().replace('\\', '/'))
    }

    @Test
    fun `stat, durability and equip edits`() {
        var item = ItemDef("cap")
        item = ItemEdits.addStat(ItemEdits.addStat(item))
        assertEquals(listOf("stat", "stat2"), item.stats.keys.toList())
        item = ItemEdits.renameStat(ItemEdits.setStat(item, "stat", 2f), "stat", "speed")
        assertEquals(listOf("speed", "stat2"), item.stats.keys.toList(), "a rename keeps the order")
        assertEquals(2f, item.stats["speed"])
        assertEquals(item, ItemEdits.renameStat(item, "speed", "stat2"), "a taken name is refused")
        assertEquals(listOf("stat2"), ItemEdits.removeStat(item, "speed").stats.keys.toList())

        assertEquals(ItemEdits.DEFAULT_DURABILITY, ItemEdits.wearsOut(item, true).maxDurability)
        assertNull(ItemEdits.wearsOut(item.copy(maxDurability = 5), false).maxDurability)
        assertEquals(5, ItemEdits.wearsOut(item.copy(maxDurability = 5), true).maxDurability)

        val worn = ItemEdits.equippable(item, true)
        assertTrue(worn.equip.orFail().slot.isNotBlank(), "a new equip gets a default slot")
        assertNull(ItemEdits.equippable(worn, false).equip)
    }

    @Test
    fun `material override edits, and their texture saved relative to the project`() {
        var equip = EquipDef("TORSO")
        equip = ItemEdits.addMaterialOverride(ItemEdits.addMaterialOverride(equip))
        assertEquals(listOf("material", "material2"), equip.materialOverrides.keys.toList())
        assertEquals(MaterialOverride(), equip.materialOverrides["material"], "a new override changes nothing")
        equip = ItemEdits.renameMaterialOverride(equip, "material", "cloth")
        assertEquals(listOf("cloth", "material2"), equip.materialOverrides.keys.toList(), "a rename keeps the order")
        assertEquals(equip, ItemEdits.renameMaterialOverride(equip, "cloth", "material2"), "a taken name is refused")
        assertEquals(equip, ItemEdits.renameMaterialOverride(equip, "cloth", " "), "a blank name is refused")
        equip = ItemEdits.setMaterialOverride(equip, "cloth", MaterialOverride(roughness = 0.8f))
        assertEquals(0.8f, equip.materialOverrides.getValue("cloth").roughness)
        assertEquals(listOf("cloth"), ItemEdits.removeMaterialOverride(equip, "material2").materialOverrides.keys.toList())

        val file = hatFile()
        inspector.refresh(file)
        val print = File(project, "Assets/Textures/print.png").absolutePath
        val override = MaterialOverride(baseColor = Vector4f(0f, 1f, 0f, 1f), baseColorTexture = print)
        val item = inspector.draft.item
        inspector.draft.edit(item.copy(equip = ItemEdits.setMaterialOverride(item.equip.orFail(), "felt", override)))
        assertTrue(inspector.apply(file))
        val saved = reload(file).equip.orFail().materialOverrides.getValue("felt")
        assertEquals("Assets/Textures/print.png", saved.baseColorTexture.orFail().replace('\\', '/'))
        assertEquals(Vector4f(0f, 1f, 0f, 1f), saved.baseColor)
    }

    @Test
    fun `every label and tooltip exists in English and French`() {
        fun table(name: String) = Properties().also { p -> File("src/main/resources/editor/strings/$name").reader(Charsets.UTF_8).use(p::load) }
        val en = table("assets.properties")
        val fr = table("assets_fr.properties")
        val keys = en.keys.map { it.toString() }.filter { it.startsWith("item.file.") }
        assertTrue(keys.size > 40)
        assertEquals(emptyList<String>(), keys.filterNot { fr.containsKey(it) })
        val fields = listOf("id", "nameKey", "iconPath", "maxStack", "wearsOut", "maxDurability", "tags", "stats", "equip",
            "equippable", "slot", "model", "skinned", "hidesParts", "offset", "rotationDeg", "scale", "materialOverrides",
            "materialOverrides.add", "materialOverrides.baseColor", "materialOverrides.roughness", "materialOverrides.metallic",
            "materialOverrides.baseColorTexture")
        assertEquals(emptyList<String>(), fields.flatMap { listOf("item.file.$it", "item.file.$it.tooltip") }.filterNot { en.containsKey(it) })
    }

    @Test
    fun `the inspector draws every field of an equippable item without ImGui errors`() {
        val file = hatFile()
        inspector.refresh(file)
        inspector.draft.edit(ItemEdits.setStat(ItemEdits.wearsOut(inspector.draft.item, true), "grip", 1f))
        val equip = inspector.draft.item.equip.orFail()
        inspector.draft.edit(inspector.draft.item.copy(equip = ItemEdits.setMaterialOverride(ItemEdits.addMaterialOverride(equip), "felt",
            MaterialOverride(baseColor = Vector4f(1f, 0f, 0f, 1f), roughness = 0.3f, metallic = 0f, baseColorTexture = "Assets/Textures/felt.png"))))
        val asserts = mutableListOf<String>()
        MImGui.strings = strings
        ImGuiTestHarness.use(1200f, 1000f, themes = false, theme = "dark", asserts = asserts) {
            repeat(2) {
                ImGuiTestHarness.windowFrame("Properties##items") {
                    inspector.render(file)
                }
            }
        }
        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        val drawn = listOf("id", "nameKey", "iconPath", "maxStack", "wearsOut", "maxDurability", "tags", "stats", "equip",
            "equippable", "slot", "model", "skinned", "hidesParts", "offset", "rotationDeg", "scale").map { "item.file.$it" }
        assertEquals(emptyList<String>(), drawn.filterNot { it in requested }, "fields not drawn")
        assertTrue(inspector.draft.dirty, "drawing keeps the draft's edits")
    }
}
