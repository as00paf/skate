package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.SkinSource
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SkateGameTemplateJacketTest {
    @TempDir
    lateinit var dir: File

    private fun mainScene(): Scene {
        val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true), loadAssets = false)
        return SkateGameTemplate.buildScenes(TemplateContext(dir, "Game", NewProjectSettings(SkateGameTemplate.ID)), prefabs).single()
    }

    @Test
    fun MainScene_SkaterWearsTheJacketWithTheHatAndGlasses() {
        val equipped = mainScene().findFirstByName(SkateGameTemplate.SKATER_NAME)!!.getComponent<EquipmentComponent>()!!.equipped

        assertEquals(ItemStack(SkateItems.JACKET, 1).itemId, equipped.getValue("TORSO").itemId)
        assertEquals(SkateItems.HAT, equipped.getValue("HEAD").itemId)
        assertEquals(SkateItems.GLASSES, equipped.getValue("EYES").itemId)
    }

    @Test
    fun WearJacket_LeavesObjectsWithoutEquipmentOrAnotherNameAlone() {
        val other = GameObject("Mannequin").also { it.addComponent(EquipmentComponent()) }
        val bare = GameObject(SkateGameTemplate.SKATER_NAME)

        SkateGameTemplate.wearJacket(listOf(other, bare))

        assertTrue(other.getComponent<EquipmentComponent>()!!.equipped.isEmpty())
    }

    @Test
    fun MainScene_JacketIsRemappedOntoTheRealSkaterSkeleton() {
        // The real James and jacket, minus the GL upload: the VAO loader hands back the arrays it was given.
        val vao = mockk<VAOLoader> {
            every { loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
                MeshPart(vertices = firstArg(), texCoords = secondArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
            }
        }
        val loader = AssimpLoader(mockk(relaxed = true), vao)
        val jacket = loader.loadModel("assets/Models/skate_jacket.glb")
        val saved = mainScene().findFirstByName(SkateGameTemplate.SKATER_NAME)!!.getComponent<EquipmentComponent>()!!.equipped
        val scene = Scene(SkateGameTemplate.SCENE_NAME)
        val james = loader.loadModel(AssetPaths().localPath(EngineDefaults.Models.JAMES))
        val skater = Skater(SkateGameTemplate.SKATER_NAME, james).also(scene::addChild)
        skater.getComponent<EquipmentComponent>()!!.equipped.apply { clear(); putAll(saved) }
        val items = ItemDatabase().also { ItemSets.load(it, null) }
        val appearance = AppearanceSystem(EventSystem(), items) { path -> if (path == EngineDefaults.Models.SKATE_JACKET) jacket else null }

        appearance.init(scene)
        appearance.update(0f)

        val worn = skater.children.first { it.name == APPEARANCE_PREFIX + "TORSO" }
        val rc = worn.getComponent<RenderComponent>()!!
        val palette = checkNotNull(worn.getComponent<SkeletonComponent>()) { "the jacket has no cloth skeleton" }
        assertSame(palette, SkinSource.skeletonOf(worn, rc.model), "its own palette skins the jacket")
        val body = checkNotNull(skater.getComponent<SkeletonComponent>()) { "no skeleton" }.pose.skeleton
        val bones = palette.pose.skeleton.bones
        val part = rc.model!!.mesh.single()
        for (k in part.joints.indices) if (part.weights[k] > 0f) {
            val name = bones.getOrNull(part.joints[k])?.name.orEmpty()
            val known = name.startsWith("Cloth_") || body.getBoneByName(name) != null
            assertTrue(known, "joint ${part.joints[k]} is neither a skater bone nor cloth")
        }
        assertTrue("torso" in skater.getComponent<RenderComponent>()!!.hiddenParts, "the body's torso is hidden under it")
    }
}
