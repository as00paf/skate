package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.operations.ClothReports
import com.pafoid.skate.editor.operations.GarmentMesh
import com.pafoid.skate.editor.ui.actions.ClothActions
import com.pafoid.skate.editor.ui.windows.assets.ItemFileInspector
import com.pafoid.skate.editor.ui.windows.assets.deepCopy
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties
import kotlin.io.path.createTempDirectory

class ClothInspectorTest {
    private val project: File = createTempDirectory("cloth-inspector").toFile()
    private val requested = mutableSetOf<String>()
    private val asserts = mutableListOf<String>()
    private val scene = Scene("s")
    private val cloths = ClothSystem()
    private val shown = keyStrings(requested)
    private val assets = mockk<AssetsManager>(relaxed = true) {
        every { paths } returns AssetPaths().also { it.projectRoot = project }
    }
    private val systems = SystemManager().apply { addSystem(cloths) }
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns shown
        every { assetsManager } returns assets
        every { eventSystem } returns EventSystem()
        every { systemManager } returns systems
        every { jobSystem.runIO(any()) } answers { now(firstArg()) }
        every { jobSystem.runOnMain(any()) } answers { now(firstArg()) }
    }

    private fun now(block: suspend CoroutineScope.() -> Unit): Job {
        runBlocking { block() }
        return Job()
    }

    @AfterEach
    fun cleanup() {
        SetupCard.expandAll = false
        MImGui.strings = null
        InspectorItems.refresh(mockk(relaxed = true))
        project.deleteRecursively()
    }

    private fun draw(content: () -> Unit) {
        MImGui.strings = shown
        SetupCard.expandAll = true
        for (width in listOf(460f, 220f)) {
            ImGuiTestHarness.use(themes = false, theme = "dark", asserts = asserts) {
                repeat(2) {
                    ImGuiTestHarness.windowFrame("Properties##cloth", 20f, 20f, width = width, height = 960f) {
                        content()
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), asserts)
        for (lang in listOf("", "_fr")) {
            val table = Properties()
            for (area in listOf("cloth", "components", "assets", "core")) {
                File("src/main/resources/editor/strings/$area$lang.properties").reader().use(table::load)
            }
            val own = requested.filter { it.startsWith("cloth.") || "Cloth" in it || it.startsWith("item.file.cloth") }
            assertEquals(emptyList<String>(), own.filterNot(table::containsKey), "strings missing in '$lang'")
        }
    }

    private fun assertDrawn(vararg keys: String) =
        assertEquals(emptyList<String>(), keys.filterNot { it in requested }, "not drawn")

    @Test
    fun ClothInspector_OfASheet_ShowsItsStateAndLeavesOutGarmentSettings() {
        val cloth = ClothComponent(simulateInEditor = true)
        scene.addChild(GameObject("Banner").addComponent(Transform()).addComponent(cloth))
        cloths.init(scene)
        cloths.update(1f / 60f)
        draw { cloth.imgui(engine) }
        assertDrawn(
            "cloth.what", "cloth.not_drawn",
            "cloth.preset.flag", "cloth.preset.cape", "cloth.summary", "cloth.state.simulating",
            "cloth.rebuild", "cloth.no_environment", "component.ClothComponent.width", "component.ClothProfile.drag",
            "component.ClothProfile.iterations",
        )
        assertFalse("component.ClothProfile.freeBelowBone" in requested)
        assertFalse("cloth.preset.jacket" in requested)
    }

    @Test
    fun EquipmentInspector_ListsWornCloth_AndSaysWhenItIsNotSimulated() {
        writeItem("coat", ClothPreset.JACKET.profile())
        writeItem("belt", null)
        val equipment = EquipmentComponent(
            linkedMapOf("TORSO" to ItemStack("coat", 1), "HIPS" to ItemStack("belt", 1)),
        )
        val wearer = GameObject("Hero").addComponent(Transform()).addComponent(equipment)
        scene.addChild(wearer)
        InspectorItems.refresh(engine)
        draw { equipment.imgui(engine) }
        assertDrawn("cloth.worn", "cloth.worn.missing", "cloth.rebuild")

        requested.clear()
        val garment = GameObject(APPEARANCE_PREFIX + "TORSO").addComponent(Transform()).addComponent(ClothComponent())
        wearer.addChild(garment)
        cloths.init(scene)
        cloths.update(1f / 60f)
        draw { equipment.imgui(engine) }
        assertDrawn("component.ClothComponent.simulateInEditor", "cloth.state.rest", "cloth.summary")
        assertFalse("cloth.worn.missing" in requested)
        assertEquals(listOf(wearer to "TORSO"), ClothActions.wearers(scene, "coat"))
    }

    @Test
    fun ItemFileInspector_EditsTheClothOfASkinnedItem() {
        val file = writeItem("coat", ClothPreset.JACKET.profile())
        val inspector = ItemFileInspector(engine) { target, text -> target.writeText(text).let { true } }
        draw { inspector.render(file) }
        assertDrawn(
            "item.file.cloth", "item.file.cloth.simulated", "cloth.preset.skirt", "component.ClothProfile.pinBones",
            "cloth.check",
        )
        assertFalse(inspector.draft.dirty, "drawing changes nothing")
        checkNotNull(inspector.draft.item.equip?.cloth) { "no cloth" }.drag = 9f
        assertTrue(inspector.draft.dirty)
        assertTrue(inspector.apply(file))
        assertEquals(9f, read(file).equip?.cloth?.drag)
    }

    @Test
    fun ItemDraft_DoesNotShareBoneListsWithTheSavedItem() {
        val profile = ClothProfile(colliderBones = mutableListOf("Hips", "Spine"))
        val copy = checkNotNull(EquipDef("TORSO", cloth = profile).deepCopy().cloth) { "no cloth" }
        (profile.colliderBones as MutableList<String>)[0] = "Head"
        assertEquals(listOf("Hips", "Spine"), copy.colliderBones)
    }

    @Test
    fun ClothReport_ShowsWhatWasBuiltAndEveryProblem() {
        val equip = jacket(ClothPreset.JACKET.profile())
        val garment = GarmentMesh.read(File("assets/Models/skate_jacket.glb"))
        val built = ClothReports.garment("coat", equip, garment, garment?.skeleton)
        val refused = ClothReports.garment("coat", equip, null, null)
        draw {
            ClothRows.report(shown, built)
            ClothRows.report(shown, refused)
        }
        assertDrawn(
            "cloth.summary", "cloth.report.pins", "cloth.report.palette", "cloth.report.ok", "cloth.problem.model",
        )
    }

    private fun writeItem(id: String, cloth: ClothProfile?): File {
        val file = File(project, "Assets/Items/$id.item.json").also { it.parentFile.mkdirs() }
        file.writeText(engineJson.encodeToString(ItemDef.serializer(), ItemDef(id, equip = jacket(cloth))))
        return file
    }

    private fun jacket(cloth: ClothProfile?) =
        EquipDef("TORSO", "engine:Models/skate_jacket.glb", skinned = true, cloth = cloth)

    private fun read(file: File) = engineJson.decodeFromString(ItemDef.serializer(), file.readText())
}
