package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.gameplay.appearance.MaterialOverride
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppearanceClothesTest {
    private val events = EventSystem()
    private val items = ItemDatabase().apply {
        register(ItemDef("jacket", equip = EquipDef("TORSO", model = "jacket.glb", skinned = true, hidesParts = listOf("torso", "arms"),
            materialOverrides = mapOf("cloth" to MaterialOverride(baseColor = Vector4f(1f, 0f, 0f, 1f), roughness = 0.9f)))))
        register(ItemDef("vest", equip = EquipDef("NECK", model = "vest.glb", skinned = true, hidesParts = listOf("torso"))))
        register(ItemDef("tail", equip = EquipDef("LEGS", model = "tail.glb", skinned = true)))
        register(ItemDef("hat", equip = EquipDef("HEAD", model = "hat.obj", materialOverrides = mapOf("felt" to MaterialOverride(metallic = 1f)))))
    }

    private fun skeleton(vararg names: String): Skeleton {
        val root = Bone(0, names[0], Matrix4f())
        names.drop(1).forEachIndexed { i, n -> root.addChild(Bone(i + 1, n, Matrix4f())) }
        return Skeleton(root, names.size)
    }

    private fun part(name: String, material: String, a: Int, b: Int) = MeshPart(
        vertices = floatArrayOf(0f, 0f, 0f), joints = intArrayOf(a, b, 0, 0), weights = floatArrayOf(0.5f, 0.5f, 0f, 0f),
        material = Material(baseColor = Vector4f(0f, 0f, 1f, 1f), name = material),
    ).also { it.name = name }

    private val models = mapOf(
        "jacket.glb" to `3dModel`("jacket.glb", listOf(part("Jacket", "cloth", 0, 1)), skeleton("Spine", "Hips", "Head")),
        "vest.glb" to `3dModel`("vest.glb", listOf(part("Vest", "cloth", 0, 1)), skeleton("Hips", "Spine", "Head")),
        "tail.glb" to `3dModel`("tail.glb", listOf(part("Tail", "fur", 0, 1)), skeleton("Hips", "Tail")),
        "hat.obj" to `3dModel`("hat.obj", listOf(MeshPart(material = Material(name = "felt")))),
    )
    private val uploads = ArrayList<MeshPart>()
    private val deleted = ArrayList<MeshPart>()
    private val meshes = object : ClothingMeshes {
        override fun upload(part: MeshPart) = part.copy(vaoId = 100 + uploads.size).also { uploads += it }
        override fun delete(part: MeshPart) { deleted += part }
    }
    private val texture = mockk<Texture>()
    private val appearance = AppearanceSystem(events, items, { if (it == "print.png") texture else null }, meshes, loadModel = models::get)
    private val scene = Scene("s")

    private val body = `3dModel`("body.glb", listOf(
        MeshPart(material = Material(name = "skin")).also { it.name = "head" },
        MeshPart(material = Material(name = "shirt")).also { it.name = "torso" },
        MeshPart(material = Material(name = "shirt")).also { it.name = "arms" },
    ))

    private val hero = GameObject("Hero").addComponent(Transform())
        .addComponent(RenderComponent(body))
        .addComponent(SkeletonComponent(SkeletonPose(skeleton("Hips", "Spine", "Head"))))
        .addComponent(EquipmentComponent())
        .also(scene::addChild)

    init {
        appearance.init(scene)
    }

    private fun wear(item: String, slot: String) {
        hero.requireComponent<EquipmentComponent>().equipped[slot] = ItemStack(item, 1)
        events.publish(ItemEquipped(hero, slot, ItemStack(item, 1)))
    }

    private fun takeOff(slot: String) {
        val stack = hero.requireComponent<EquipmentComponent>().equipped.remove(slot).orFail()
        events.publish(ItemUnequipped(hero, slot, stack))
    }

    private fun child(slot: String) = hero.children.firstOrNull { it.name == APPEARANCE_PREFIX + slot }
    private val hidden get() = hero.requireComponent<RenderComponent>().hiddenParts

    @Test
    fun SkinnedClothes_AreRemappedByBoneNameAndSkinnedByTheWearer() {
        wear("jacket", "TORSO")
        val jacket = child("TORSO").orFail()
        assertNull(jacket.getComponent<BoneAttachment>(), "skinned: no socket")
        assertNull(jacket.getComponent<SkeletonComponent>(), "skinned by the wearer's skeleton (SkinSource)")
        val worn = jacket.requireComponent<RenderComponent>().model.orFail()
        assertArrayEquals(intArrayOf(1, 0, 0, 0), worn.mesh.single().joints, "Spine 0 -> 1, Hips 1 -> 0")
        assertEquals("Jacket", worn.mesh.single().name)
        assertEquals(listOf(100), uploads.map { it.vaoId }, "uploaded again with the new joints")
        assertArrayEquals(intArrayOf(0, 1, 0, 0), models.getValue("jacket.glb").mesh.single().joints, "the shared model is untouched")

        takeOff("TORSO")
        assertNull(child("TORSO"))
        assertEquals(uploads, deleted, "the upload is freed with the item")
    }

    @Test
    fun SkinnedClothes_InTheBodysBoneOrderAreWornAsTheyAre_AndUnknownBonesRefuseTheItem() {
        wear("vest", "NECK")
        assertSame(models.getValue("vest.glb"), child("NECK").orFail().requireComponent<RenderComponent>().model)
        assertTrue(uploads.isEmpty())
        wear("tail", "LEGS")
        assertNull(child("LEGS"), "Tail is not a bone of the body")
        assertEquals(emptySet<String>(), hidden - setOf("torso"))
    }

    @Test
    fun HiddenParts_AreTheUnionOfWhatIsWorn_AndShowAgainWhenTakenOff() {
        hidden += "cape"
        wear("jacket", "TORSO")
        wear("vest", "NECK")
        assertEquals(setOf("cape", "torso", "arms"), hidden)
        takeOff("TORSO")
        assertEquals(setOf("cape", "torso"), hidden, "the vest still covers the torso")
        takeOff("NECK")
        assertEquals(setOf("cape"), hidden)
    }

    @Test
    fun HiddenParts_AreRebuiltWithTheClothesAfterSceneInit() {
        hero.requireComponent<EquipmentComponent>().equipped["TORSO"] = ItemStack("jacket", 1)
        appearance.update(0f)
        assertTrue(child("TORSO") != null)
        assertEquals(setOf("torso", "arms"), hidden)
    }

    @Test
    fun MaterialOverrides_ChangeTheItemsMaterialsByName_OnACopy() {
        wear("jacket", "TORSO")
        val rc = child("TORSO").orFail().requireComponent<RenderComponent>()
        val cloth = rc.materialOverrides.getValue("cloth")
        assertEquals(Vector4f(1f, 0f, 0f, 1f), cloth.baseColor)
        assertEquals(0.9f, cloth.roughnessFactor)
        assertEquals(Vector4f(0f, 0f, 1f, 1f), models.getValue("jacket.glb").mesh.single().material.baseColor, "the model keeps its own")

        wear("hat", "HEAD")
        val hat = child("HEAD").orFail().requireComponent<RenderComponent>()
        assertEquals(1f, hat.materialOverrides.getValue("felt").metallicFactor, "rigid items too")
    }

    @Test
    fun MaterialOverride_KeepsWhatItDoesNotSet() {
        val base = Material(baseColor = Vector4f(0.2f, 0.3f, 0.4f, 1f), roughnessFactor = 0.25f, metallicFactor = 0.5f, name = "m")
        val tex = MaterialOverride(baseColorTexture = "print.png").applyTo(base) { if (it == "print.png") texture else null }
        assertSame(texture, tex.baseColorTexture)
        assertEquals(Vector4f(0.2f, 0.3f, 0.4f, 1f), tex.baseColor)
        assertNotSame(base.baseColor, tex.baseColor)
        assertEquals(0.25f, tex.roughnessFactor)
        assertEquals(0.5f, tex.metallicFactor)
        assertEquals("m", tex.name)
        assertNull(MaterialOverride(baseColorTexture = "gone.png").applyTo(base) { null }.baseColorTexture, "a missing texture keeps the base's")
        val tinted = MaterialOverride.tinted(base, Vector4f(0.5f, 1f, 1f, 1f))
        assertEquals(Vector4f(0.1f, 0.3f, 0.4f, 1f), tinted.baseColor)
        val accent = MaterialOverride.tinted(base.copy(name = "body_accent"), Vector4f(0.5f, 1f, 1f, 1f))
        assertEquals(Vector4f(0.5f, 1f, 1f, 1f), accent.baseColor, "an accent's own colour is replaced")
    }

    @Test
    fun Appearance_TintsTheSkinMaterial_FollowsEdits_AndIsRemovedWithTheComponent() {
        val rc = hero.requireComponent<RenderComponent>()
        val look = AppearanceComponent("skin", Vector4f(0.5f, 0.5f, 0.5f, 1f))
        hero.addComponent(look)
        appearance.init(scene)
        appearance.update(0f)
        assertEquals(Vector4f(0.5f, 0.5f, 0.5f, 1f), rc.materialOverrides.getValue("skin").baseColor)
        assertEquals(setOf("skin"), rc.materialOverrides.keys)

        look.skinTint.set(1f, 0.8f, 0.6f, 1f)
        appearance.update(0f)
        assertEquals(Vector4f(1f, 0.8f, 0.6f, 1f), rc.materialOverrides.getValue("skin").baseColor)
        val same = rc.materialOverrides.getValue("skin")
        appearance.update(0f)
        assertSame(same, rc.materialOverrides.getValue("skin"), "unchanged: not rebuilt every frame")

        hero.removeComponent(look)
        appearance.init(scene)
        appearance.update(0f)
        assertTrue(rc.materialOverrides.isEmpty(), "the body's own material again")
    }

    @Test
    fun Appearance_TintsTheOtherChosenMaterialsToo_UntilTheyLeaveTheList() {
        val rc = hero.requireComponent<RenderComponent>()
        val tint = Vector4f(0.5f, 0.5f, 0.5f, 1f)
        val look = AppearanceComponent("skin", Vector4f(tint), alsoTinted = mutableListOf("shirt", ""))
        hero.addComponent(look)
        appearance.init(scene)
        appearance.update(0f)
        assertEquals(mapOf("skin" to tint, "shirt" to tint), rc.materialOverrides.mapValues { it.value.baseColor })

        look.alsoTinted.clear()
        appearance.update(0f)
        assertEquals(setOf("skin"), rc.materialOverrides.keys)
    }

    @Test
    fun Appearance_InTheBodysOwnColour_LeavesItsPartsMergeable_UntilTheObjectHasAMaterial() {
        val rc = hero.requireComponent<RenderComponent>()
        val look = AppearanceComponent("skin", Vector4f(0.5f, 0.5f, 0.5f, 1f))
        hero.addComponent(look)
        appearance.init(scene)
        appearance.update(0f)
        look.skinTint.set(1f, 1f, 1f, 1f)
        appearance.update(0f)
        assertTrue(rc.materialOverrides.isEmpty())

        rc.material = Material(baseColor = Vector4f(1f, 0f, 0f, 1f))
        look.skinTint.set(1f, 1f, 0.999f, 1f)
        appearance.update(0f)
        assertEquals(setOf("skin"), rc.materialOverrides.keys, "drawn over the object's material")
    }

    @Test
    fun Appearance_NewRenderComponentOnTheSameObject_GetsTheLookToo() {
        val old = hero.requireComponent<RenderComponent>()
        hero.addComponent(AppearanceComponent("skin", Vector4f(0.5f, 0.5f, 0.5f, 1f)))
        appearance.init(scene)
        appearance.update(0f)

        hero.removeComponent(old)
        val rebuilt = RenderComponent(old.model)
        hero.addComponent(rebuilt)
        appearance.update(0f)

        assertEquals(Vector4f(0.5f, 0.5f, 0.5f, 1f), rebuilt.materialOverrides["skin"]?.baseColor)
    }
}
