package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.RepoSkaterAssets
import com.pafoid.skate.templates.showcase.ShowcaseCloth
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ClothOpsTest {
    private val dir = createTempDirectory("skate-cloth-ops").toFile()
    private val project: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val created = ProjectCreator(Serializer()).create("Cloth", dir, settings, prefabs).getOrThrow()
        File(created.projectPath).parentFile
    }
    private val session by lazy { headlessEditorSession(project) }
    private val scene by lazy {
        session.scenes.first { find(it, ShowcaseCloth.FLAG_POLE) != null }
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun find(go: GameObject, name: String): GameObject? =
        if (go.name == name) go else go.children.firstNotNullOfOrNull { find(it, name) }

    private fun entity(name: String) = checkNotNull(find(scene, name)) { "no '$name' in ${scene.name}" }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun on(entity: String) = """"scene":"${scene.name}","entity":"${session.pathOf(entity(entity))}""""

    private fun JsonObject.cloth() = getValue("cloths").jsonArray.single().jsonObject

    private fun JsonObject.number(key: String) = getValue(key).jsonPrimitive.int

    private fun JsonObject.texts(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive.content }

    private fun itemPath(id: String) = "Assets/Items/$id.item.json"

    private fun item(id: String) =
        engineJson.decodeFromString(ItemDef.serializer(), File(project, itemPath(id)).readText())

    private fun writeItem(id: String, cloth: (ClothProfile) -> ClothProfile) {
        val item = item(ShowcaseCloth.FLAG_ITEM)
        val equip = checkNotNull(item.equip) { "the flag is not equipment" }
        val profile = checkNotNull(equip.cloth) { "the flag has no cloth" }
        val changed = item.copy(id = id, equip = equip.copy(cloth = cloth(profile)))
        File(project, itemPath(id)).writeText(engineJson.encodeToString(ItemDef.serializer(), changed))
    }

    private fun plainCloth(name: String): ClothComponent {
        val cloth = ClothComponent()
        scene.addChild(GameObject(name).addComponent(Transform()).addComponent(cloth))
        return cloth
    }

    @Test
    fun Inspect_AWornFlag_ReportsItsGridAndPaletteWithoutProblems() {
        val flag = ok(ClothOps.inspect, "{${on(ShowcaseCloth.FLAG_POLE)}}").cloth()
        assertEquals(40, flag.number("particles"))
        assertEquals(5, flag.number("pinned"))
        assertEquals(setOf("Pole"), flag.texts("pins").toSet())
        assertTrue(flag.number("paletteBones") in 41..56, "$flag")
        assertEquals(emptyList<String>(), flag.texts("problems"))
    }

    @Test
    fun Inspect_AWornCape_IsPinnedToTheWearersBack() {
        val cape = ok(ClothOps.inspect, """{${on(ShowcaseCloth.CAPED_FIGURE)},"slot":"TORSO"}""").cloth()
        assertEquals("TORSO", cape.getValue("slot").jsonPrimitive.content)
        assertTrue(cape.texts("pins").all { it.isNotBlank() }, "$cape")
        assertTrue(cape.getValue("built").jsonPrimitive.boolean)
    }

    @Test
    fun Inspect_AnItemFile_NamesWhatIsWrong() {
        writeItem("broken.cut") { it.copy(freeBelowOffset = -50f) }
        val cut = ok(ClothOps.inspect, """{"item":"${itemPath("broken.cut")}"}""").cloth()
        assertFalse(cut.getValue("built").jsonPrimitive.boolean)
        assertTrue("no vertices below" in cut.texts("problems").single(), "$cut")

        writeItem("big") { it.copy(rows = 9, columns = 9, colliderBones = listOf("Tail")) }
        val problems = ok(ClothOps.inspect, """{"item":"${itemPath("big")}"}""").cloth().texts("problems")
        assertTrue("GL ES 3.0" in problems.single(), "only a wearer has the collider bones: $problems")

        val equip = checkNotNull(item("big").equip) { "not equipment" }
        val garment = GarmentMesh.readOrNull(File(project, equip.model))
        val worn = ClothReports.garment("big", equip, garment, garment?.skeleton).problems.map { it.message }
        assertTrue(worn.size == 2 && "Tail" in worn[1], "$worn")
    }

    @Test
    fun ApplyPreset_OnAComponent_IsOneUndoStep() {
        val cloth = plainCloth("Banner")
        cloth.profile.drag = 7f
        val before = cloth.profile.copy()

        ok(ClothOps.applyPreset, """{${on("Banner")},"preset":"CAPE"}""")
        assertEquals(ClothPreset.CAPE.profile(), cloth.profile)
        session.undo()
        assertEquals(before, cloth.profile)

        val report = ok(ClothOps.inspect, "{${on("Banner")}}").cloth()
        assertEquals(before.rows * before.columns, report.number("particles"))
        assertFalse("paletteBones" in report, "a plain cloth has no palette")
    }

    @Test
    fun ApplyPreset_OnAnItemFile_WritesItAndUndoes() {
        writeItem("restyled") { it }
        val file = File(project, itemPath("restyled"))
        val before = file.readText()

        ok(ClothOps.applyPreset, """{"item":"${itemPath("restyled")}","preset":"FLAG"}""")
        assertEquals(ClothPreset.FLAG.profile(), item("restyled").equip?.cloth)
        assertEquals("false", ok(ClothOps.applyPreset, """{"item":"${itemPath("restyled")}","preset":"FLAG"}""")
            .getValue("changed").jsonPrimitive.content)
        session.undo()
        assertEquals(before, file.readText())
    }

    @Test
    fun ClothOperations_RefuseWhatHasNoCloth() {
        scene.addChild(GameObject("Rock").addComponent(Transform()))
        assertTrue("wears no cloth item" in failed(ClothOps.inspect, "{${on("Rock")}}"))
        assertTrue("no ClothComponent" in failed(ClothOps.applyPreset, """{${on("Rock")},"preset":"FLAG"}"""))
        assertTrue("either" in failed(ClothOps.inspect, "{}"))
        assertTrue("either" in failed(ClothOps.inspect, """{${on("Rock")},"item":"a.item.json"}"""))
        assertTrue("not found" in failed(ClothOps.inspect, """{"item":"Assets/Items/none.item.json"}"""))
        assertTrue("outside" in failed(ClothOps.inspect, """{"item":"../../x.item.json"}"""))
    }

    @Test
    fun Rebuild_PutsTheEditedItemOnAgain_AndKeepsThePreview() {
        val checked = ok(ClothOps.rebuild, "{${on(ShowcaseCloth.FLAG_POLE)}}")
        assertFalse(checked.getValue("rebuilt").jsonPrimitive.boolean, "nothing is shown in a headless session")

        val engine = session.engine
        engine.sceneManager.activeSceneIndex = engine.sceneManager.openScenes.indexOf(scene)
        val loader = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao())
        val appearance = AppearanceSystem(engine.eventSystem, engine.items) {
            loader.loadModel(engine.assetsManager.paths.localPath(it))
        }
        val cloths = ClothSystem()
        listOf(appearance, cloths).forEach {
            engine.systemManager.addSystem(it)
            it.init(scene)
        }
        val pole = entity(ShowcaseCloth.FLAG_POLE)
        val skeleton = checkNotNull(pole.getComponent<RenderComponent>()?.model?.skeleton) { "the pole has no rig" }
        pole.addComponent(SkeletonComponent(SkeletonPose(skeleton)))

        assertTrue(ok(ClothOps.rebuild, "{${on(ShowcaseCloth.FLAG_POLE)}}").getValue("rebuilt").jsonPrimitive.boolean)
        val worn = checkNotNull(ClothSources.garmentCloth(pole, ShowcaseCloth.FLAG_SLOT)) { "the flag is not worn" }
        assertEquals(40, worn.driver?.topology?.particleCount)
        worn.simulateInEditor = true

        val file = File(project, itemPath(ShowcaseCloth.FLAG_ITEM))
        val original = file.readText()
        writeItem(ShowcaseCloth.FLAG_ITEM) { it.copy(rows = 6) }
        ok(ClothOps.rebuild, """{${on(ShowcaseCloth.FLAG_POLE)},"slot":"${ShowcaseCloth.FLAG_SLOT}"}""")
        file.writeText(original)
        val again = checkNotNull(ClothSources.garmentCloth(pole, ShowcaseCloth.FLAG_SLOT)) { "the flag is not worn" }
        assertEquals(30, again.driver?.topology?.particleCount)
        assertTrue(again.simulateInEditor)
    }

    @Test
    fun Rebuild_AScaledCloth_TakesItsNewSize() {
        val cloth = plainCloth("Scaled")
        val go = checkNotNull(cloth.gameObject) { "not on an object" }
        val cloths = ClothSystem().also { it.init(scene) }
        cloths.update(1f / 60f)
        val solver = checkNotNull(cloths.solverOf(cloth)) { "not simulated" }
        go.getComponent<Transform>()?.worldMatrix?.scale(2f)
        cloths.update(1f / 60f)
        assertTrue(cloths.solverOf(cloth) === solver)

        cloths.rebuild(cloth)
        cloths.update(1f / 60f)
        val rebuilt = checkNotNull(cloths.solverOf(cloth)) { "not simulated" }
        assertEquals(solver.topology.edges.restLength[0] * 2f, rebuilt.topology.edges.restLength[0], 1e-4f)
    }
}
