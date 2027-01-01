package com.pafoid.skate.engine.gameplay.skate.items
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.events.InventoryRequest
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.SkinSource
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkaterJacketTest {
    /** The real load path minus the GL upload: the VAO loader hands back the arrays it was given. */
    private val vao = mockk<VAOLoader> {
        every { loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            MeshPart(vertices = firstArg(), texCoords = secondArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
    }
    private val loader = AssimpLoader(mockk(relaxed = true), vao)
    private val james = loader.loadModel(AssetPaths().localPath(EngineDefaults.Models.JAMES))
    private val jacket = loader.loadModel("assets/Models/skate_jacket.glb")

    @Test
    fun JacketModel_IsSkinnedOnTheJamesRig() {
        val part = jacket.mesh.single()
        assertEquals("Jacket", part.name)
        assertEquals("jacket", part.material.name)
        assertTrue(part.indices.size / 3 in 5_000..20_000, "${part.indices.size / 3} triangles")
        val names = jacket.skeleton.orFail().bones.mapNotNull { it?.name }.toSet()
        assertTrue(names.containsAll(listOf("Spine", "LeftArm", "RightForeArm")), names.toString())
    }

    @Test
    fun JacketItem_IsASkinnedTorsoItemThatHidesTheTorso() {
        val db = ItemDatabase()
        ItemSets.load(db, null)
        val equip = db[SkateItems.JACKET].orFail().equip.orFail()
        assertEquals("TORSO", equip.slot)
        assertTrue(equip.skinned)
        assertEquals(EngineDefaults.Models.SKATE_JACKET, equip.model)
        assertTrue("torso" in equip.hidesParts)
        assertTrue(db.warnings.isEmpty(), db.warnings.toString())
    }

    @Test
    fun Skater_WearsTheJacketOnItsBonesAndClothBones_AndTakesItOff() {
        val events = EventSystem()
        val items = ItemDatabase()
        val inventory = InventorySystem(
            events, items, slotsOf = SkeletonConfigs::slotsOf, reload = { ItemSets.load(it, null) },
        )
        val appearance = AppearanceSystem(events, items) { path -> if (path == EngineDefaults.Models.SKATE_JACKET) jacket else null }
        val scene = Scene("Skatepark")
        val skater = Skater("Skater", james).also(scene::addChild)
        skater.requireComponent<EquipmentComponent>().equipped["TORSO"] = ItemStack(SkateItems.JACKET, 1)
        listOf(inventory, appearance).forEach { it.init(scene) }
        appearance.update(0f)

        val worn = skater.children.first { it.name == APPEARANCE_PREFIX + "TORSO" }
        val rc = worn.requireComponent<RenderComponent>()
        assertNull(worn.getComponent<BoneAttachment>())
        val palette = checkNotNull(worn.getComponent<SkeletonComponent>()) { "the jacket has no cloth skeleton" }
        assertSame(palette, SkinSource.skeletonOf(worn, rc.model), "its own palette skins it")
        val bones = palette.pose.skeleton
        val spine = setOf(
            "Spine", "Spine1", "Spine2", "LeftArm", "RightArm", "LeftForeArm", "RightForeArm",
            "LeftShoulder", "RightShoulder", "Hips", "Neck", "Head",
        )
        val part = rc.model.orFail().mesh.single()
        for (k in part.joints.indices) if (part.weights[k] > 0f) {
            val name = bones.bones[part.joints[k]]?.name
            val follows = name != null && (name in spine || name.startsWith("Cloth_") || part.weights[k] < 0.5f)
            assertTrue(follows, "joint ${part.joints[k]} = $name")
        }
        assertEquals(Vector4f(0.8f, 0.32f, 0.08f, 1f), rc.materialOverrides.getValue("jacket").baseColor, "orange through the item's override")
        assertTrue("torso" in skater.requireComponent<RenderComponent>().hiddenParts)

        events.publish(InventoryRequest.Unequip(skater, "TORSO"))
        assertTrue(skater.children.none { it.name == APPEARANCE_PREFIX + "TORSO" })
        assertTrue(skater.requireComponent<RenderComponent>().hiddenParts.isEmpty())
    }
}
