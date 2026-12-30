package com.pafoid.skate.engine.gameplay.skate.items
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.BoneAttachmentSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.SkinSource
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.abs

class SkaterAccessoriesTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb")

    private inner class World {
        val events = EventSystem()
        val items = ItemDatabase()
        val inventory = InventorySystem(
            events, items, slotsOf = SkeletonConfigs::slotsOf, reload = { ItemSets.load(it, null) },
        )
        val appearance = AppearanceSystem(events, items) { `3dModel`(it) }
        val attachments = BoneAttachmentSystem()
        val transforms = TransformSystem()
        val scene = Scene("Skatepark")
        val skater = Skater("Skater", james).also(scene::addChild)

        init {
            listOf(inventory, appearance, attachments, transforms).forEach { it.init(scene) }
        }

        fun frame() {
            appearance.update(0f)
            attachments.update(0f)
            transforms.update(0f)
        }

        fun worn(slot: String) = skater.children.firstOrNull { it.name == APPEARANCE_PREFIX + slot }
        fun headY(): Float {
            val pose = skater.requireComponent<SkeletonComponent>().pose
            val head = pose.skeleton.getBoneByName("Head").orFail().index
            return pose.globalTransforms[head].getTranslation(Vector3f()).y
        }
    }

    @Test
    fun SkateItems_BundledHatAndGlassesLoad() {
        val db = ItemDatabase()
        ItemSets.load(db, null)
        assertEquals("HEAD", db[SkateItems.HAT].orFail().equip.orFail().slot)
        assertEquals("EYES", db[SkateItems.GLASSES].orFail().equip.orFail().slot)
        assertTrue(db.warnings.isEmpty(), db.warnings.toString())
    }

    @Test
    fun SkateItems_ProjectItemsOverrideBundledOnes(@TempDir project: File) {
        File(project, "Assets/Items").mkdirs()
        File(project, "Assets/Items/hat.item.json").writeText("""{ "id": "skate.hat", "equip": { "slot": "HEAD", "model": "Assets/Models/beanie.obj" } }""")
        val db = ItemDatabase()
        ItemSets.load(db, project)
        assertEquals("Assets/Models/beanie.obj", db[SkateItems.HAT].orFail().equip.orFail().model)
    }

    @Test
    fun Skater_WearsTheHatOnTopOfTheHeadAndTheGlassesInFrontOfTheEyes() {
        val w = World()
        w.frame()
        val hat = w.worn("HEAD").orFail()
        val glasses = w.worn("EYES").orFail()
        assertEquals("head", hat.requireComponent<BoneAttachment>().socket)
        assertEquals("eyes", glasses.requireComponent<BoneAttachment>().socket)

        val toSkater = w.skater.requireComponent<Transform>().worldMatrix.invert(org.joml.Matrix4f())
        val hatAt = toSkater.transformPosition(hat.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f()))
        val glassesWorld = glasses.requireComponent<Transform>().worldMatrix
        val glassesAt = toSkater.transformPosition(glassesWorld.getTranslation(Vector3f()))
        val head = w.headY()
        assertTrue(hatAt.y > head + 0.15f && hatAt.y < head + 0.3f, "hat at $hatAt, head bone at y=$head")
        assertTrue(glassesAt.y > head && glassesAt.y < hatAt.y, "glasses at $glassesAt")
        assertTrue(glassesAt.z > 0.05f, "glasses sit in front of the face (+Z): $glassesAt")
    }

    @Test
    fun Skater_CapReplacesTheModelsOwnHeadwear_AndCoversTheOpenCrown() {
        val w = World()
        w.frame()
        val body = requireNotNull(w.skater.getComponent<RenderComponent>()) { "no body" }
        assertEquals(setOf("headwear"), body.hiddenParts.toSet())

        val cap = AssimpLoader(mockk(relaxed = true), vaoKeepingVertices()).loadModel("assets/Models/skate_cap.glb")
        assertEquals(setOf("cap", "cap_brim"), cap.mesh.map { it.material.name }.toSet())
        val hat = requireNotNull(w.worn("HEAD")) { "no cap" }
        assertNull(SkinSource.owner(hat, cap), "the cap is drawn on its socket, not skinned by the skater's bones")
        val crown = cap.mesh.first { it.material.name == "cap" }.vertices.toList().chunked(3)
        val socket = Vector3f(0f, 1.774f, 0.0086f)
        assertTrue(crown.minOf { it[1] } + socket.y < 1.71f, "the crown reaches below the open top of the head")
        assertTrue(crown.maxOf { it[1] } + socket.y > 1.8f)

        w.events.publish(InventoryRequest.Unequip(w.skater, "HEAD"))
        assertTrue(body.hiddenParts.isEmpty(), "without the cap the model's own headwear is back")
    }

    @Test
    fun Skater_GlassesClearTheFace() {
        val loader = AssimpLoader(mockk(relaxed = true), vaoKeepingVertices())
        val glasses = loader.loadModel("assets/Models/skate_glasses.glb")
        val lens = glasses.mesh.single { it.material.name == "glasses_lens" }.vertices.toList().chunked(3)
        val socket = Vector3f(0f, 1.694f, 0.0886f)
        val eyes = loader.loadModel("assets/Models/james.glb").mesh.filter { it.name == "head" }
            .flatMap { it.vertices.toList().chunked(3) }
            .filter { it[1] in 1.685f..1.71f && abs(it[0]) in 0.02f..0.045f }
        assertTrue(lens.minOf { it[2] } + socket.z > 0.1f)
        assertTrue(lens.filter { abs(it[0]) < 0.045f }.minOf { it[2] } + socket.z > eyes.maxOf { it[2] })
    }

    private fun vaoKeepingVertices() = mockk<VAOLoader>().also { vao ->
        every {
            vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            MeshPart(vertices = arg(4), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
    }

    @Test
    fun Skater_TakesTheGlassesOffAndPutsThemBackOn() {
        val w = World()
        w.frame()
        w.events.publish(InventoryRequest.Unequip(w.skater, "EYES"))
        assertNull(w.worn("EYES"))
        val inventory = w.skater.requireComponent<InventoryComponent>().inventory
        assertEquals(SkateItems.GLASSES, inventory.slots[0].orFail().itemId)

        w.events.publish(InventoryRequest.Equip(w.skater, 0))
        val equipped = w.skater.requireComponent<EquipmentComponent>().equipped
        assertEquals(SkateItems.GLASSES, equipped["EYES"].orFail().itemId)
        assertEquals("eyes", w.worn("EYES").orFail().requireComponent<BoneAttachment>().socket)
        assertTrue(w.worn("HEAD") != null, "the hat stays on")
    }

    @Test
    fun Skater_SlotsComeFromTheHumanoidSkeletonConfig() {
        val w = World()
        assertEquals(setOf("HEAD", "EYES", "NECK", "TORSO", "LEGS", "FEET", "HANDS"), SkeletonConfigs.slotsOf(w.skater))
    }
}
